package com.snnsportmed.edgeapp.enums;

/**
 * Audit placeholder {@code phase} for {@code FILE_UPLOAD_FAILED}.
 * <p>
 * {@code chunk_receive} — chunk PUT audit only (status unchanged).
 * {@code single_receive} — single PUT terminal path sets {@code status=failed}; non-terminal uses audit only.
 * {@code complete} — {@code POST /complete} terminal path sets {@code status=failed}.
 */
public enum FileUploadFailurePhase {
    CHUNK_RECEIVE("chunk_receive"),
    SINGLE_RECEIVE("single_receive"),
    COMPLETE("complete");

    private final String auditValue;

    FileUploadFailurePhase(String auditValue) {
        this.auditValue = auditValue;
    }

    /** Value written to audit template placeholder {@code {phase}}. */
    public String auditValue() {
        return auditValue;
    }
}
