#!/bin/bash

if [ -f .env ]; then
    export $(grep -v '^#' .env | xargs)
fi

set -e

if [ $# -ne 1 ]; then
    echo "Usage:"
    echo "./restore.sh backup-file.sql"
    exit 1
fi

BACKUP_FILE=$1

if [ ! -f "$BACKUP_FILE" ]; then
    echo "Backup file not found"
    exit 1
fi

echo "Restoring database..."

cat "$BACKUP_FILE" | docker exec -i edge-db \
  mysql \
  -u root \
  -p"${MYSQL_ROOT_PASSWORD}" \
  edgeagent

echo "✅ Restore Complete"