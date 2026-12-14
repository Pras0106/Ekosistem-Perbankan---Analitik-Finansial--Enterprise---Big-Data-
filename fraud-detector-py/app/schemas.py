from datetime import date, datetime
from enum import Enum
from pydantic import BaseModel, Field


class AlertStatus(str, Enum):
    OPEN = "OPEN"
    INVESTIGATING = "INVESTIGATING"
    RESOLVED = "RESOLVED"
    FALSE_POSITIVE = "FALSE_POSITIVE"


class PipelineRunResponse(BaseModel):
    processed_rows: int
    cashflow_days_updated: int
    alerts_generated: int
    executed_at: datetime


class CashflowSummaryItem(BaseModel):
    summary_date: date
    currency: str
    total_debit: float
    total_credit: float
    net_volume: float
    total_volume_idr: float
    transaction_count: int


class FraudAlertResponse(BaseModel):
    id: str
    transaction_id: str
    account_number: str
    risk_score: float
    anomaly_reason: str
    status: AlertStatus
    detected_at: datetime
    updated_at: datetime


class UpdateAlertStatusRequest(BaseModel):
    status: AlertStatus = Field(..., description="New investigation status for the fraud alert")
