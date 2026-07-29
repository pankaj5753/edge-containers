package com.snnsportmed.edgeapp.openapi;

/**
 * Example JSON payloads for Procedures OpenAPI documentation.
 */
public final class ProcedureOpenApiExamples {

    private ProcedureOpenApiExamples() {}

    public static final String LIST_200 = """
            {
              "procedures": [
                {
                  "procedureId": "PROC-4821",
                  "patientMrn": "MRN-90234",
                  "firstName": "John",
                  "lastName": "Doe",
                  "dob": "1962-05-14",
                  "procedureDesc": "Femur & Tibia",
                  "surgeon": "Dr. Smith",
                  "scheduledDate": "2026-03-25T08:00:00Z",
                  "laterality": "LEFT"
                },
                {
                  "procedureId": "PROC-4835",
                  "patientMrn": "MRN-11087",
                  "firstName": "Sarah",
                  "lastName": "Chen",
                  "dob": "1978-11-22",
                  "procedureDesc": "Partial knee - femoral resurfacing",
                  "surgeon": "Dr. Patel",
                  "scheduledDate": "2026-03-25T10:30:00Z",
                  "laterality": "RIGHT"
                }
              ]
            }""";

    public static final String DETAIL_200 = """
            {
              "procedureId": "PROC-4821",
              "patientMrn": "MRN-90234",
              "firstName": "John",
              "lastName": "Doe",
              "dob": "1962-05-14",
              "procedureDesc": "Femur & Tibia",
              "surgeon": "Dr. Smith",
              "scheduledDate": "2026-03-25T08:00:00Z",
              "laterality": "LEFT",
              "status": "PENDING_RECON"
            }""";

    public static final String NOT_FOUND = """
            {
              "status": 404,
              "error_code": "RESOURCE_NOT_FOUND",
              "message": "Procedure not found: PROC-9999"
            }""";

    public static final String INTERNAL_SERVER_ERROR = """
            {
              "status": 500,
              "error_code": "INTERNAL_SERVER_ERROR",
              "message": "An unexpected error occurred"
            }""";
}
