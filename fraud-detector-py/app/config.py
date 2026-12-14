import os

DATABASE_URL: str = os.getenv(
    "DATABASE_URL",
    "postgresql+psycopg2://analytics:AnalyticsPassword123!@localhost:5432/corebank_analytics",
)
CORE_BANK_API_URL: str = os.getenv("CORE_BANK_API_URL", "http://localhost:8080")

CURRENCY_TO_IDR: dict[str, float] = {
    "IDR": 1.0,
    "USD": 16000.0,
    "EUR": 17200.0,
    "SGD": 11900.0,
}

MODIFIED_Z_SCORE_THRESHOLD: float = float(os.getenv("MODIFIED_Z_SCORE_THRESHOLD", "3.5"))
IQR_MULTIPLIER: float = float(os.getenv("IQR_MULTIPLIER", "1.5"))
VELOCITY_1H_THRESHOLD: int = int(os.getenv("VELOCITY_1H_THRESHOLD", "5"))
LARGE_AMOUNT_IDR_THRESHOLD: float = float(os.getenv("LARGE_AMOUNT_IDR_THRESHOLD", "1000000000.0"))
MIN_RISK_SCORE_FOR_ALERT: float = float(os.getenv("MIN_RISK_SCORE_FOR_ALERT", "45.0"))
