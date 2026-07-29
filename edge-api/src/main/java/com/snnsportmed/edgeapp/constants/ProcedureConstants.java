package com.snnsportmed.edgeapp.constants;

/**
 * Centralized constants for the procedures API.
 */
public final class ProcedureConstants {

    public static final class OpenApi {
        public static final String TAG_NAME = "Procedures";
        public static final String TAG_DESCRIPTION = "Procedure worklist and detail lookup";

        public static final String LIST_SUMMARY = "List procedures";
        public static final String LIST_DESCRIPTION =
                "Returns the procedure worklist, optionally filtered by status. Does not require authentication.";

        public static final String GET_SUMMARY = "Get procedure";
        public static final String GET_DESCRIPTION =
                "Returns detail for a single procedure by id. Does not require authentication.";

        public static final String RESPONSE_200_LIST_DESCRIPTION =
                "Procedure worklist (optionally filtered by status)";
        public static final String RESPONSE_200_DETAIL_DESCRIPTION = "Procedure detail";
        public static final String RESPONSE_404_DESCRIPTION = "Procedure not found (RESOURCE_NOT_FOUND)";
        public static final String RESPONSE_500_DESCRIPTION =
                "Unexpected error (INTERNAL_SERVER_ERROR)";

        private OpenApi() {}
    }

    private ProcedureConstants() {}
}
