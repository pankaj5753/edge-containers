package com.snnsportmed.edgeapp.openapi;

/**
 * Example JSON payloads for File Upload OpenAPI documentation.
 * <p>
 * Business errors on upload endpoints use {@code StructuredAuthErrorResponse} ({@code status}, {@code error_code},
 * {@code message}, {@code retry}). Initiate validation and malformed-body errors may use {@code ApiErrorResponse}
 * ({@code status} as HTTP code, {@code error_code}). Terminal complete failures set row status {@code failed} after
 * rollback — poll {@code GET /status}; the HTTP error body does not include the persisted status.
 */
public final class FileUploadOpenApiExamples {

    private FileUploadOpenApiExamples() {}

    public static final String EXAMPLE_UPLOAD_ID = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

    public static final String EXAMPLE_CONTENT_HASH =
            "sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaabbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
                    + "ccccccccccccccccccccccccccccccccdddddddddddddddddddddddddddddddd";

    public static final String INITIATE_200 = """
            {
              "upload_id": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
              "status": "initiated",
              "strategy": "chunked",
              "chunk_size_bytes": 5242880,
              "total_chunks": 10
            }""";

    public static final String INITIATE_REQUEST_TABLET_VIDEO =
            """
            {
              "procedure_id": 100,
              "file_type": "video",
              "file_name": "clip.mp4",
              "file_size_bytes": 52428800,
              "content_hash": \"""" + EXAMPLE_CONTENT_HASH + """
            ",
              "target_file_path": "/procedures/{uploadid}/public/{procedureid}/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/videos/original/",
              "initiated_by": "tablet"
            }""";

    public static final String INITIATE_REQUEST_CCU_DICOM =
            """
            {
              "procedure_id": 4821,
              "file_type": "dicom",
              "file_name": "study.dcm",
              "file_size_bytes": 1048576,
              "content_hash": \"""" + EXAMPLE_CONTENT_HASH + """
            ",
              "target_file_path": "/procedures/{uploadid}/dicom/{procedureid}/others/original/",
              "initiated_by": "ccu"
            }""";

    public static final String SINGLE_PUT_200 = """
            {
              "upload_id": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
              "status": "transfer_pending",
              "file_name": "clip.mp4",
              "file_size_bytes": 52428800,
              "hash_verified": true,
              "message": "File stored locally. Cloud transfer will proceed automatically."
            }""";

    public static final String CHUNK_PUT_200 = """
            {
              "upload_id": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
              "chunk_number": 7,
              "chunks_received": 7,
              "total_chunks": 50,
              "status": "receiving"
            }""";

    public static final String CHUNK_PUT_200_ALL_RECEIVED = """
            {
              "upload_id": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
              "chunk_number": 50,
              "chunks_received": 50,
              "total_chunks": 50,
              "status": "received"
            }""";

    public static final String COMPLETE_200 = """
            {
              "upload_id": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
              "status": "transfer_pending",
              "file_name": "procedure_video.mp4",
              "file_size_bytes": 52428800,
              "hash_verified": true,
              "total_chunks_assembled": 10,
              "message": "File stored locally. Cloud transfer will proceed automatically."
            }""";

    public static final String STATUS_200 = """
            {
              "upload_id": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
              "status": "receiving",
              "file_name": "clip.mp4",
              "procedure_id": "100",
              "strategy": "chunked",
              "chunks_received": 3,
              "total_chunks": 10,
              "chunk_list_received": [1, 2, 3]
            }""";

    public static final String STATUS_200_RECEIVED = """
            {
              "upload_id": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
              "status": "received",
              "file_name": "clip.mp4",
              "procedure_id": "100",
              "strategy": "chunked",
              "chunks_received": 10,
              "total_chunks": 10
            }""";

    public static final String STATUS_200_FAILED = """
            {
              "upload_id": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
              "status": "failed",
              "file_name": "clip.mp4",
              "procedure_id": "100",
              "strategy": "chunked",
              "retry_count": 0
            }""";

    public static final String VALIDATION_ERROR = """
            {
              "status": "error",
              "error_code": "VALIDATION_ERROR",
              "message": "file_type: file_type is required",
              "retry": false
            }""";

    public static final String INVALID_METADATA = """
            {
              "status": "error",
              "error_code": "INVALID_METADATA",
              "message": "Authorization header with Bearer access token is required"
            }""";

    public static final String BAD_REQUEST_BODY = """
            {
              "status": 400,
              "error_code": "BAD_REQUEST_BODY",
              "message": "Request body could not be parsed"
            }""";

    public static final String FILE_SIZE_BYTES_NUMERIC_RANGE = """
            {
              "status": 400,
              "error_code": "FILE_SIZE_BYTES_NUMERIC_RANGE",
              "message": "file_size_bytes is out of allowed numeric range"
            }""";

    public static final String UPLOAD_NOT_FOUND = """
            {
              "status": "error",
              "error_code": "UPLOAD_NOT_FOUND",
              "message": "No upload found with this upload_id.",
              "retry": false
            }""";

    public static final String INVALID_CHUNK_NUMBER = """
            {
              "status": "error",
              "error_code": "INVALID_CHUNK_NUMBER",
              "message": "Chunk number 55 exceeds total_chunks (50).",
              "retry": false
            }""";

    public static final String CHUNKS_MISSING = """
            {
              "status": "error",
              "error_code": "CHUNKS_MISSING",
              "message": "3 chunks missing. Upload status set to receiving; send missing chunks then call /complete again.",
              "missing_chunks": [12, 33, 47],
              "chunks_received": 47,
              "total_chunks": 50,
              "retry_missing_chunks": true
            }""";

    public static final String COMPLETE_REQUIRES_RECEIVED = """
            {
              "status": "error",
              "error_code": "COMPLETE_REQUIRES_RECEIVED",
              "message": "Complete not allowed until all chunks are received (status=initiated)",
              "retry": true
            }""";

    /** Early complete while status is receiving — HTTP 409, same body as repair CHUNKS_MISSING (HTTP 400). */
    public static final String CHUNKS_MISSING_RECEIVING = """
            {
              "status": "error",
              "error_code": "CHUNKS_MISSING",
              "message": "3 chunks missing. Upload status set to receiving; send missing chunks then call /complete again.",
              "missing_chunks": [12, 33, 47],
              "chunks_received": 47,
              "total_chunks": 50,
              "retry_missing_chunks": true
            }""";

    public static final String FILE_STATUS_NOT_ELIGIBLE = """
            {
              "status": "error",
              "error_code": "FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS",
              "message": "Upload is not eligible for receive (status=transfer_pending)",
              "retry": false
            }""";

    /** Single-receive hash mismatch — terminal; row becomes failed after rollback. */
    public static final String HASH_MISMATCH_RECEIVE = """
            {
              "status": "error",
              "error_code": "HASH_MISMATCH",
              "message": "SHA-256 hash does not match. File may be corrupted. Re-upload required.",
              "retry": false,
              "uploadStatus": "failed"
            }""";

    /** Single-receive size mismatch — terminal; row becomes failed after rollback. */
    public static final String SIZE_MISMATCH_RECEIVE = """
            {
              "status": "error",
              "error_code": "SIZE_MISMATCH",
              "message": "Received 2 bytes but expected 999 bytes. File discarded.",
              "retry": false,
              "uploadStatus": "failed"
            }""";

    /** Complete hash mismatch — terminal; row becomes failed after rollback. */
    public static final String COMPLETE_HASH_MISMATCH = """
            {
              "status": "error",
              "error_code": "HASH_MISMATCH",
              "message": "SHA-256 hash does not match. File may be corrupted. Re-upload required.",
              "retry": false
            }""";

    /** Single-receive destination file name mismatch (409) — terminal. */
    public static final String FILE_NAME_MISMATCH = """
            {
              "status": "error",
              "error_code": "FILE_NAME_MISMATCH",
              "message": "Upload file_name 'clip.mp4' does not match destination file name 'study.mp4'",
              "retry": false,
              "uploadStatus": "failed"
            }""";

    /** Complete destination file name mismatch (409). */
    public static final String COMPLETE_FILE_NAME_MISMATCH = """
            {
              "status": "error",
              "error_code": "FILE_NAME_MISMATCH",
              "message": "Upload file_name 'clip.mp4' does not match destination file name 'study.mp4'",
              "retry": false
            }""";

    /** Complete file name missing extension (400). */
    public static final String COMPLETE_FILE_NAME_MISMATCH_400 = """
            {
              "status": "error",
              "error_code": "FILE_NAME_MISMATCH",
              "message": "file_name must include a valid file extension",
              "retry": false
            }""";

    public static final String COMPLETE_SIZE_MISMATCH = """
            {
              "status": "error",
              "error_code": "SIZE_MISMATCH",
              "message": "Received 4 bytes but expected 999 bytes. File discarded.",
              "retry": false
            }""";

    public static final String COMPLETE_INVALID_TOTAL_CHUNKS = """
            {
              "status": "error",
              "error_code": "INVALID_TOTAL_CHUNKS",
              "message": "Upload has invalid total_chunks metadata.",
              "retry": false
            }""";

    public static final String UPLOAD_RECEIVE_IN_PROGRESS = """
            {
              "status": "error",
              "error_code": "UPLOAD_RECEIVE_IN_PROGRESS",
              "message": "Another receive is in progress for this upload_id",
              "retry": false
            }""";

    public static final String UPLOAD_COMPLETE_IN_PROGRESS = """
            {
              "status": "error",
              "error_code": "UPLOAD_RECEIVE_IN_PROGRESS",
              "message": "Another complete is in progress for this upload_id",
              "retry": false
            }""";

    /** Chunk PUT blocked while POST /complete is assembling — temporary; client should retry. */
    public static final String UPLOAD_CHUNK_BLOCKED_BY_COMPLETE = """
            {
              "status": "error",
              "error_code": "UPLOAD_RECEIVE_IN_PROGRESS",
              "message": "Another complete is in progress for this upload_id; retry chunk PUT shortly",
              "retry": true
            }""";

    public static final String UNSUPPORTED_MEDIA_TYPE = """
            {
              "status": 415,
              "error_code": "UNSUPPORTED_MEDIA_TYPE",
              "message": "Content-Type must be application/octet-stream"
            }""";

    public static final String INSUFFICIENT_STORAGE = """
            {
              "status": 507,
              "error_code": "INSUFFICIENT_STORAGE",
              "message": "Not enough local disk space available to perform this operation. "
            }""";

    public static final String JWT_UNAUTHORIZED = """
            {
              "error": "unauthorized",
              "error_code": "AUTH_TOKEN_INVALID"
            }""";

    public static final String INTERNAL_SERVER_ERROR = """
            {
              "status": 500,
              "error_code": "INTERNAL_SERVER_ERROR",
              "message": "An unexpected error occurred"
            }""";

    public static final String DATABASE_TRANSIENT_ERROR = """
            {
              "status": 503,
              "error_code": "DATABASE_TRANSIENT_ERROR",
              "message": "Database is temporarily unavailable. Please retry later."
            }""";

}
