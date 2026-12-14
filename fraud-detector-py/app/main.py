from typing import Optional
from fastapi import FastAPI, HTTPException, Query
from fastapi.middleware.cors import CORSMiddleware
from sqlalchemy import text

from app.anomaly_engine import run_full_pipeline
from app.db import engine
from app.schemas import (
    AlertStatus,
    CashflowSummaryItem,
    FraudAlertResponse,
    PipelineRunResponse,
    UpdateAlertStatusRequest,
)

app = FastAPI(
    title="Core Banking Fraud Detection & Analytics API",
    version="1.0.0",
    description="Statistical anomaly detection (Modified Z-Score, IQR, Velocity) and cashflow analytics powered by Pandas & PostgreSQL",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.get("/health")
def health_check() -> dict[str, str]:
    with engine.connect() as conn:
        conn.execute(text("SELECT 1"))
    return {"status": "UP", "service": "fraud-detector-py"}


@app.post("/api/analytics/run-pipeline", response_model=PipelineRunResponse)
def trigger_analytics_pipeline() -> PipelineRunResponse:
    result = run_full_pipeline(engine)
    return PipelineRunResponse(**result)


@app.get("/api/analytics/cashflow", response_model=list[CashflowSummaryItem])
def get_daily_cashflow(
    currency: Optional[str] = Query(default=None, description="Filter by 3-letter currency code (e.g. IDR, USD)"),
) -> list[CashflowSummaryItem]:
    query = """
        SELECT summary_date, TRIM(currency) AS currency,
               total_debit, total_credit, net_volume, total_volume_idr, transaction_count
        FROM daily_cashflow_summary
    """
    params: dict = {}
    if currency:
        query += " WHERE TRIM(currency) = :currency"
        params["currency"] = currency.strip().upper()
    query += " ORDER BY summary_date ASC, currency ASC"

    with engine.connect() as conn:
        rows = conn.execute(text(query), params).mappings().all()

    return [
        CashflowSummaryItem(
            summary_date=row["summary_date"],
            currency=row["currency"],
            total_debit=float(row["total_debit"]),
            total_credit=float(row["total_credit"]),
            net_volume=float(row["net_volume"]),
            total_volume_idr=float(row["total_volume_idr"]),
            transaction_count=int(row["transaction_count"]),
        )
        for row in rows
    ]


@app.get("/api/analytics/fraud-alerts", response_model=list[FraudAlertResponse])
def get_fraud_alerts(
    status: Optional[AlertStatus] = Query(default=None, description="Filter by alert status"),
    min_risk_score: Optional[float] = Query(default=None, ge=0.0, le=100.0, description="Minimum risk score"),
) -> list[FraudAlertResponse]:
    query = """
        SELECT id, transaction_id, account_number, risk_score,
               anomaly_reason, status, detected_at, updated_at
        FROM fraud_alerts
        WHERE 1=1
    """
    params: dict = {}
    if status is not None:
        query += " AND status = :status"
        params["status"] = status.value
    if min_risk_score is not None:
        query += " AND risk_score >= :min_risk_score"
        params["min_risk_score"] = min_risk_score

    query += " ORDER BY risk_score DESC, detected_at DESC"

    with engine.connect() as conn:
        rows = conn.execute(text(query), params).mappings().all()

    return [
        FraudAlertResponse(
            id=row["id"],
            transaction_id=row["transaction_id"],
            account_number=row["account_number"],
            risk_score=float(row["risk_score"]),
            anomaly_reason=row["anomaly_reason"],
            status=AlertStatus(row["status"]),
            detected_at=row["detected_at"],
            updated_at=row["updated_at"],
        )
        for row in rows
    ]


@app.patch("/api/analytics/fraud-alerts/{alert_id}", response_model=FraudAlertResponse)
def update_fraud_alert_status(alert_id: str, payload: UpdateAlertStatusRequest) -> FraudAlertResponse:
    update_sql = text(
        """
        UPDATE fraud_alerts
        SET status = :status, updated_at = NOW()
        WHERE id = :alert_id
        RETURNING id, transaction_id, account_number, risk_score,
                  anomaly_reason, status, detected_at, updated_at
        """
    )
    with engine.begin() as conn:
        row = conn.execute(
            update_sql,
            {"status": payload.status.value, "alert_id": alert_id},
        ).mappings().first()

    if row is None:
        raise HTTPException(status_code=404, detail=f"Fraud alert not found: {alert_id}")

    return FraudAlertResponse(
        id=row["id"],
        transaction_id=row["transaction_id"],
        account_number=row["account_number"],
        risk_score=float(row["risk_score"]),
        anomaly_reason=row["anomaly_reason"],
        status=AlertStatus(row["status"]),
        detected_at=row["detected_at"],
        updated_at=row["updated_at"],
    )
