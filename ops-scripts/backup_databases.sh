#!/usr/bin/env bash
set -euo pipefail

# ============================================================================
# Automated Daily Backup for Oracle 23ai Free & PostgreSQL 16
# Retention Policy: Deletes compressed backups older than 7 days
# ============================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
BACKUP_DIR="${BACKUP_DIR:-${ROOT_DIR}/backups}"
RETENTION_DAYS="${RETENTION_DAYS:-7}"
TIMESTAMP="$(date -u +%Y%m%d_%H%M%S)"

ORACLE_CONTAINER="${ORACLE_CONTAINER:-core-banking-oracle}"
ORACLE_USER="${ORACLE_USER:-corebank}"
ORACLE_PASSWORD="${ORACLE_PASSWORD:-CoreBankPassword123!}"
ORACLE_PDB="${ORACLE_PDB:-FREEPDB1}"

PG_CONTAINER="${PG_CONTAINER:-core-banking-analytics-db}"
PG_USER="${PG_USER:-analytics}"
PG_DB="${PG_DB:-corebank_analytics}"

log() {
  printf '[%s] [BACKUP] %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$*"
}

mkdir -p "${BACKUP_DIR}/oracle" "${BACKUP_DIR}/postgres"

# 1. Oracle Data Pump Export (expdp)
ORACLE_DUMP_NAME="corebank_${TIMESTAMP}.dmp"
ORACLE_LOG_NAME="corebank_${TIMESTAMP}.log"
ORACLE_TARGET_GZ="${BACKUP_DIR}/oracle/corebank_${TIMESTAMP}.dmp.gz"

log "Starting Oracle Data Pump export from container '${ORACLE_CONTAINER}'..."
docker exec "${ORACLE_CONTAINER}" bash -lc \
  "expdp '${ORACLE_USER}/${ORACLE_PASSWORD}@${ORACLE_PDB}' schemas='${ORACLE_USER}' directory=DATA_PUMP_DIR dumpfile='${ORACLE_DUMP_NAME}' logfile='${ORACLE_LOG_NAME}'"

DPUMP_PATH="/opt/oracle/admin/FREE/dpdump"
docker cp "${ORACLE_CONTAINER}:${DPUMP_PATH}/${ORACLE_DUMP_NAME}" "${BACKUP_DIR}/oracle/${ORACLE_DUMP_NAME}"
docker exec "${ORACLE_CONTAINER}" rm -f "${DPUMP_PATH}/${ORACLE_DUMP_NAME}" "${DPUMP_PATH}/${ORACLE_LOG_NAME}"
gzip -f "${BACKUP_DIR}/oracle/${ORACLE_DUMP_NAME}"
log "Oracle backup saved: ${ORACLE_TARGET_GZ}"

# 2. PostgreSQL Custom Format Dump (pg_dump -Fc)
PG_TARGET_GZ="${BACKUP_DIR}/postgres/analytics_${TIMESTAMP}.dump.gz"

log "Starting PostgreSQL pg_dump from container '${PG_CONTAINER}'..."
docker exec "${PG_CONTAINER}" pg_dump -Fc -U "${PG_USER}" "${PG_DB}" | gzip -c > "${PG_TARGET_GZ}"
log "PostgreSQL backup saved: ${PG_TARGET_GZ}"

# 3. Retention Policy Cleanup (> 7 days)
log "Enforcing ${RETENTION_DAYS}-day retention policy..."
find "${BACKUP_DIR}/oracle" -type f -name "*.gz" -mtime "+${RETENTION_DAYS}" -print -delete
find "${BACKUP_DIR}/postgres" -type f -name "*.gz" -mtime "+${RETENTION_DAYS}" -print -delete

log "Database backup completed successfully."
