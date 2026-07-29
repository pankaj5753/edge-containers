#!/bin/bash

if [ -f .env ]; then
    export $(grep -v '^#' .env | xargs)
fi

set -e

BACKUP_DIR="./backups"

mkdir -p ${BACKUP_DIR}

TIMESTAMP=$(date +"%Y%m%d-%H%M%S")

BACKUP_FILE="${BACKUP_DIR}/edgeagent-${TIMESTAMP}.sql"

echo "Creating backup..."

docker exec edge-db \
  mysqldump \
  -u root \
  -p"${MYSQL_ROOT_PASSWORD}" \
  edgeagent > "${BACKUP_FILE}"

echo "✅ Backup Complete"

echo "File:"
echo "${BACKUP_FILE}"