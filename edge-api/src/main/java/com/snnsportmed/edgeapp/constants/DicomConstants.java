package com.snnsportmed.edgeapp.constants;

/**
 * Centralized constants for the DICOM API.
 */
public final class DicomConstants {

    public static final class OpenApi {
        public static final String TAG_NAME = "DICOM";
        public static final String TAG_DESCRIPTION = "DICOM store forwarding and store-status callbacks";

        public static final String STORE_SUMMARY = "Forward DICOM store";
        public static final String STORE_DESCRIPTION =
                "Forwards a DICOM payload to Smart Link for the given procedure. Does not require authentication.";

        public static final String STORE_STATUS_SUMMARY = "Receive store status";
        public static final String STORE_STATUS_DESCRIPTION =
                "Receives PACS/EMR store status callbacks for a procedure. Does not require authentication.";

        public static final String RESPONSE_202_DESCRIPTION = "DICOM store accepted and forwarded to Smart Link";
        public static final String RESPONSE_200_DESCRIPTION = "Store status callback acknowledged";
        public static final String RESPONSE_400_DESCRIPTION =
                "Validation failure (VALIDATION_ERROR) or malformed JSON (BAD_REQUEST_BODY)";
        public static final String RESPONSE_415_DESCRIPTION = "Content-Type is not application/json";
        public static final String RESPONSE_500_DESCRIPTION =
                "Smart Link failure or unexpected error (INTERNAL_SERVER_ERROR)";

        private OpenApi() {}
    }

    private DicomConstants() {}
}
