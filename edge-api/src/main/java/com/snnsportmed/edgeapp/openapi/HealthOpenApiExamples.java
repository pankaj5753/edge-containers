package com.snnsportmed.edgeapp.openapi;

/**
 * Example JSON payloads for Health OpenAPI documentation.
 */
public final class HealthOpenApiExamples {

    private HealthOpenApiExamples() {}

    public static final String HEALTH_200 = """
            {
              "status": "UP",
              "serviceName": "edge-app",
              "version": "0.0.1-SNAPSHOT",
              "timestamp": "2026-06-15T12:00:00Z",
              "database": {
                "status": "UP",
                "type": "MySQL"
              }
            }""";

    public static final String HEALTH_503 = """
            {
              "status": "DOWN",
              "serviceName": "edge-app",
              "version": "0.0.1-SNAPSHOT",
              "timestamp": "2026-06-15T12:00:00Z",
              "database": {
                "status": "DOWN",
                "type": "Unknown"
              }
            }""";

    public static final String INTERNAL_SERVER_ERROR = """
            {
              "status": 500,
              "error_code": "INTERNAL_SERVER_ERROR",
              "message": "An unexpected error occurred"
            }""";
}
