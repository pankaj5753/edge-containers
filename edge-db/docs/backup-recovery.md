## Backup and Restore Procedures

### Overview

The `edge-db` service stores all Edge Agent data in a persistent MySQL 8 database backed by the Docker volume:

```text
edge-db-data
```

Regular backups are strongly recommended to protect against accidental data loss, application defects, failed upgrades, or host-level failures.

The provided scripts support:

* On-demand database backups
* Full database restoration
* Local backup file retention
* Disaster recovery operations

***

# Backup Procedure

## Purpose

Creates a complete logical backup of the Edge Agent database using `mysqldump`.

The backup captures:

* Database schema
* Table structures
* Indexes
* Stored data

***

## Create a Backup

Execute:

```bash
./scripts/backup.sh
```

Example output:

```text
Creating backup...

✅ Backup Complete

File:
backups/edgeagent-20260721-154500.sql
```

Generated backup files are stored under:

```text
backups/
```

Example:

```text
backups/
└── edgeagent-20260721-154500.sql
```

***

## Verify Backup File

Confirm a backup was created:

```bash
ls -lh backups/
```

Example:

```text
-rw-r--r-- 1 ec2-user ec2-user 1.2M edgeagent-20260721-154500.sql
```

Validate file contents:

```bash
head backups/edgeagent-20260721-154500.sql
```

Expected:

```sql
-- MySQL dump
-- Host: localhost
-- Database: edgeagent
```

***

## Recommended Backup Schedule

| Environment         | Recommendation              |
| ------------------- | --------------------------- |
| Development         | Before major schema changes |
| QA                  | Daily                       |
| Production          | Daily minimum               |
| Hospital Deployment | Daily with retention policy |

For production deployments, consider scheduling backups using cron:

```bash
0 1 * * * /opt/edge-db/scripts/backup.sh
```

This creates a backup every day at 01:00.

***

# Restore Procedure

## Purpose

Restores a previously generated SQL backup into the Edge Agent database.

Use this procedure when:

* Recovering from data corruption
* Restoring after accidental deletion
* Rebuilding a damaged environment
* Recovering from failed application upgrades

***

## Important Warning

A database restore may overwrite existing records.

Always create a fresh backup before performing a restore:

```bash
./scripts/backup.sh
```

***

## Restore a Database

Execute:

```bash
./scripts/restore.sh backups/edgeagent-20260721-154500.sql
```

Example output:

```text
Restoring database...

✅ Restore Complete
```

***

## Verify Restore

Connect to MySQL:

```bash
docker exec -it edge-db mysql \
  -u root \
  -p
```

Select the database:

```sql
USE edgeagent;
```

Validate data:

```sql
SHOW TABLES;

SELECT COUNT(*) FROM edge_local_audit_log;
```

Confirm expected records are present.

***

# Backup Retention

To prevent excessive disk usage:

### Recommended Policy

| Backup Age   | Action                                    |
| ------------ | ----------------------------------------- |
| 0 – 30 days  | Keep                                      |
| 30 – 90 days | Archive                                   |
| > 90 days    | Delete (subject to business requirements) |

Optional cleanup script:

```bash
./scripts/backup-retention.sh
```

***

# Disaster Recovery

## Recovery Scenario: Container Failure

Example:

```bash
docker-compose down
```

or

```bash
docker rm edge-db
```

No action is required if the Docker volume remains intact.

Recreate the container:

```bash
docker-compose up -d
```

Because the database files reside in:

```text
edge-db-data
```

all data will remain available.

***

## Recovery Scenario: Database Corruption

1. Stop the service:

```bash
docker-compose down
```

2. Preserve the damaged volume for investigation.

3. Create a new volume:

```bash
docker volume rm edge-db_edge-db-data
```

4. Start a fresh database:

```bash
docker-compose up -d
```

5. Restore the latest backup:

```bash
./scripts/restore.sh latest-backup.sql
```

***

## Recovery Scenario: Host Replacement

1. Deploy the edge-db repository on the new host.
2. Start the MySQL container.
3. Copy the latest SQL backup.
4. Restore using:

```bash
./scripts/restore.sh backup-file.sql
```

5. Validate application functionality.

***

# Validation Checklist

After every backup:

```text
✅ Backup completed without errors
✅ Backup file created
✅ Backup file size is reasonable
✅ File opens successfully
```

After every restore:

```text
✅ Restore completed without errors
✅ Database reachable
✅ Tables exist
✅ Record counts verified
✅ Application connectivity validated
```

***

# Operational Best Practices

* Never store backup files inside the Git repository.
* Never commit `.env` files or passwords.
* Always test a restore periodically.
* Create a backup before version upgrades.
* Keep at least one known-good backup before schema changes.
* Monitor disk space in the backup directory.
* Document backup retention requirements with the application team.

***

### Example Recovery Workflow

```bash
# 1. Create emergency backup
./scripts/backup.sh

# 2. Rebuild container if required
docker-compose down
docker-compose up -d

# 3. Restore data
./scripts/restore.sh backups/edgeagent-20260721-154500.sql

# 4. Verify status
./scripts/status.sh
```

If all validations pass, the Edge DB service can be considered fully recovered and operational.
