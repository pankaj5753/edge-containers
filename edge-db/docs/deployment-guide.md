# deployment-guide.md

````markdown
# Edge DB Deployment Guide

## Project

**Component:** edge-db  
**Project:** SNN Edge Agent Platform (EDG-16)  
**Database Engine:** MySQL 8  
**Deployment Model:** Docker Compose  
**Persistence:** Docker Named Volume (`edge-db-data`)

---

# Purpose

This document describes how to deploy, validate, operate, and maintain the Edge Database (edge-db) service.

The edge-db service provides persistent local storage for the Edge Agent platform. The official MySQL 8 container image, Docker Compose orchestration, initialization scripts, health checks, and persistent volume storage.

---

# Target Architecture

```text
Hospital Linux Server

┌───────────────────────┐
│ edge-ui               │
│ Angular + Nginx       │
│ Port 443              │
└─────────┬─────────────┘
          │
          ▼

┌───────────────────────┐
│ edge-api              │
│ Spring Boot API       │
│ Port 8080             │
└─────────┬─────────────┘
          │
          ▼

┌───────────────────────┐
│ edge-db               │
│ MySQL 8               │
│ Port 3306             │
└─────────┬─────────────┘
          │
          ▼

┌───────────────────────┐
│ edge-db-data Volume   │
│ Persistent Storage    │
└───────────────────────┘
````


***

# Prerequisites

## Supported Operating Systems

* Ubuntu 22.04 LTS
* Ubuntu 24.04 LTS
* RHEL 8
* RHEL 9

***

## Software Requirements

### Docker

Verify installation:

```bash
docker --version
```

Recommended:

```text
Docker Engine 24+
```

### Docker Compose

Verify installation:

```bash
docker-compose --version
```

or

```bash
docker compose version
```

***

# Repository Layout

Expected deployment structure:

```text
edge-db/

├── docker-compose.yml
├── .env.template
├── README.md

├── mysql/
│   ├── init.sql
│   └── healthcheck.sh

├── scripts/
│   ├── start.sh
│   ├── stop.sh
│   ├── status.sh
│   ├── backup.sh
│   ├── restore.sh
│   └── reset-db.sh

└── docs/
```

This structure aligns with the agreed edge-db repository foundation for EDG-16.
***

# Deployment Steps

## Step 1 – Clone Repository

```bash
git clone <repository-url>

cd edge-db
```

***

## Step 2 – Create Environment File

Copy the template:

```bash
cp .env.template .env
```

Modify values:

```env
MYSQL_DATABASE=edgeagent

MYSQL_USER=edgeuser

MYSQL_PASSWORD=<secure-password>

MYSQL_ROOT_PASSWORD=<secure-password>
```

***

## Step 3 – Review Database Initialization Script

Validate:

```text
mysql/init.sql
```

This script is responsible for creating the initial database schema and application tables. The initial placeholder schema includes:

```text
edge_credentials
edge_auth_sessions
edge_local_audit_log
```

which were defined as the initial Edge DB foundation schema.
***

## Step 4 – Start Database Service

Launch MySQL:

```bash
docker-compose up -d
```

Expected output:

```text
Container edge-db Started
```

***

## Step 5 – Verify Container Status

Check running containers:

```bash
docker ps
```

Expected:

```text
edge-db
```

appears in the container list.

***

## Step 6 – Verify Health Check

Run:

```bash
docker inspect edge-db \
--format='{{.State.Health.Status}}'
```

Expected:

```text
healthy
```

Health checks are implemented using `mysqladmin ping` as part of the edge-db design.
***

# Database Validation

## Connect to MySQL

```bash
docker exec -it edge-db bash

mysql -u root -p
```

***

## Verify Database Exists

```sql
SHOW DATABASES;
```

Expected:

```text
edgeagent
```

***

## Select Database

```sql
USE edgeagent;
```

***

## Verify Tables

```sql
SHOW TABLES;
```

Expected:

```text
edge_credentials
edge_auth_sessions
edge_local_audit_log
```

***

# Persistence Validation

## Insert Test Record

```sql
INSERT INTO edge_local_audit_log
(event_type, details)
VALUES
('deployment-test', 'volume validation');
```

Verify:

```sql
SELECT * FROM edge_local_audit_log;
```

***

## Restart Container

```bash
docker-compose down

docker-compose up -d
```

Reconnect and verify:

```sql
SELECT * FROM edge_local_audit_log;
```

If the record still exists, volume persistence is functioning correctly.

***

# Volume Validation

List volumes:

```bash
docker volume ls
```

Expected:

```text
edge-db_edge-db-data
```

Inspect:

```bash
docker volume inspect edge-db_edge-db-data
```

Expected:

```text
Mountpoint:
/var/lib/docker/volumes/edge-db_edge-db-data/_data
```

The Docker named volume strategy is a required part of the edge-db architecture.
***

# Operational Commands

## Start Service

```bash
./scripts/start.sh
```

or

```bash
docker-compose up -d
```

***

## Stop Service

```bash
./scripts/stop.sh
```

or

```bash
docker-compose stop
```

***

## Status Check

```bash
./scripts/status.sh
```

Checks:

* Container state
* Health status
* Volume existence
* Database connectivity

***

## Create Backup

```bash
./scripts/backup.sh
```

***

## Restore Backup

```bash
./scripts/restore.sh backups/file.sql
```

***

# Security Guidelines

## Credential Protection

Never commit:

```text
.env
```

to source control.

***

## Password Requirements

Use:

* Minimum 16 characters
* Uppercase characters
* Lowercase characters
* Numbers
* Special characters

***

## Privileged Access

Application services should use:

```text
MYSQL_USER
```

rather than root credentials whenever possible.

***

# Troubleshooting

## Container Not Starting

Check:

```bash
docker-compose logs edge-db
```

***

## Health Check Failures

Validate:

```bash
docker exec edge-db \
mysqladmin ping \
-h localhost
```

Expected:

```text
mysqld is alive
```

***

## Database Initialization Issues

Confirm:

```text
mysql/init.sql
```

is mounted correctly.

Verify:

```bash
docker inspect edge-db
```

***

## Missing Tables

Connect to MySQL:

```sql
USE edgeagent;

SHOW TABLES;
```

If tables are missing, inspect initialization logs and verify the volume was initialized correctly.

***

# Deployment Validation Checklist

Before marking deployment complete:

* [ ] Docker installed
* [ ] Docker Compose installed
* [ ] `.env` configured
* [ ] Container started successfully
* [ ] Health check reports healthy
* [ ] Database created
* [ ] Tables created
* [ ] Volume created
* [ ] Data survives restart
* [ ] Backup completed successfully
* [ ] Restore procedure tested
* [ ] Documentation reviewed

***

# Future Integration

The solution is designed for later integration with:

```yaml
edge-api:
  depends_on:
    edge-db:
      condition: service_healthy
```

and subsequently:

```yaml
edge-ui:
  depends_on:
    edge-api:
      condition: service_healthy
```
