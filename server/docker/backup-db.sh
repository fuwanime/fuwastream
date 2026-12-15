#!/usr/bin/env bash
set -euo pipefail

BACKUP_DIR=/srv/fuwastream/backups
mkdir -p "$BACKUP_DIR"
STAMP=$(date +%Y%m%d-%H%M%S)
docker exec fuwa-postgres pg_dump -U fuwastream fuwastream | gzip > "${BACKUP_DIR}/fuwastream-${STAMP}.sql.gz"
find "$BACKUP_DIR" -name "fuwastream-*.sql.gz" -mtime +7 -delete

