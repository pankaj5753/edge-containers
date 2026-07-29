FROM mysql:8

LABEL application="snn-edge-db"
LABEL owner="Smith+Nephew"
LABEL component="edge-db"

# Database initialization
COPY mysql/init.sql \
     /docker-entrypoint-initdb.d/01-init.sql

# Optional future schema files
#COPY mysql/schema.sql /docker-entrypoint-initdb.d/02-schema.sql

#COPY mysql/users.sql /docker-entrypoint-initdb.d/03-users.sql

EXPOSE 3306

HEALTHCHECK --interval=30s --timeout=10s --retries=3 \
  CMD mysqladmin ping -h localhost || exit 1