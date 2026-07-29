#!/bin/bash

if [ -f .env ]; then
    export $(grep -v '^#' .env | xargs)
fi

BACKUP_DIR="./backups"

find "${BACKUP_DIR}" \
  -name "*.sql" \
  -mtime +30 \
  -delete

echo "✅ Old backups removed"