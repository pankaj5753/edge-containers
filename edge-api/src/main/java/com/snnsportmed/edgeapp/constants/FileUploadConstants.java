package com.snnsportmed.edgeapp.constants;

import java.util.Collection;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class FileUploadConstants {

    /** HTTP header name for bearer credentials (RFC 7235). */
    public static final String AUTHORIZATION_HEADER = "Authorization";

    /**
     * Prefix for OAuth2 bearer tokens in {@value #AUTHORIZATION_HEADER} ({@code Bearer } includes trailing space).
     */
    public static final String BEARER_PREFIX = "Bearer ";

    public static final int MAX_FILE_NAME_LENGTH = 100;

    /** Placeholder token names inside {@code target_file_path} (without braces). */
    public static final String PATH_PLACEHOLDER_TOKEN_UPLOAD_ID = "uploadid";

    public static final String PATH_PLACEHOLDER_TOKEN_PROCEDURE_ID = "procedureid";
    public static final String PATH_PLACEHOLDER_TOKEN_KEY = "key";

    /** Placeholder wire segments in path templates (with braces). */
    public static final String PATH_PLACEHOLDER_UPLOAD_ID =
            "{" + PATH_PLACEHOLDER_TOKEN_UPLOAD_ID + "}";

    public static final String PATH_PLACEHOLDER_PROCEDURE_ID =
            "{" + PATH_PLACEHOLDER_TOKEN_PROCEDURE_ID + "}";

    public static final String PATH_PLACEHOLDER_KEY = "{" + PATH_PLACEHOLDER_TOKEN_KEY + "}";

    public static final String ERROR_CODE_UNSUPPORTED_MEDIA_TYPE = "UNSUPPORTED_MEDIA_TYPE";

    /** Structured initiate-upload log prefix (CloudWatch filter e.g. {@code @message like /initiate_upload:/}). */
    public static final String LOG_INITIATE_UPLOAD = "initiate_upload:";

    /** Single-strategy binary PUT log prefix. */
    public static final String LOG_RECEIVE_UPLOAD = "receive_upload:";

    /** Chunked-strategy PUT log prefix. */
    public static final String LOG_RECEIVE_CHUNK = "receive_chunk:";

    /** GET upload status log prefix. */
    public static final String LOG_UPLOAD_STATUS = "upload_status:";

    /** Chunked-strategy complete (assemble) log prefix. */
    public static final String LOG_COMPLETE_UPLOAD = "complete_upload:";

    /** Chunk metadata reconcile after chunk PUT (disk scan + DB count). */
    public static final String LOG_CHUNK_METADATA = "chunk_metadata:";

    /** Lifecycle phases for structured logs (CloudWatch: {@code @message like /phase=COMPLETE/}). */
    public static final String PHASE_INITIATE = "INITIATE";

    public static final String PHASE_RECEIVE_SINGLE = "RECEIVE_SINGLE";
    public static final String PHASE_RECEIVE_CHUNK = "RECEIVE_CHUNK";
    public static final String PHASE_CHUNK_PROGRESS = "CHUNK_PROGRESS";
    public static final String PHASE_COMPLETE = "COMPLETE";
    public static final String PHASE_STATUS = "STATUS";

    /** Readable step names — search by {@code upload_id=} then read {@code phase=} / {@code step=} top to bottom. */
    public static final String STEP_REQUEST_RECEIVED = "request_received";

    public static final String STEP_REQUEST_VALIDATING = "request_validating";
    public static final String STEP_VALIDATION_PASSED = "validation_passed";
    public static final String STEP_STRATEGY_SELECTED = "strategy_selected";
    public static final String STEP_DISK_SPACE_OK = "disk_space_ok";
    public static final String STEP_PATH_RESOLVED = "path_resolved";
    public static final String STEP_DESTINATION_CLASSIFIED = "destination_classified";
    public static final String STEP_DATABASE_ROW_SAVED = "database_row_saved";
    public static final String STEP_AUDIT_LOG_WRITTEN = "audit_log_written";
    public static final String STEP_INITIATE_FINISHED = "initiate_finished";
    public static final String STEP_CHUNK_STORED_ON_DISK = "chunk_stored_on_disk";
    public static final String STEP_CHUNK_PROGRESS_UPDATED = "chunk_progress_updated";
    public static final String STEP_RECEIVE_FINISHED = "receive_finished";
    public static final String STEP_COMPLETE_STARTED = "complete_started";
    public static final String STEP_ALL_CHUNKS_VERIFIED = "all_chunks_verified";
    public static final String STEP_FILE_ASSEMBLED_AND_SAVED_COMPLETE_DONE =
            "file_assembled_and_saved_complete_done";
    public static final String STEP_TEMP_CHUNKS_DELETED = "temp_chunks_deleted";
    public static final String STEP_COMPLETE_BLOCKED_MISSING_CHUNKS = "complete_blocked_missing_chunks";
    public static final String STEP_STATUS_RETURNED = "status_returned_to_client";
    public static final String STEP_DISK_WRITE_FAILED = "disk_write_failed";

    /** Warn when chunk disk scan exceeds this duration (milliseconds). */
    public static final long CHUNK_DISK_SCAN_SLOW_WARN_THRESHOLD_MS = 100L;

    public static final String ERROR_CODE_CHUNKS_MISSING = "CHUNKS_MISSING";
    public static final String ERROR_CODE_COMPLETE_REQUIRES_RECEIVED = "COMPLETE_REQUIRES_RECEIVED";

    public static final String LOG_RESOLVE_TARGET_PATH = "resolve_target_path:";
    public static final String LOG_CLASSIFY_UPLOAD_DESTINATION = "classify_upload_destination:";
    @SuppressWarnings("unused")
    public static final String LOG_STORAGE_DESTINATION = "storage_destination:";

    public static final String ERROR_CODE_SIZE_MISMATCH = "SIZE_MISMATCH";
    public static final String ERROR_CODE_HASH_MISMATCH = "HASH_MISMATCH";
    public static final String ERROR_CODE_UPLOAD_NOT_FOUND = "UPLOAD_NOT_FOUND";

    public static String messageUploadNotFound() {
        return "No upload found with this upload_id.";
    }

    public static final String ERROR_CODE_STRATEGY_NOT_SINGLE = "STRATEGY_NOT_SINGLE";
    public static final String ERROR_CODE_STRATEGY_NOT_CHUNKED = "STRATEGY_NOT_CHUNKED";
    public static final String ERROR_CODE_FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS =
            "FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS";

    /** @deprecated use {@link #ERROR_CODE_FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS} */
    @Deprecated
    public static final String ERROR_CODE_STATE_NOT_ELIGIBLE = ERROR_CODE_FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS;
    public static final String ERROR_CODE_UPLOAD_RECEIVE_IN_PROGRESS = "UPLOAD_RECEIVE_IN_PROGRESS";
    public static final String ERROR_CODE_INVALID_CHUNK_NUMBER = "INVALID_CHUNK_NUMBER";
    /** Row metadata: {@code total_chunks} null or not positive (complete path). */
    public static final String ERROR_CODE_INVALID_TOTAL_CHUNKS = "INVALID_TOTAL_CHUNKS";

    /** Max length for {@code local_audit_log.message} column. */
    public static final int AUDIT_MESSAGE_MAX_LEN = 1000;
    public static final String ERROR_CODE_PROCEDURE_ID_REQUIRED = "PROCEDURE_ID_REQUIRED";
    public static final String ERROR_CODE_PATH_PLACEHOLDER_UNRESOLVED = "PATH_PLACEHOLDER_UNRESOLVED";
    public static final String ERROR_CODE_INVALID_TARGET_FILE_PATH = "INVALID_TARGET_FILE_PATH";
    public static final String ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH =
            "TARGET_FILE_PATH_FILE_TYPE_MISMATCH";
    public static final String ERROR_CODE_DICOM_UPLOAD_NOT_ALLOWED_FOR_TABLET =
            "DICOM_UPLOAD_NOT_ALLOWED_FOR_TABLET";
    public static final String ERROR_CODE_KEY_REQUIRED = "KEY_REQUIRED";
    public static final String ERROR_CODE_LOCAL_PATH_MISSING = "LOCAL_PATH_MISSING";
    @SuppressWarnings("unused")
    public static final String ERROR_CODE_AUDIT_PERSIST_FAILED = "AUDIT_PERSIST_FAILED";
    public static final String ERROR_CODE_FILE_NAME_MISMATCH = "FILE_NAME_MISMATCH";

    public static final String CONTENT_HASH_SHA256_PREFIX = "sha256:";
    public static final int CONTENT_HASH_SHA256_HEX_LENGTH = 64;

    /**
     * Full wire value: {@value #CONTENT_HASH_SHA256_PREFIX} plus a 64-char hex digest. Single source of truth for Bean
     * Validation and service checks. Built from literals so it is a compile-time constant for {@code @Pattern}.
     */
    public static final String FULL_CONTENT_HASH_REGEX =
            "^" + CONTENT_HASH_SHA256_PREFIX + "[a-fA-F0-9]{" + CONTENT_HASH_SHA256_HEX_LENGTH + "}$";

    public static final Pattern FULL_CONTENT_HASH_PATTERN = Pattern.compile(FULL_CONTENT_HASH_REGEX);

    public static final String MSG_INVALID_CONTENT_HASH =
            "content_hash must be in format sha256:<64 hex characters>";
    @SuppressWarnings("unused")
    public static final String MSG_INVALID_TARGET_SERVICE =
            "target_service must be one of CLOUD, LOCAL, PACS";

    private static final String MSG_FILE_NAME_MISSING_EXTENSION =
            "file_name must include a valid file extension";

    private static final String MSG_BEARER_TOKEN_REQUIRED =
            "Authorization header with Bearer access token is required";

    private static final String MSG_CONTENT_HASH_REQUIRED = "content_hash is required";

    /** Chunk size from configuration is invalid (server-side misconfiguration). */
    public static final String MSG_UPLOAD_CHUNK_CONFIG_INVALID =
            "default chunk size is misconfigured; must be positive";

    /** Declared file size implies more chunks than {@link Integer#MAX_VALUE} for current chunk configuration. */
    public static final String MSG_FILE_SIZE_EXCEEDS_CHUNKED_LIMIT =
            "file_size_bytes is too large for configured chunking";

    /** Disk safety buffer from configuration is invalid (server-side misconfiguration). */
    public static final String MSG_UPLOAD_DISK_CONFIG_INVALID =
            "disk safety buffer is misconfigured; must be non-negative";

    /**
     * Prefix for HTTP 409 when the configured upload base path already exists but is not a directory.
     * Append the normalized absolute path for diagnostics.
     */
    public static final String MSG_UPLOAD_BASE_PATH_NOT_DIRECTORY =
            "Upload base path must be a directory; configured path exists but is not a directory: ";

    private FileUploadConstants() {}

    /**
     * Log-safe JWT {@code username} / {@code file_uploads.uploaded_by}; {@code "-"} when absent for stable structured
     * logs.
     */
    public static String jwtUsernameForLog(String uploadedBy) {
        if (uploadedBy == null || uploadedBy.isBlank()) {
            return "-";
        }
        return uploadedBy;
    }

    public static String messageAllowedFileTypes(Collection<String> allowed) {
        String types =
                allowed.stream().sorted().collect(Collectors.joining(", "));
        return "file_type must be one of: " + types;
    }

    public static String messageDicomPathRequiresDicomSegment() {
        return "DICOM file_type and .dcm files must use target_file_path under /procedures/{uploadid}/dicom/";
    }

    public static String messageLegacyDicomRootPathNotSupported() {
        return "target_file_path must not use legacy /procedures/dicom/{uploadid}/; use /procedures/{uploadid}/dicom/ instead";
    }

    public static String messageDicomUploadNotAllowedForTablet(String dicomFileType) {
        return "DICOM uploads are not allowed from tablet; use CCU for "
                + dicomFileType
                + " file_type and path";
    }

    public static String messageFileNameExceedsMaxLength() {
        return String.format(
                "file_name exceeds maximum length of %d characters", MAX_FILE_NAME_LENGTH);
    }

    public static String messageInitiatedByMustBeTabletOrCcu() {
        return "initiated_by must be tablet or ccu";
    }

    public static String messageUnsafeFileName() {
        return "file_name must be a single filename without path separators or traversal segments";
    }

    public static String messageUnsupportedMediaType() {
        return "Content-Type must be application/octet-stream";
    }

    public static String messageExtensionNotValidForFileType(String fileTypeValue) {
        return "file_name extension is not valid for file_type " + fileTypeValue;
    }

    public static String messageFileNameMissingExtension() {
        return MSG_FILE_NAME_MISSING_EXTENSION;
    }

    public static String messageFileNameMismatch(String dbFileName, String targetFileName) {
        return String.format(
                "Upload file_name '%s' does not match destination file name '%s'",
                dbFileName,
                targetFileName);
    }

    public static String messageBearerTokenRequired() {
        return MSG_BEARER_TOKEN_REQUIRED;
    }

    public static String messageContentHashRequired() {
        return MSG_CONTENT_HASH_REQUIRED;
    }

    /** Chunk PUT rejected while {@code POST /complete} is assembling for the same {@code upload_id}. */
    public static String messageChunkBlockedByCompleteInProgress() {
        return "Another complete is in progress for this upload_id; retry chunk PUT shortly";
    }

    /** Client-declared payload size validation (request body field). */
    public static String messageFileSizeBytesNonNegative() {
        return "file_size_bytes must be non-negative";
    }

    /**
     * JSON integer does not fit in Java {@code long} (e.g. Jackson bind to {@code file_size_bytes}).
     */
    public static final String MSG_FILE_SIZE_BYTES_NUMERIC_RANGE =
            "file_size_bytes is out of allowed numeric range";

    public static String messageSizeMismatch(long received, long expected) {
        return String.format(
                "Received %d bytes but expected %d bytes. File discarded.",
                received,
                expected);
    }

    /** Chunk PUT: header or body size does not match computed chunk length. */
    public static String messageChunkSizeMismatch(int chunkNumber, long received, long expected) {
        return String.format(
                "Chunk %d: received %d bytes but expected %d bytes. Chunk discarded.",
                chunkNumber,
                received,
                expected);
    }

    public static final String MSG_HASH_MISMATCH =
            "SHA-256 hash does not match. File may be corrupted. Re-upload required.";

    public static final String MSG_SUCCESS_SINGLE_STORED_LOCAL_ONLY =
            "File stored local only. No Cloud transfer will occur.";

    public static final String MSG_SUCCESS_SINGLE_STORED_CLOUD_TRANSFER =
            "File stored locally. Cloud transfer will proceed automatically.";

    public static final String MSG_SUCCESS_SINGLE_STORED_PACS_TRANSFER =
            "File stored locally. Pacs transfer will proceed automatically.";

    /** @deprecated use {@link #MSG_SUCCESS_SINGLE_STORED_CLOUD_TRANSFER} */
    @Deprecated
    public static final String MSG_SUCCESS_SINGLE_STORED = MSG_SUCCESS_SINGLE_STORED_CLOUD_TRANSFER;

    /** Used when {@code /complete} downgrades to {@code receiving} so the tablet can PUT missing chunks. */
    public static String messageChunksMissingRepairMode(int missingCount) {
        return missingCount
                + " chunks missing. Upload status set to receiving; send missing chunks then call /complete again.";
    }

    public static String messageCompleteRequiresReceived(String status) {
        return "Complete not allowed until all chunks are received (status=" + status + ")";
    }

    public static String messageInvalidChunkNumber(int chunkNumber, Integer totalChunks) {
        if (totalChunks == null || totalChunks <= 0) {
            return "Chunk number " + chunkNumber + " is invalid for this upload.";
        }
        if (chunkNumber < 1) {
            return "Chunk number must be between 1 and " + totalChunks + ".";
        }
        return "Chunk number " + chunkNumber + " exceeds total_chunks (" + totalChunks + ").";
    }

    public static String messageInvalidTotalChunks() {
        return "Upload has invalid total_chunks metadata.";
    }

    public static String messageProcedureIdRequired() {
        return "procedure_id is required when target_file_path contains {procedureid}";
    }

    public static String messageKeyRequired() {
        return "target_file_path must include a literal unique key segment; {key} placeholder is not allowed";
    }

    public static String messagePathPlaceholderUnresolved(String placeholder) {
        return "Unresolved path placeholder: " + placeholder;
    }

    public static String messageTargetFilePathFileTypeMismatch() {
        return "target_file_path does not match allowed path for file_type and file_name extension";
    }

    public static String messageInvalidTargetFilePathForType(String fileType, String extension) {
        return "No allowed target_file_path template for file_type " + fileType + " and extension " + extension;
    }

    public static String messageLogFileTypeRequiredForLogBasePath(String logType) {
        return "file_type must be "
                + logType
                + " when target_file_path is under a service or audit log base path";
    }

    public static String messageLogFileTypeRequiresLogPath(String logType) {
        return "when file_type is "
                + logType
                + ", target_file_path must be under /logs/service/{uploadid}/ or /logs/audit/{uploadid}/";
    }

    public static String messageInvalidTargetFilePathFormat() {
        return "target_file_path has invalid format";
    }

    public static String messageInvalidTargetFilePathSpecialCharacters() {
        return "target_file_path contains a path segment with only special characters";
    }

    public static String messageInvalidTargetFilePathPlaceholder() {
        return "target_file_path contains an unsupported path placeholder";
    }

    public static String messageLocalPathMissing() {
        return "Upload has no local_path; initiate upload before sending bytes";
    }

    public static final class OpenApi {
        public static final String TAG_NAME = "File Upload";
        public static final String TAG_DESCRIPTION =
                "Edge file upload lifecycle: POST /initiate → PUT bytes (single body or chunked) → for chunked, "
                        + "POST /complete (scans disk; may succeed while status is receiving when all chunks present) "
                        + "→ poll GET /status as needed. CHUNKS_MISSING on complete returns missing_chunks for retry "
                        + "(HTTP 409 when prior status was receiving, HTTP 400 when prior status was received). "
                        + "Receive validation failures write a FILE_UPLOAD_FAILED audit but leave row status "
                        + "eligible for retry; terminal complete failures set status failed after rollback — "
                        + "poll GET /status or start a new upload_id. All endpoints require a valid JWT bearer token.";

        public static final String INITIATE_SUMMARY = "Initiate upload";
        public static final String INITIATE_DESCRIPTION =
                "Validates metadata, checks disk space, persists an upload row, and returns upload_id with strategy "
                        + "(single or chunked) plus chunk sizing when chunked. Requires JWT.";

        public static final String RECEIVE_SINGLE_SUMMARY = "Receive single-strategy upload";
        public static final String RECEIVE_SINGLE_DESCRIPTION =
                "Streams the full file body (application/octet-stream) for a single-strategy upload when row status "
                        + "is initiated. On success, promotes status to transfer_pending or local_only. "
                        + "Terminal business errors (size/hash/name mismatch) return retry=false; status is set to "
                        + "failed after rollback — start a new upload_id via POST /initiate. "
                        + "Non-terminal validation failures write FILE_UPLOAD_FAILED audit after rollback without "
                        + "changing row status. Returns HTTP 200 even when the success audit row fails (a compensating "
                        + "audit is written). Requires JWT.";

        public static final String RECEIVE_CHUNK_SUMMARY = "Receive upload chunk";
        public static final String RECEIVE_CHUNK_DESCRIPTION =
                "Streams one chunk (application/octet-stream) for a chunked-strategy upload. "
                        + "Allowed while status is initiated, receiving, or received (idempotent repair / re-upload); "
                        + "parallel PUTs for different chunk numbers are supported. Response status follows disk truth: "
                        + "receiving until all chunk files are present, then received. When POST /complete is in flight "
                        + "for this upload_id, returns 409 UPLOAD_RECEIVE_IN_PROGRESS with retry=true. Terminal statuses "
                        + "(transfer_pending, local_only, failed, etc.) return 409 with retry=false. Validation failures "
                        + "write FILE_UPLOAD_FAILED audit after rollback without changing row status. Requires JWT.";

        public static final String COMPLETE_SUMMARY = "Complete chunked upload";
        public static final String COMPLETE_DESCRIPTION =
                "Verifies all chunk files on disk, assembles the final file, and hash-checks the result. "
                        + "When status is initiated, returns 409 COMPLETE_REQUIRES_RECEIVED. When status is receiving "
                        + "or received and chunks are missing, reconciles receivedchunks to disk, keeps or sets status "
                        + "receiving, and returns CHUNKS_MISSING (409 when prior status was receiving, 400 when prior "
                        + "status was received) so the tablet can PUT missing chunks and call /complete again. When "
                        + "status is receiving but all chunks are on disk, assembly proceeds (disk is source of truth). "
                        + "Terminal business errors (size/hash/name/invalid total_chunks) return retry=false; "
                        + "status is set to failed after rollback and a FILE_UPLOAD_FAILED audit is written — "
                        + "the same upload_id cannot be retried. Idempotent HTTP 200 when status is already "
                        + "transfer_pending or local_only. Requires JWT.";

        public static final String STATUS_SUMMARY = "Get upload status";
        public static final String STATUS_DESCRIPTION =
                "Returns current upload status for polling. For chunked uploads in receiving, includes "
                        + "chunks_received, total_chunks, and chunk_list_received from disk. For received, reports "
                        + "full chunk progress (client may call /complete). After CHUNKS_MISSING on complete, status "
                        + "is receiving with reconciled chunks_received. For failed (terminal complete errors), "
                        + "includes retry_count. Requires JWT.";

        public static final String RESPONSE_400_INITIATE_DESCRIPTION =
                "Validation failure (VALIDATION_ERROR), invalid metadata (INVALID_METADATA), path/type validation, "
                        + "malformed JSON (BAD_REQUEST_BODY), or numeric range errors (FILE_SIZE_BYTES_NUMERIC_RANGE)";
        public static final String RESPONSE_400_RECEIVE_DESCRIPTION =
                "Invalid upload_id (INVALID_UPLOAD_ID), strategy mismatch (STRATEGY_NOT_SINGLE / STRATEGY_NOT_CHUNKED), "
                        + "size mismatch (SIZE_MISMATCH), invalid chunk number (INVALID_CHUNK_NUMBER), "
                        + "missing local path (LOCAL_PATH_MISSING), or file name without extension (FILE_NAME_MISMATCH) — "
                        + "single-strategy terminal size/name errors set row status failed after rollback";
        public static final String RESPONSE_400_COMPLETE_DESCRIPTION =
                "Missing chunks after received-status repair downgrade (CHUNKS_MISSING), strategy mismatch "
                        + "(STRATEGY_NOT_CHUNKED), assembled size mismatch (SIZE_MISMATCH), invalid total_chunks metadata "
                        + "(INVALID_TOTAL_CHUNKS), or file name without extension (FILE_NAME_MISMATCH) — terminal complete "
                        + "errors set row status failed after rollback";
        public static final String RESPONSE_409_COMPLETE_DESCRIPTION =
                "Complete before first chunk (COMPLETE_REQUIRES_RECEIVED when status is initiated), missing chunks "
                        + "when status is receiving (CHUNKS_MISSING), concurrent complete in progress "
                        + "(UPLOAD_RECEIVE_IN_PROGRESS), ineligible status (FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS), "
                        + "SHA-256 mismatch (HASH_MISMATCH), or destination file name mismatch (FILE_NAME_MISMATCH) — "
                        + "terminal complete errors set row status failed after rollback";
        public static final String RESPONSE_401_DESCRIPTION = "Missing, invalid, or expired JWT bearer token";
        public static final String RESPONSE_404_DESCRIPTION = "No upload found (UPLOAD_NOT_FOUND)";
        public static final String RESPONSE_409_DESCRIPTION =
                "Concurrent receive in progress (UPLOAD_RECEIVE_IN_PROGRESS), ineligible status "
                        + "(FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS), SHA-256 mismatch on single PUT (HASH_MISMATCH, "
                        + "retry=false — row becomes failed), or destination file name mismatch (FILE_NAME_MISMATCH, "
                        + "retry=false — row becomes failed)";
        public static final String RESPONSE_409_CHUNK_RECEIVED_DESCRIPTION =
                "POST /complete in progress for this upload_id (UPLOAD_RECEIVE_IN_PROGRESS, retry=true on chunk PUT), "
                        + "or ineligible status (FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS, retry=false)";
        public static final String RESPONSE_415_DESCRIPTION =
                "Content-Type is not application/octet-stream";
        public static final String RESPONSE_500_DESCRIPTION =
                "I/O, audit, database, or unexpected server error";
        public static final String RESPONSE_503_DESCRIPTION = "Transient database error (DATABASE_TRANSIENT_ERROR)";
        public static final String RESPONSE_507_DESCRIPTION = "Insufficient local disk space (INSUFFICIENT_STORAGE)";

        private OpenApi() {}
    }
}
