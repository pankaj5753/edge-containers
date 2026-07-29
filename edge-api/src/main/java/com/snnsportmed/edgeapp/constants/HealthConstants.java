package com.snnsportmed.edgeapp.constants;

/**
 * Centralized constants for the health check API (status values, log messages).
 */
public final class HealthConstants {

    public static final String STATUS_UP = "UP";
    public static final String STATUS_DOWN = "DOWN";

    public static final String DATABASE_TYPE_UNKNOWN = "Unknown";

    public static final class OpenApi {
        public static final String TAG_NAME = "Health";
        public static final String TAG_DESCRIPTION = "Service and database health checks";

        public static final String CHECK_HEALTH_SUMMARY = "Health check";
        public static final String CHECK_HEALTH_DESCRIPTION =
                "Returns overall service health and database connectivity. Does not require authentication.";

        public static final String RESPONSE_200_DESCRIPTION = "Service and database are healthy";
        public static final String RESPONSE_503_DESCRIPTION =
                "Service is running but database is unavailable";
        public static final String RESPONSE_500_DESCRIPTION =
                "Unexpected error while building health status (INTERNAL_SERVER_ERROR)";

        private OpenApi() {}
    }

    public static final class Log {
        public static final String CHECKING_DATABASE_HEALTH = "Checking database health";
        public static final String DATABASE_CONNECTION_VALIDATION_FAILED =
                "Database connection validation failed";
        public static final String DATABASE_HEALTH_CHECK_PASSED =
                "Database health check passed - type: {}";
        public static final String DATABASE_HEALTH_CHECK_FAILED = "Database health check failed";

        public static final String BUILDING_HEALTH_STATUS =
                "Building health status response for service: {}";
        public static final String HEALTH_STATUS_BUILT =
                "Health status response built successfully - Overall: {}, Database: {}";

        public static final String HEALTH_ENDPOINT_CALLED = "Health check endpoint called";
        public static final String HEALTH_CHECK_COMPLETED = "Health check completed - Status: {}";

        private Log() {}
    }

    private HealthConstants() {}
}
