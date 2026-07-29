Purpose:
Local Edge Agent database.

Database:
MySQL 8

Persistence:
Docker named volume: edge-db-data

Initialization:
init.sql executes only on first startup.

Tables:
- edge_credentials
- edge_auth_sessions
- edge_local_audit_log