#!/usr/bin/env bash
set -euo pipefail

# ============================================================================
# Non-Disruptive Log Rotation (copytruncate) for Core Banking Ecosystem
# Rotates logs exceeding MAX_SIZE_BYTES without restarting running services
# ============================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
LOG_DIR="${LOG_DIR:-${ROOT_DIR}/logs}"
ARCHIVE_DIR="${LOG_DIR}/archive"
MAX_SIZE_BYTES="${MAX_SIZE_BYTES:-10485760}" # 10 MB default
KEEP_DAYS="${KEEP_DAYS:-14}"
TIMESTAMP="$(date -u +%Y%m%d_%H%M%S)"

SERVICE_LOGS=(
  "corebank-java.log"
  "analytics-spark.log"
  "fraud-detector.log"
  "admin-portal.log"
)

log() {
  printf '[%s] [LOG-ROTATE] %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$*"
}

mkdir -p "${LOG_DIR}" "${ARCHIVE_DIR}"

for filename in "${SERVICE_LOGS[@]}"; do
  filepath="${LOG_DIR}/${filename}"
  if [[ ! -f "${filepath}" ]]; then
    continue
  fi

  file_size="$(wc -c < "${filepath}")"
  if (( file_size >= MAX_SIZE_BYTES )); then
    archive_file="${ARCHIVE_DIR}/${filename}.${TIMESTAMP}.gz"
    log "Rotating '${filepath}' (size=${file_size} bytes >= ${MAX_SIZE_BYTES} bytes) -> '${archive_file}'"

    # copytruncate: copy content to compressed archive, then truncate active file in place
    gzip -c "${filepath}" > "${archive_file}"
    : > "${filepath}"
  else
    log "Skipping '${filepath}' (size=${file_size} bytes < ${MAX_SIZE_BYTES} bytes)"
  fi
done

# Clean up archived logs older than KEEP_DAYS
find "${ARCHIVE_DIR}" -type f -name "*.gz" -mtime "+${KEEP_DAYS}" -print -delete

log "Log rotation check finished."
