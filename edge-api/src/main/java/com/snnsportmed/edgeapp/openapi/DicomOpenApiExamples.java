package com.snnsportmed.edgeapp.openapi;

/**
 * Example JSON payloads for DICOM OpenAPI documentation.
 */
public final class DicomOpenApiExamples {

    private DicomOpenApiExamples() {}

    public static final String STORE_202 = """
            {
              "procedureId": "PROC-4821",
              "studyInstanceUid": "1.2.840.1",
              "status": "ACCEPTED",
              "timestamp": "2026-03-25T09:40:05Z"
            }""";

    public static final String STORE_STATUS_200 = """
            {
              "acknowledged": true,
              "emrViewerUrl": "https://app.medplum.com/DocumentReference/01956f2a-8b3c-7def-9012-3456789abcde"
            }""";

    public static final String VALIDATION_ERROR = """
            {
              "status": "error",
              "error_code": "VALIDATION_ERROR",
              "message": "procedureId: must not be blank",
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
