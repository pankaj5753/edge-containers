# Changelog

All notable changes to the Edge DB project will be documented in this file.

The format is based on https://keepachangelog.com/en/1.1.0/
and follows Semantic Versioning (SemVer).

---

## [Unreleased]

### Planned
- Spring Boot integration support
- Flyway/Liquibase migration framework
- Enhanced backup retention policy
- Schema version management

---

## [1.0.0] - 2026-07-24

### Added

#### Initial Edge DB Foundation
- Created edge-db repository structure
- Added MySQL 8 deployment using Docker Compose
- Added persistent Docker volume (`edge-db-data`)
- Added environment-based configuration using `.env`

#### Database Initialization
- Added `init.sql`
- Added initial placeholder schema:
  - `edge_credentials`
  - `edge_auth_sessions`
  - `edge_local_audit_log`

#### Health Monitoring
- Added MySQL health checks using `mysqladmin ping`
- Verified container health reporting

#### Operations Scripts
- Added `status.sh`
- Added `backup.sh`
- Added `restore.sh`

#### Documentation
- Added project README
- Added deployment guide
- Added backup and recovery guide

### Validated

- Container startup
- Database initialization
- Health check functionality
- Docker volume persistence
- Database connectivity
- Data retention after container recreation

---

## Versioning Strategy

### Patch Release (x.x.PATCH)

Examples:

```text
1.0.1
1.0.2