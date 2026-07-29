# SNN Edge DB Infrastructure

> **Project:** Edge Agent Platform (EDG-16)  
> **Component:** edge-db  
> **Purpose:** Local MySQL 8 database service for Edge Agent deployments in hospital environments.

***

# Overview

The **edge-db** service provides persistent local storage for the Edge Agent platform.

It is deployed as a Docker container using the official MySQL 8 image and serves as the backend data store for:

* Edge Agent credentials
* Authentication sessions
* Local audit logging
* Future Edge Agent operational data

The database is designed to operate entirely within the hospital environment and does not require internet connectivity during runtime.

***

# Architecture

```text
Hospital Linux Host

┌────────────────────────────────────┐
│            edge-ui                 │
│      Angular + Nginx (443)         │
└────────────────────────────────────┘
                 │
                 ▼

┌────────────────────────────────────┐
│           edge-api                 │
│      Spring Boot (8080)            │
└────────────────────────────────────┘
                 │
                 ▼

┌────────────────────────────────────┐
│           edge-db                  │
│            MySQL 8                 │
│            Port 3306               │
└────────────────────────────────────┘
                 │
                 ▼

┌────────────────────────────────────┐
│        edge-db-data Volume         │
│      Persistent Database Files     │
└────────────────────────────────────┘
```

***

# Features

* MySQL 8 based database service
* Persistent Docker volume storage
* Automatic database initialization
* Container health monitoring
* Automatic restart on failure
* Environment-based configuration
* Future-ready integration with Edge API
* Backup and recovery support
* Production-grade deployment model

***

# Repository Structure

```text
edge-db/

├── README.md
├── CHANGELOG.md
├── docker-compose.yml
├── .env.template
├── .gitignore

├── docs/
│   ├── architecture.md
│   ├── deployment-guide.md
│   ├── operations-runbook.md
│   ├── backup-recovery.md
│   └── troubleshooting.md

├── mysql/
│   ├── init.sql
│   ├── schema.sql
│   ├── users.sql
│   └── healthcheck.sh

├── scripts/
│   ├── start.sh
│   ├── stop.sh
│   ├── status.sh
│   ├── backup.sh
│   ├── restore.sh
│   └── reset-db.sh

└── examples/
    ├── .env.dev
    └── .env.prod
```

***

# Prerequisites

## Operating System

Supported Linux distributions:

* Ubuntu 22.04 LTS
* Ubuntu 24.04 LTS
* RHEL 8
* RHEL 9

## Software Requirements

### Docker

```bash
docker --version
```

Recommended:

```text
Docker Engine 24+
```

### Docker Compose

```bash
docker compose version
```

Recommended:

```text
Docker Compose 2.20+
```

***

# Quick Start

## Clone Repository

```bash
git clone <repository-url>

cd edge-db
```

***

## Create Environment File

Copy the template.

```bash
cp .env.template .env
```

Update values.

```env
MYSQL_DATABASE=edgeagent

MYSQL_USER=edgeuser

MYSQL_PASSWORD=<secure-password>

MYSQL_ROOT_PASSWORD=<secure-password>
```

***

## Start Database

```bash
docker compose up -d
```

***

## Verify Container Status

```bash
docker compose ps
```

Expected:

```text
edge-db    running    healthy
```

***

# Configuration

All configuration is externalized through environment variables.

| Variable              | Description               |
| --------------------- | ------------------------- |
| MYSQL\_DATABASE       | Database name             |
| MYSQL\_USER           | Application database user |
| MYSQL\_PASSWORD       | Application password      |
| MYSQL\_ROOT\_PASSWORD | Root password             |

Example:

```env
MYSQL_DATABASE=edgeagent

MYSQL_USER=edgeuser

MYSQL_PASSWORD=StrongPassword123

MYSQL_ROOT_PASSWORD=AnotherStrongPassword123
```

***

# Persistence Strategy

The database uses a Docker named volume:

```text
edge-db-data
```

Volume mapping:

```yaml
volumes:
  - edge-db-data:/var/lib/mysql
```

Benefits:

✅ Data survives container restart

✅ Data survives container recreation

✅ Data survives docker compose restart

✅ Data survives system reboot

✅ Data survives application upgrades

***

# Database Initialization

During first startup MySQL automatically executes:

```text
mysql/init.sql
```

The initialization process creates required application tables.

Example tables:

```text
edge_credentials

edge_auth_sessions

edge_local_audit_log
```

The initialization script executes only once when the database volume is empty.

***

# Health Monitoring

The service uses the following health check:

```bash
mysqladmin ping
```

Health check example:

```yaml
healthcheck:

  test:
    [
      "CMD",
      "mysqladmin",
      "ping",
      "-h",
      "localhost"
    ]

  interval: 30s
  timeout: 10s
  retries: 3
```

Validate health:

```bash
docker inspect edge-db
```

***

# Common Operations

## Start

```bash
./scripts/start.sh
```

or

```bash
docker compose up -d
```

***

## Stop

```bash
./scripts/stop.sh
```

or

```bash
docker compose stop
```

***

## Restart

```bash
docker compose restart
```

***

## View Logs

```bash
docker logs edge-db
```

or

```bash
docker compose logs -f
```

***

## Check Status

```bash
./scripts/status.sh
```

Expected validations:

* Container running
* Health check passed
* Volume mounted
* Database reachable

***

# Backup Procedure

Create backup:

```bash
./scripts/backup.sh
```

Example implementation:

```bash
mysqldump \
  -u root \
  -p"${MYSQL_ROOT_PASSWORD}" \
  edgeagent > backup.sql
```

Generated file:

```text
backups/edgeagent-YYYYMMDD.sql
```

***

# Restore Procedure

Restore backup:

```bash
./scripts/restore.sh backup.sql
```

Example:

```bash
mysql \
  -u root \
  -p"${MYSQL_ROOT_PASSWORD}" \
  edgeagent < backup.sql
```

***

# Security Considerations

## Credentials

Never commit:

```text
.env
```

to source control.

***

## Passwords

Use strong passwords.

Recommended:

```text
16+ characters
Uppercase
Lowercase
Numbers
Special characters
```

***

## Least Privilege

Applications should connect using:

```text
MYSQL_USER
```

and not root credentials.

***

## Source Control Protection

Git ignore should include:

```text
.env

*.log

*.sql.bak

backups/

mysql-data/
```

***

# Future Integration

## Edge API

Future integration:

```yaml
edge-api:

  depends_on:
    edge-db:
      condition: service_healthy
```

Connection:

```text
Host: edge-db
Port: 3306
Database: edgeagent
```

***

## Edge UI

Future architecture:

```text
edge-ui
   ↓
edge-api
   ↓
edge-db
```

The UI never connects directly to the database.

***

# Troubleshooting

## Container Not Starting

Check:

```bash
docker compose logs edge-db
```

Common causes:

* Invalid environment variables
* Port conflict
* Corrupt volume

***

## Health Check Failing

Verify:

```bash
docker exec -it edge-db mysqladmin ping
```

Expected:

```text
mysqld is alive
```

***

## Database Not Initialized

Verify:

```bash
mysql/init.sql
```

is mounted correctly:

```bash
docker inspect edge-db
```

***

## Authentication Failure

Verify:

```env
MYSQL_USER
MYSQL_PASSWORD
```

match application configuration.

***

## Reset Development Environment

⚠️ Development use only.

```bash
./scripts/reset-db.sh
```

This removes:

```text
edge-db-data
```

and recreates the database.

***

# Support

For production issues:

1. Collect container logs.
2. Collect environment configuration.
3. Verify health check results.
4. Verify volume status.
5. Review the Operations Runbook and Troubleshooting Guide.

***

# Roadmap

### Phase 1

* MySQL 8 deployment
* Persistent storage
* Initialization scripts
* Backup and restore

### Phase 2

* Spring Boot integration
* Schema migration strategy
* Automated maintenance jobs

### Phase 3

* Full Edge Agent platform deployment
* UI integration
* Offline installer packaging (EDG-15)

***

**Version:** 1.0.0  
**Owner:** DevOps Team  
**Project:** SNN Edge Agent Platform (EDG-16)  
**Status:** Initial Production Foundation Release