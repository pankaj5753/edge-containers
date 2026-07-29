#!/bin/bash

if [ -f .env ]; then
    export $(grep -v '^#' .env | xargs)
fi

set -e

CONTAINER="edge-db"
VOLUME="edge-db_edge-db-data"

echo "======================================="
echo " Edge DB Status Check"
echo "======================================="

echo ""

#
# Container status
#
if docker ps --format '{{.Names}}' | grep -q "^${CONTAINER}$"; then
    echo "✅ Container Running: ${CONTAINER}"
else
    echo "❌ Container Not Running"
    exit 1
fi

#
# Health status
#
HEALTH=$(docker inspect \
  --format='{{.State.Health.Status}}' \
  ${CONTAINER})

if [ "$HEALTH" = "healthy" ]; then
    echo "✅ Health Check: healthy"
else
    echo "❌ Health Check: ${HEALTH}"
fi

#
# Volume validation
#
if docker volume inspect ${VOLUME} >/dev/null 2>&1; then
    echo "✅ Volume Exists: ${VOLUME}"
else
    echo "❌ Volume Missing"
fi

#
# DB connectivity
#
if docker exec ${CONTAINER} \
  mysqladmin ping \
  -h localhost \
  -u root \
  -p"${MYSQL_ROOT_PASSWORD}" \
  --silent >/dev/null 2>&1
then
    echo "✅ Database Reachable"
else
    echo "❌ Database Not Reachable"
fi

echo ""
echo "======================================="
echo " Check Complete"
echo "======================================="