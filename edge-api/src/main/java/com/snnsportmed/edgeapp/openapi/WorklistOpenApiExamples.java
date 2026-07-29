package com.snnsportmed.edgeapp.openapi;

/**
 * Example JSON payloads for Worklist OpenAPI documentation.
 */
public final class WorklistOpenApiExamples {

    private WorklistOpenApiExamples() {}

    public static final String RECON_201 = """
            {
              "reconId": "RECON-20260325-001",
              "status": "PERSISTED",
              "matchedCount": 1,
              "unmatchedCount": 1,
              "timestamp": "2026-03-25T07:45:12Z"
            }""";

    public static final String VALIDATION_ERROR = """
            {
              "status": "error",
              "error_code": "VALIDATION_ERROR",
              "message": "patientMrn: must not be blank",
              "retry": false
            }""";

    public static final String BAD_REQUEST_BODY = """
            {
              "status": 400,
              "error_code": "BAD_REQUEST_BODY",
              "message": "Request body could not be parsed"
            }""";

    public static final String UNSUPPORTED_MEDIA_TYPE = """
            {
              "status": 415,
              "error_code": "UNSUPPORTED_MEDIA_TYPE",
              "message": "Content-Type must be application/octet-stream"
            }""";

    public static final String INTERNAL_SERVER_ERROR = """
            {
              "status": 500,
              "error_code": "INTERNAL_SERVER_ERROR",
              "message": "An unexpected error occurred"
            }""";
}
