import json
import logging
import math
import urllib.error
import urllib.request
import uuid
from datetime import datetime, timezone
import numpy as np
import pandas as pd
from sqlalchemy import text
from sqlalchemy.engine import Engine

from app.config import (
    CORE_BANK_API_URL,
    CURRENCY_TO_IDR,
    IQR_MULTIPLIER,
    LARGE_AMOUNT_IDR_THRESHOLD,
    MIN_RISK_SCORE_FOR_ALERT,
    MODIFIED_Z_SCORE_THRESHOLD,
    VELOCITY_1H_THRESHOLD,
)

logger = logging.getLogger(__name__)


def clean_and_normalize(df: pd.DataFrame) -> pd.DataFrame:
    """
    Cleans raw staging metrics from Spark:
    - Drops rows with missing critical identifiers
    - Deduplicates by entry_id
    - Coerces numeric fields and filters out non-positive amounts
    - Normalizes currency codes and converts amounts to IDR base for cross-currency comparison
    """
    if df.empty:
        return df.copy()

    cleaned = df.copy()
    cleaned = cleaned.dropna(subset=["entry_id", "transaction_id", "account_number"])
    cleaned = cleaned.drop_duplicates(subset=["entry_id"], keep="last")

    cleaned["currency"] = cleaned["currency"].fillna("IDR").astype(str).str.strip().str.upper()
    cleaned["account_category"] = cleaned["account_category"].fillna("CUSTOMER").astype(str).str.strip().str.upper()
    cleaned["entry_type"] = cleaned["entry_type"].fillna("DEBIT").astype(str).str.strip().str.upper()

    cleaned["amount"] = pd.to_numeric(cleaned["amount"], errors="coerce").fillna(0.0)
    cleaned = cleaned[cleaned["amount"] > 0.0].copy()

    cleaned["tx_count_1h"] = pd.to_numeric(cleaned["tx_count_1h"], errors="coerce").fillna(1).astype(int)
    cleaned["tx_timestamp"] = pd.to_datetime(cleaned["tx_timestamp"], utc=True, errors="coerce")
    cleaned = cleaned.dropna(subset=["tx_timestamp"])
    cleaned["tx_date"] = cleaned["tx_timestamp"].dt.date

    fx_rates = cleaned["currency"].map(lambda c: CURRENCY_TO_IDR.get(c, 1.0))
    cleaned["amount_idr"] = (cleaned["amount"] * fx_rates).round(4)

    return cleaned.reset_index(drop=True)


def compute_daily_cashflow(df: pd.DataFrame) -> pd.DataFrame:
    """
    Aggregates daily customer DEBIT, CREDIT, net volume, IDR-normalized total volume,
    and distinct transaction count per currency.
    """
    columns = [
        "summary_date",
        "currency",
        "total_debit",
        "total_credit",
        "net_volume",
        "total_volume_idr",
        "transaction_count",
    ]
    if df.empty:
        return pd.DataFrame(columns=columns)

    customer_df = df[df["account_category"] == "CUSTOMER"].copy()
    if customer_df.empty:
        return pd.DataFrame(columns=columns)

    customer_df["debit_amount"] = np.where(customer_df["entry_type"] == "DEBIT", customer_df["amount"], 0.0)
    customer_df["credit_amount"] = np.where(customer_df["entry_type"] == "CREDIT", customer_df["amount"], 0.0)

    grouped = (
        customer_df.groupby(["tx_date", "currency"], as_index=False)
        .agg(
            total_debit=("debit_amount", "sum"),
            total_credit=("credit_amount", "sum"),
            total_volume_idr=("amount_idr", "sum"),
            transaction_count=("transaction_id", "nunique"),
        )
    )
    grouped = grouped.rename(columns={"tx_date": "summary_date"})
    grouped["net_volume"] = (grouped["total_credit"] - grouped["total_debit"]).round(4)
    grouped["total_debit"] = grouped["total_debit"].round(4)
    grouped["total_credit"] = grouped["total_credit"].round(4)
    grouped["total_volume_idr"] = grouped["total_volume_idr"].round(4)
    grouped["transaction_count"] = grouped["transaction_count"].astype(int)

    return grouped[columns]


def _score_account_group(group: pd.DataFrame) -> pd.DataFrame:
    """
    Applies Modified Z-Score, IQR upper-fence outlier check, and 1-hour velocity check
    within a single customer account's transaction history.
    """
    amounts = group["amount_idr"].to_numpy(dtype=float)
    median = float(np.median(amounts))
    mad = float(np.median(np.abs(amounts - median)))

    if mad > 1e-9:
        mod_z = 0.6745 * (amounts - median) / mad
    else:
        std = float(np.std(amounts))
        if std > 1e-9:
            mod_z = (amounts - median) / std
        else:
            mod_z = np.zeros_like(amounts)

    q1 = float(np.percentile(amounts, 25))
    q3 = float(np.percentile(amounts, 75))
    iqr = q3 - q1
    upper_fence = q3 + IQR_MULTIPLIER * iqr

    result = group.copy()
    result["mod_z"] = np.abs(mod_z)
    result["is_iqr_outlier"] = (iqr > 0.0) & (amounts > upper_fence)
    return result


def detect_anomalies(df: pd.DataFrame) -> pd.DataFrame:
    """
    Detects statistical amount spikes (Modified Z-Score + IQR) and high-frequency bursts (Velocity Check).
    Returns deduplicated alert candidates with risk_score >= MIN_RISK_SCORE_FOR_ALERT.
    """
    alert_columns = [
        "id",
        "transaction_id",
        "account_number",
        "risk_score",
        "anomaly_reason",
        "status",
        "detected_at",
    ]
    if df.empty:
        return pd.DataFrame(columns=alert_columns)

    customer_df = df[df["account_category"] == "CUSTOMER"].copy()
    if customer_df.empty:
        return pd.DataFrame(columns=alert_columns)

    scored_groups = [
        _score_account_group(grp)
        for _, grp in customer_df.groupby("account_number", sort=False)
    ]
    scored_df = pd.concat(scored_groups, ignore_index=True)

    now_utc = datetime.now(timezone.utc)
    alerts: list[dict] = []

    for row in scored_df.itertuples(index=False):
        reasons: list[str] = []
        risk_score = 0.0

        abs_z = float(row.mod_z)
        if abs_z >= MODIFIED_Z_SCORE_THRESHOLD:
            z_component = min(60.0, 25.0 + (abs_z - MODIFIED_Z_SCORE_THRESHOLD) * 7.0)
            risk_score += z_component
            reasons.append(f"Modified Z-Score={abs_z:.2f} (>{MODIFIED_Z_SCORE_THRESHOLD:.1f})")

        if bool(row.is_iqr_outlier):
            risk_score += 20.0
            reasons.append(f"IQR Outlier (amount_idr={float(row.amount_idr):,.2f})")

        tx_count_1h = int(row.tx_count_1h)
        if tx_count_1h >= VELOCITY_1H_THRESHOLD:
            vel_component = min(65.0, 45.0 + (tx_count_1h - VELOCITY_1H_THRESHOLD) * 10.0)
            risk_score += vel_component
            reasons.append(f"High Velocity ({tx_count_1h} tx/1h >= {VELOCITY_1H_THRESHOLD})")

        amount_idr = float(row.amount_idr)
        if amount_idr >= LARGE_AMOUNT_IDR_THRESHOLD:
            ratio = max(1.0, amount_idr / LARGE_AMOUNT_IDR_THRESHOLD)
            amount_component = min(85.0, 50.0 + math.log10(ratio) * 10.0)
            risk_score += amount_component
            reasons.append(
                f"Extreme Transaction Amount (IDR {amount_idr:,.2f} >= {LARGE_AMOUNT_IDR_THRESHOLD:,.0f})"
            )

        risk_score = round(min(100.0, risk_score), 2)
        if risk_score >= MIN_RISK_SCORE_FOR_ALERT and reasons:
            alerts.append(
                {
                    "id": str(uuid.uuid4()),
                    "transaction_id": str(row.transaction_id),
                    "account_number": str(row.account_number),
                    "risk_score": risk_score,
                    "anomaly_reason": "; ".join(reasons),
                    "status": "OPEN",
                    "detected_at": now_utc,
                }
            )

    if not alerts:
        return pd.DataFrame(columns=alert_columns)

    alerts_df = pd.DataFrame(alerts)
    alerts_df = (
        alerts_df.sort_values("risk_score", ascending=False)
        .drop_duplicates(subset=["transaction_id", "account_number"], keep="first")
        .reset_index(drop=True)
    )
    return alerts_df[alert_columns]


def sync_from_core_bank(engine: Engine) -> int:
    """
    Fetches completed ledger metrics from Core Banking API (:8080), computes 1h rolling
    velocity metrics per account, and upserts missing rows into raw_transaction_metrics.
    Gracefully skips if Core Banking API is unreachable.
    """
    url = f"{CORE_BANK_API_URL.rstrip('/')}/api/v1/transactions/metrics"
    try:
        req = urllib.request.Request(url, headers={"Accept": "application/json"})
        with urllib.request.urlopen(req, timeout=5) as resp:
            payload = json.loads(resp.read().decode("utf-8"))
    except (urllib.error.URLError, TimeoutError, ValueError) as exc:
        logger.warning("Skipping Core Bank sync (%s): %s", url, exc)
        return 0

    if not payload:
        return 0

    df = pd.DataFrame(payload)
    df = df.rename(
        columns={
            "entryId": "entry_id",
            "transactionId": "transaction_id",
            "referenceNumber": "reference_number",
            "transactionType": "transaction_type",
            "transactionStatus": "transaction_status",
            "accountId": "account_id",
            "accountNumber": "account_number",
            "accountCategory": "account_category",
            "entryType": "entry_type",
            "balanceAfter": "balance_after",
            "txTimestamp": "tx_timestamp",
        }
    )
    df["amount"] = pd.to_numeric(df["amount"], errors="coerce").fillna(0.0)
    df["balance_after"] = pd.to_numeric(df["balance_after"], errors="coerce").fillna(0.0)
    df["tx_timestamp"] = pd.to_datetime(df["tx_timestamp"], utc=True, errors="coerce")
    df = df.dropna(subset=["entry_id", "transaction_id", "account_id", "tx_timestamp"])
    if df.empty:
        return 0

    df = df.sort_values(["account_id", "tx_timestamp", "entry_id"]).reset_index(drop=True)

    # Compute 1-hour (3600s) rolling window count and volume per account_id
    tx_counts: list[int] = []
    tx_volumes: list[float] = []
    for _, grp in df.groupby("account_id", sort=False):
        ts_sec = grp["tx_timestamp"].astype("int64") // 10**9
        amounts = grp["amount"].to_numpy(dtype=float)
        ts_arr = ts_sec.to_numpy()
        left = 0
        for idx in range(len(ts_arr)):
            while ts_arr[idx] - ts_arr[left] > 3600:
                left += 1
            tx_counts.append(idx - left + 1)
            tx_volumes.append(float(np.sum(amounts[left : idx + 1])))

    df["tx_count_1h"] = tx_counts
    df["tx_volume_1h"] = np.round(tx_volumes, 4)
    df["tx_date"] = df["tx_timestamp"].dt.date

    insert_sql = text(
        """
        INSERT INTO raw_transaction_metrics (
            entry_id, transaction_id, reference_number, transaction_type,
            transaction_status, account_id, account_number, account_category,
            currency, entry_type, amount, balance_after,
            tx_count_1h, tx_volume_1h, tx_timestamp, tx_date, extracted_at
        ) VALUES (
            :entry_id, :transaction_id, :reference_number, :transaction_type,
            :transaction_status, :account_id, :account_number, :account_category,
            :currency, :entry_type, :amount, :balance_after,
            :tx_count_1h, :tx_volume_1h, :tx_timestamp, :tx_date, NOW()
        )
        ON CONFLICT (entry_id) DO NOTHING
        """
    )

    inserted = 0
    with engine.begin() as conn:
        for row in df.itertuples(index=False):
            res = conn.execute(
                insert_sql,
                {
                    "entry_id": str(row.entry_id),
                    "transaction_id": str(row.transaction_id),
                    "reference_number": str(row.reference_number),
                    "transaction_type": str(row.transaction_type),
                    "transaction_status": str(row.transaction_status),
                    "account_id": str(row.account_id),
                    "account_number": str(row.account_number),
                    "account_category": str(row.account_category),
                    "currency": str(row.currency).strip().upper(),
                    "entry_type": str(row.entry_type),
                    "amount": float(row.amount),
                    "balance_after": float(row.balance_after),
                    "tx_count_1h": int(row.tx_count_1h),
                    "tx_volume_1h": float(row.tx_volume_1h),
                    "tx_timestamp": row.tx_timestamp.to_pydatetime(),
                    "tx_date": row.tx_date,
                },
            )
            inserted += res.rowcount or 0
    return inserted


def run_full_pipeline(engine: Engine) -> dict[str, int | datetime]:
    """
    Executes end-to-end Pandas analytics & fraud detection pipeline against PostgreSQL.
    Syncs latest completed transactions from Core Banking API (:8080) if reachable.
    """
    sync_from_core_bank(engine)
    raw_df = pd.read_sql("SELECT * FROM raw_transaction_metrics", con=engine)
    cleaned_df = clean_and_normalize(raw_df)
    cashflow_df = compute_daily_cashflow(cleaned_df)
    alerts_df = detect_anomalies(cleaned_df)

    with engine.begin() as conn:
        for row in cashflow_df.itertuples(index=False):
            conn.execute(
                text(
                    """
                    INSERT INTO daily_cashflow_summary (
                        summary_date, currency, total_debit, total_credit,
                        net_volume, total_volume_idr, transaction_count, updated_at
                    ) VALUES (
                        :summary_date, :currency, :total_debit, :total_credit,
                        :net_volume, :total_volume_idr, :transaction_count, NOW()
                    )
                    ON CONFLICT (summary_date, currency) DO UPDATE SET
                        total_debit = EXCLUDED.total_debit,
                        total_credit = EXCLUDED.total_credit,
                        net_volume = EXCLUDED.net_volume,
                        total_volume_idr = EXCLUDED.total_volume_idr,
                        transaction_count = EXCLUDED.transaction_count,
                        updated_at = NOW()
                    """
                ),
                {
                    "summary_date": row.summary_date,
                    "currency": row.currency,
                    "total_debit": float(row.total_debit),
                    "total_credit": float(row.total_credit),
                    "net_volume": float(row.net_volume),
                    "total_volume_idr": float(row.total_volume_idr),
                    "transaction_count": int(row.transaction_count),
                },
            )

        for row in alerts_df.itertuples(index=False):
            conn.execute(
                text(
                    """
                    INSERT INTO fraud_alerts (
                        id, transaction_id, account_number, risk_score,
                        anomaly_reason, status, detected_at, updated_at
                    ) VALUES (
                        :id, :transaction_id, :account_number, :risk_score,
                        :anomaly_reason, :status, :detected_at, NOW()
                    )
                    ON CONFLICT (transaction_id, account_number) DO UPDATE SET
                        risk_score = EXCLUDED.risk_score,
                        anomaly_reason = EXCLUDED.anomaly_reason,
                        updated_at = NOW()
                    """
                ),
                {
                    "id": row.id,
                    "transaction_id": row.transaction_id,
                    "account_number": row.account_number,
                    "risk_score": float(row.risk_score),
                    "anomaly_reason": row.anomaly_reason,
                    "status": row.status,
                    "detected_at": row.detected_at,
                },
            )

    return {
        "processed_rows": int(len(cleaned_df)),
        "cashflow_days_updated": int(len(cashflow_df)),
        "alerts_generated": int(len(alerts_df)),
        "executed_at": datetime.now(timezone.utc),
    }
