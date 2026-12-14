from datetime import date, datetime, timedelta, timezone
import pandas as pd

from app.anomaly_engine import (
    clean_and_normalize,
    compute_daily_cashflow,
    detect_anomalies,
)


def _make_row(
    entry_id: str,
    tx_id: str,
    account_number: str,
    amount: float,
    entry_type: str = "DEBIT",
    currency: str = "IDR",
    account_category: str = "CUSTOMER",
    tx_count_1h: int = 1,
    minutes_offset: int = 0,
) -> dict:
    ts = datetime(2026, 12, 13, 10, 0, 0, tzinfo=timezone.utc) + timedelta(minutes=minutes_offset)
    return {
        "entry_id": entry_id,
        "transaction_id": tx_id,
        "reference_number": f"REF-{tx_id}",
        "transaction_type": "TRANSFER",
        "transaction_status": "COMPLETED",
        "account_id": f"id-{account_number}",
        "account_number": account_number,
        "account_category": account_category,
        "currency": currency,
        "entry_type": entry_type,
        "amount": amount,
        "balance_after": 1_000_000.0,
        "tx_count_1h": tx_count_1h,
        "tx_volume_1h": amount * tx_count_1h,
        "tx_timestamp": ts.isoformat(),
    }


def test_clean_and_normalize_handles_missing_values_dedup_and_fx():
    raw_df = pd.DataFrame(
        [
            _make_row("e1", "tx1", "100001", 100.0, currency=" usd "),
            _make_row("e1", "tx1", "100001", 100.0, currency="USD"),  # duplicate entry_id
            _make_row("e2", "tx2", "100001", -50.0, currency="IDR"),  # invalid negative amount
            {
                "entry_id": None,
                "transaction_id": "tx3",
                "account_number": "100001",
                "amount": 5000.0,
                "tx_timestamp": "2026-12-13T10:00:00Z",
            },
        ]
    )

    cleaned = clean_and_normalize(raw_df)
    assert len(cleaned) == 1
    assert cleaned.loc[0, "currency"] == "USD"
    assert cleaned.loc[0, "amount_idr"] == 100.0 * 16000.0


def test_compute_daily_cashflow_excludes_internal_gl_and_aggregates_correctly():
    raw_df = pd.DataFrame(
        [
            _make_row("e1", "tx1", "100001", 250_000.0, entry_type="CREDIT", currency="IDR"),
            _make_row("e2", "tx2", "100001", 100_000.0, entry_type="DEBIT", currency="IDR"),
            _make_row("e3", "tx1", "SYSTEM_VAULT_IDR", 250_000.0, entry_type="DEBIT", currency="IDR", account_category="INTERNAL_GL"),
        ]
    )

    cleaned = clean_and_normalize(raw_df)
    cashflow = compute_daily_cashflow(cleaned)

    assert len(cashflow) == 1
    row = cashflow.iloc[0]
    assert row["summary_date"] == date(2026, 12, 13)
    assert row["currency"] == "IDR"
    assert row["total_credit"] == 250_000.0
    assert row["total_debit"] == 100_000.0
    assert row["net_volume"] == 150_000.0
    assert row["transaction_count"] == 2


def test_detect_anomalies_flags_extreme_amount_spike_and_ignores_normal():
    # 15 normal transactions between 90,000 and 115,000 IDR + 1 extreme anomaly of 50,000,000 IDR
    rows = [
        _make_row(f"e-{i}", f"tx-{i}", "100001", 95_000.0 + (i % 5) * 4_000.0, minutes_offset=i * 10)
        for i in range(15)
    ]
    rows.append(_make_row("e-spike", "tx-spike", "100001", 50_000_000.0, minutes_offset=200))

    cleaned = clean_and_normalize(pd.DataFrame(rows))
    alerts = detect_anomalies(cleaned)

    assert len(alerts) == 1
    assert alerts.loc[0, "transaction_id"] == "tx-spike"
    assert alerts.loc[0, "account_number"] == "100001"
    assert alerts.loc[0, "risk_score"] >= 70.0
    assert "Modified Z-Score" in alerts.loc[0, "anomaly_reason"]


def test_detect_anomalies_flags_high_velocity_burst():
    rows = [
        _make_row("e-normal", "tx-normal", "100002", 100_000.0, tx_count_1h=1),
        _make_row("e-burst", "tx-burst", "100002", 105_000.0, tx_count_1h=8),
    ]

    cleaned = clean_and_normalize(pd.DataFrame(rows))
    alerts = detect_anomalies(cleaned)

    assert len(alerts) == 1
    assert alerts.loc[0, "transaction_id"] == "tx-burst"
    assert alerts.loc[0, "risk_score"] >= 45.0
    assert "High Velocity" in alerts.loc[0, "anomaly_reason"]


def test_detect_anomalies_flags_single_extreme_amount_on_new_account():
    rows = [
        _make_row("e-huge", "tx-huge", "107669987951", 100_000_000_000_000.0, tx_count_1h=1),
    ]

    cleaned = clean_and_normalize(pd.DataFrame(rows))
    alerts = detect_anomalies(cleaned)

    assert len(alerts) == 1
    assert alerts.loc[0, "transaction_id"] == "tx-huge"
    assert alerts.loc[0, "risk_score"] >= 70.0
    assert "Extreme Transaction Amount" in alerts.loc[0, "anomaly_reason"]


def test_detect_anomalies_flags_velocity_at_threshold():
    rows = [
        _make_row("e-vel5", "tx-vel5", "107669987952", 100_000.0, tx_count_1h=5),
    ]

    cleaned = clean_and_normalize(pd.DataFrame(rows))
    alerts = detect_anomalies(cleaned)

    assert len(alerts) == 1
    assert alerts.loc[0, "transaction_id"] == "tx-vel5"
    assert alerts.loc[0, "risk_score"] >= 45.0
    assert "High Velocity" in alerts.loc[0, "anomaly_reason"]
