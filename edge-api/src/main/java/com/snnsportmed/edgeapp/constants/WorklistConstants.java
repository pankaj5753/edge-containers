package com.snnsportmed.edgeapp.constants;

/**
 * Centralized constants for the worklist API.
 */
public final class WorklistConstants {

    public static final class OpenApi {
        public static final String TAG_NAME = "Worklist";
        public static final String TAG_DESCRIPTION = "Recon worklist submission";

        public static final String SUBMIT_RECON_SUMMARY = "Submit recon worklist";
        public static final String SUBMIT_RECON_DESCRIPTION =
                "Persists recon worklist entries and match results. Does not require authentication.";

        public static final String RESPONSE_201_DESCRIPTION = "Recon worklist persisted";
        public static final String RESPONSE_400_DESCRIPTION =
                "Validation failure (VALIDATION_ERROR) or malformed JSON (BAD_REQUEST_BODY)";
        public static final String RESPONSE_415_DESCRIPTION = "Content-Type is not application/json";
        public static final String RESPONSE_500_DESCRIPTION =
                "Unexpected error (INTERNAL_SERVER_ERROR)";

        private OpenApi() {}
    }

    private WorklistConstants() {}
}
