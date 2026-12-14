#!/usr/bin/env bash
set -euo pipefail

# ============================================================================
# End-to-End Batch Analytics Pipeline Orchestrator (Spark ETL -> Pandas API)
#
# Example Crontab (run every hour at minute 5):
# 5 * * * * /path/to/ops-scripts/run_batch_pipeline.sh >> /path/to/logs/analytics-spark.log 2>&1
# ============================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
SPARK_DIR="${ROOT_DIR}/analytics-spark"
ANALYTICS_API_URL="${ANALYTICS_API_URL:-http://localhost:8000}"

log() {
  local level="$1"
  shift
  printf '[%s] [%s] %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "${level}" "$*"
}

log "INFO" "=== Starting Core Banking Batch Analytics Pipeline ==="

# 1. Pre-flight check on FastAPI service
log "INFO" "Checking Fraud Detector FastAPI health at ${ANALYTICS_API_URL}/health..."
if ! curl -fsS "${ANALYTICS_API_URL}/health" > /dev/null; then
  log "ERROR" "Fraud Detector FastAPI is unreachable at ${ANALYTICS_API_URL}. Aborting pipeline."
  exit 1
fi

# 2. Run Apache Spark ETL job (Oracle -> PostgreSQL staging)
log "INFO" "Running Apache Spark TransactionAggregationJob in ${SPARK_DIR}..."
(
  cd "${SPARK_DIR}"
  sbt -batch run
)
log "INFO" "Apache Spark ETL job completed successfully."

# 3. Trigger Pandas Statistical Anomaly Detection & Cashflow Aggregation
log "INFO" "Triggering Pandas Fraud Detection & Cashflow pipeline via POST /api/analytics/run-pipeline..."
RESPONSE="$(curl -fsS -X POST "${ANALYTICS_API_URL}/api/analytics/run-pipeline")"
log "INFO" "Pandas pipeline response: ${RESPONSE}"

log "INFO" "=== Batch Analytics Pipeline Finished Successfully ==="
