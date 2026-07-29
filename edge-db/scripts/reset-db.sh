#!/bin/bash

if [ -f .env ]; then
    export $(grep -v '^#' .env | xargs)
fi

docker compose down

docker volume rm edge-db-data

docker compose up -d