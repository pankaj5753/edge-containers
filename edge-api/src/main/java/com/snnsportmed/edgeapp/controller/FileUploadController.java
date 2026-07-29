package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.request.FileUploadInitiateRequest;
import com.snnsportmed.edgeapp.dto.response.ApiErrorResponse;
import com.snnsportmed.edgeapp.dto.response.FileUploadChunkReceivedResponse;
import com.snnsportmed.edgeapp.dto.response.FileUploadChunksMissingErrorResponse;
import com.snnsportmed.edgeapp.dto.response.FileUploadCompleteResponse;
import com.snnsportmed.edgeapp.dto.response.FileUploadInitiateResponse;
import com.snnsportmed.edgeapp.dto.response.FileUploadSinglePutResponse;
import com.snnsportmed.edgeapp.dto.response.FileUploadStatusResponse;
import com.snnsportmed.edgeapp.dto.response.JwtUnauthorizedErrorResponse;
import com.snnsportmed.edgeapp.dto.response.StandardErrorResponse;
import com.snnsportmed.edgeapp.dto.response.StructuredAuthErrorResponse;
import com.snnsportmed.edgeapp.openapi.FileUploadOpenApiExamples;
import com.snnsportmed.edgeapp.security.JwtUsernameExtractor;
import com.snnsportmed.edgeapp.service.FileUploadCompleteService;
import com.snnsportmed.edgeapp.service.FileUploadInitiateService;
import com.snnsportmed.edgeapp.service.FileUploadReceiveChunkService;
import com.snnsportmed.edgeapp.service.FileUploadReceiveSingleService;
import com.snnsportmed.edgeapp.service.FileUploadStatusQueryService;
import com.snnsportmed.edgeapp.service.impl.FileUploadLogSupport;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST entry points for file uploads under {@code /api/uploads}.
 * <p>
 * <b>Happy path</b>
 * <ol>
 *   <li>{@code POST .../initiate} — validate metadata, create row ({@code initiated}), return strategy.</li>
 *   <li>Send bytes: {@code PUT .../{upload_id}} (single) or {@code PUT .../{upload_id}/chunks/{n}} (chunked).</li>
 *   <li>Chunked only: {@code POST .../{upload_id}/complete} assembles when all chunks are on disk (may succeed while
 *       status is still {@code receiving}; returns {@code CHUNKS_MISSING} when chunks are missing).</li>
 *   <li>{@code GET .../{upload_id}/status} — poll progress, chunk lists, transfer state, or terminal {@code failed}.</li>
 * </ol>
 * <p>
 * <b>Failure semantics</b>
 * <ul>
 *   <li>Receive validation errors — audit only; row status stays eligible ({@code initiated} / {@code receiving} / {@code received}).</li>
 *   <li>Complete terminal errors — row becomes {@code failed} after rollback; same {@code upload_id} cannot retry.</li>
 *   <li>{@code CHUNKS_MISSING} on complete — row reconciled to {@code receiving}; client PUTs missing chunks and retries complete (409 when prior status was {@code receiving}, 400 when prior status was {@code received}).</li>
 * </ul>
 * All endpoints require a valid JWT bearer token; receive and complete paths also validate the Bearer header.
 */
@Slf4j
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/uploads")
@Tag(
        name = FileUploadConstants.OpenApi.TAG_NAME,
        description = FileUploadConstants.OpenApi.TAG_DESCRIPTION)
public class FileUploadController {

    private final FileUploadInitiateService fileUploadInitiateService;
    private final FileUploadReceiveSingleService fileUploadReceiveSingleService;
    private final FileUploadReceiveChunkService fileUploadReceiveChunkService;
    private final FileUploadCompleteService fileUploadCompleteService;
    private final FileUploadStatusQueryService fileUploadStatusQueryService;

    /**
     * Starts a new upload.
     * <p>
     * 1. Logs the incoming metadata (file type, size, target path, {@code initiated_by}).
     * 2. Delegates to {@link FileUploadInitiateService} for validation (device-specific path prefix rules),
     *    disk check, DB row, and audit.
     * 3. Returns {@code upload_id}, strategy (single or chunked), and chunk sizing when chunked.
     */
    @Operation(
            summary = FileUploadConstants.OpenApi.INITIATE_SUMMARY,
            description = FileUploadConstants.OpenApi.INITIATE_DESCRIPTION)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Upload initiated",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FileUploadInitiateResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.INITIATE_200))),
            @ApiResponse(
                    responseCode = "400",
                    description = FileUploadConstants.OpenApi.RESPONSE_400_INITIATE_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {
                                StructuredAuthErrorResponse.class,
                                StandardErrorResponse.class,
                                ApiErrorResponse.class
                            }),
                            examples = {
                                    @ExampleObject(
                                            name = "VALIDATION_ERROR",
                                            value = FileUploadOpenApiExamples.VALIDATION_ERROR),
                                    @ExampleObject(
                                            name = "INVALID_METADATA",
                                            value = FileUploadOpenApiExamples.INVALID_METADATA),
                                    @ExampleObject(
                                            name = "BAD_REQUEST_BODY",
                                            value = FileUploadOpenApiExamples.BAD_REQUEST_BODY),
                                    @ExampleObject(
                                            name = "FILE_SIZE_BYTES_NUMERIC_RANGE",
                                            value = FileUploadOpenApiExamples.FILE_SIZE_BYTES_NUMERIC_RANGE)
                            })),
            @ApiResponse(
                    responseCode = "401",
                    description = FileUploadConstants.OpenApi.RESPONSE_401_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = JwtUnauthorizedErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.JWT_UNAUTHORIZED))),
            @ApiResponse(
                    responseCode = "409",
                    description = "Upload base path misconfiguration (UPLOAD_BASE_PATH_INVALID)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = FileUploadConstants.OpenApi.RESPONSE_500_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.INTERNAL_SERVER_ERROR))),
            @ApiResponse(
                    responseCode = "503",
                    description = FileUploadConstants.OpenApi.RESPONSE_503_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.DATABASE_TRANSIENT_ERROR))),
            @ApiResponse(
                    responseCode = "507",
                    description = FileUploadConstants.OpenApi.RESPONSE_507_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.INSUFFICIENT_STORAGE)))
    })
    @PostMapping(
            value = "/initiate",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FileUploadInitiateResponse> initiateUpload(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Upload metadata including file type, size, content hash, and target path template.",
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FileUploadInitiateRequest.class),
                            examples = {
                                    @ExampleObject(
                                            name = "tablet_video",
                                            summary = "Tablet video upload",
                                            value = FileUploadOpenApiExamples.INITIATE_REQUEST_TABLET_VIDEO),
                                    @ExampleObject(
                                            name = "ccu_dicom",
                                            summary = "CCU DICOM upload",
                                            value = FileUploadOpenApiExamples.INITIATE_REQUEST_CCU_DICOM)
                            }))
            @Valid
            @RequestBody
            FileUploadInitiateRequest request,
            HttpServletRequest httpRequest) {

        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_INITIATE_UPLOAD,
                null,
                FileUploadConstants.PHASE_INITIATE,
                FileUploadConstants.STEP_REQUEST_RECEIVED,
                "file_type="
                        + request.getFiletype()
                        + " file_size_bytes="
                        + request.getFilesizebytes()
                        + " target_file_path="
                        + request.getTargetfilepath(),
                JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse(null));

        FileUploadInitiateResponse response = fileUploadInitiateService.initiateUpload(request, httpRequest);
        return ResponseEntity.ok(response);
    }

    /**
     * Receives the full file body for a single-strategy upload.
     * <p>
     * 1. Logs content type, length, and client IP.
     * 2. Streams {@code application/octet-stream} body to disk via {@link FileUploadReceiveSingleService}.
     * 3. On success, returns status {@code transfer_pending} or {@code local_only}.
     * 4. On validation failure (size/hash/name), returns 409 with {@code retry=true}; row stays {@code initiated}.
     */
    @Operation(
            summary = FileUploadConstants.OpenApi.RECEIVE_SINGLE_SUMMARY,
            description = FileUploadConstants.OpenApi.RECEIVE_SINGLE_DESCRIPTION)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "File bytes stored",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FileUploadSinglePutResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.SINGLE_PUT_200))),
            @ApiResponse(
                    responseCode = "400",
                    description = FileUploadConstants.OpenApi.RESPONSE_400_RECEIVE_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {StructuredAuthErrorResponse.class, StandardErrorResponse.class}),
                            examples = {
                                    @ExampleObject(
                                            name = "INVALID_UPLOAD_ID",
                                            value = FileUploadOpenApiExamples.VALIDATION_ERROR),
                                    @ExampleObject(
                                            name = "INVALID_METADATA",
                                            value = FileUploadOpenApiExamples.INVALID_METADATA),
                                    @ExampleObject(
                                            name = "SIZE_MISMATCH",
                                            value = FileUploadOpenApiExamples.SIZE_MISMATCH_RECEIVE)
                            })),
            @ApiResponse(
                    responseCode = "401",
                    description = FileUploadConstants.OpenApi.RESPONSE_401_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = JwtUnauthorizedErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.JWT_UNAUTHORIZED))),
            @ApiResponse(
                    responseCode = "404",
                    description = FileUploadConstants.OpenApi.RESPONSE_404_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = StructuredAuthErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.UPLOAD_NOT_FOUND))),
            @ApiResponse(
                    responseCode = "409",
                    description = FileUploadConstants.OpenApi.RESPONSE_409_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = StructuredAuthErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "FILE_STATUS_NOT_ELIGIBLE",
                                            value = FileUploadOpenApiExamples.FILE_STATUS_NOT_ELIGIBLE),
                                    @ExampleObject(
                                            name = "HASH_MISMATCH",
                                            value = FileUploadOpenApiExamples.HASH_MISMATCH_RECEIVE),
                                    @ExampleObject(
                                            name = "FILE_NAME_MISMATCH",
                                            value = FileUploadOpenApiExamples.FILE_NAME_MISMATCH),
                                    @ExampleObject(
                                            name = "UPLOAD_RECEIVE_IN_PROGRESS",
                                            value = FileUploadOpenApiExamples.UPLOAD_RECEIVE_IN_PROGRESS)
                            })),
            @ApiResponse(
                    responseCode = "415",
                    description = FileUploadConstants.OpenApi.RESPONSE_415_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.UNSUPPORTED_MEDIA_TYPE))),
            @ApiResponse(
                    responseCode = "500",
                    description = FileUploadConstants.OpenApi.RESPONSE_500_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.INTERNAL_SERVER_ERROR))),
            @ApiResponse(
                    responseCode = "503",
                    description = FileUploadConstants.OpenApi.RESPONSE_503_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.DATABASE_TRANSIENT_ERROR)))
    })
    @PutMapping(
            value = "/{upload_id}",
            consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FileUploadSinglePutResponse> receiveSingle(
            @Parameter(
                    description = "UUID returned from POST /api/uploads/initiate",
                    example = FileUploadOpenApiExamples.EXAMPLE_UPLOAD_ID,
                    required = true)
            @PathVariable("upload_id")
            String uploadId,
            HttpServletRequest httpRequest) {

        long contentLen = httpRequest.getContentLengthLong();
        String contentLenStr = contentLen < 0 ? "unknown" : String.valueOf(contentLen);
        String clientIpStart = ClientIpResolver.resolve(httpRequest);
        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_RECEIVE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_RECEIVE_SINGLE,
                FileUploadConstants.STEP_REQUEST_RECEIVED,
                "content_type="
                        + (httpRequest.getContentType() != null ? httpRequest.getContentType() : "-")
                        + " content_length="
                        + contentLenStr
                        + " remote_addr="
                        + (StringUtils.hasText(clientIpStart) ? clientIpStart : "-"),
                JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse(null));

        FileUploadSinglePutResponse body = fileUploadReceiveSingleService.receiveSingleUpload(uploadId, httpRequest);
        return ResponseEntity.ok(body);
    }

    /**
     * Receives one chunk for a chunked-strategy upload.
     * <p>
     * 1. Logs chunk number, content length, and client IP.
     * 2. Delegates streaming and storage to {@link FileUploadReceiveChunkService}.
     * 3. Returns chunk progress from disk reconciliation: {@code receiving} or {@code received}.
     *    When {@code POST /complete} is in flight, returns 409 {@code UPLOAD_RECEIVE_IN_PROGRESS} with
     *    {@code retry=true}. Terminal statuses return 409 with {@code retry=false}.
     */
    @Operation(
            summary = FileUploadConstants.OpenApi.RECEIVE_CHUNK_SUMMARY,
            description = FileUploadConstants.OpenApi.RECEIVE_CHUNK_DESCRIPTION)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Chunk stored",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FileUploadChunkReceivedResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "receiving",
                                            value = FileUploadOpenApiExamples.CHUNK_PUT_200),
                                    @ExampleObject(
                                            name = "received",
                                            value = FileUploadOpenApiExamples.CHUNK_PUT_200_ALL_RECEIVED)
                            })),
            @ApiResponse(
                    responseCode = "400",
                    description = FileUploadConstants.OpenApi.RESPONSE_400_RECEIVE_DESCRIPTION
                            + " (includes INVALID_CHUNK_NUMBER, STRATEGY_NOT_CHUNKED)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {StructuredAuthErrorResponse.class, StandardErrorResponse.class}),
                            examples = {
                                    @ExampleObject(
                                            name = "INVALID_CHUNK_NUMBER",
                                            value = FileUploadOpenApiExamples.INVALID_CHUNK_NUMBER),
                                    @ExampleObject(
                                            name = "INVALID_METADATA",
                                            value = FileUploadOpenApiExamples.INVALID_METADATA)
                            })),
            @ApiResponse(
                    responseCode = "401",
                    description = FileUploadConstants.OpenApi.RESPONSE_401_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = JwtUnauthorizedErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.JWT_UNAUTHORIZED))),
            @ApiResponse(
                    responseCode = "404",
                    description = FileUploadConstants.OpenApi.RESPONSE_404_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = StructuredAuthErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.UPLOAD_NOT_FOUND))),
            @ApiResponse(
                    responseCode = "409",
                    description = FileUploadConstants.OpenApi.RESPONSE_409_CHUNK_RECEIVED_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = StructuredAuthErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "UPLOAD_CHUNK_BLOCKED_BY_COMPLETE",
                                            value = FileUploadOpenApiExamples.UPLOAD_CHUNK_BLOCKED_BY_COMPLETE),
                                    @ExampleObject(
                                            name = "FILE_STATUS_NOT_ELIGIBLE",
                                            value = FileUploadOpenApiExamples.FILE_STATUS_NOT_ELIGIBLE)
                            })),
            @ApiResponse(
                    responseCode = "415",
                    description = FileUploadConstants.OpenApi.RESPONSE_415_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.UNSUPPORTED_MEDIA_TYPE))),
            @ApiResponse(
                    responseCode = "500",
                    description = FileUploadConstants.OpenApi.RESPONSE_500_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.INTERNAL_SERVER_ERROR))),
            @ApiResponse(
                    responseCode = "503",
                    description = FileUploadConstants.OpenApi.RESPONSE_503_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.DATABASE_TRANSIENT_ERROR)))
    })
    @PutMapping(
            value = "/{upload_id}/chunks/{chunk_number}",
            consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FileUploadChunkReceivedResponse> receiveChunk(
            @Parameter(
                    description = "UUID returned from POST /api/uploads/initiate",
                    example = FileUploadOpenApiExamples.EXAMPLE_UPLOAD_ID,
                    required = true)
            @PathVariable("upload_id")
            String uploadId,
            @Parameter(description = "1-based chunk index (1 .. total_chunks)", example = "7", required = true)
            @PathVariable("chunk_number")
            int chunkNumber,
            HttpServletRequest httpRequest) {

        long contentLen = httpRequest.getContentLengthLong();
        String contentLenStr = contentLen < 0 ? "unknown" : String.valueOf(contentLen);
        String clientIp = ClientIpResolver.resolve(httpRequest);
        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_RECEIVE_CHUNK,
                uploadId,
                FileUploadConstants.PHASE_RECEIVE_CHUNK,
                FileUploadConstants.STEP_REQUEST_RECEIVED,
                "chunk_number="
                        + chunkNumber
                        + " content_type="
                        + (httpRequest.getContentType() != null ? httpRequest.getContentType() : "-")
                        + " content_length="
                        + contentLenStr
                        + " remote_addr="
                        + (StringUtils.hasText(clientIp) ? clientIp : "-"),
                JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse(null));

        FileUploadChunkReceivedResponse body =
                fileUploadReceiveChunkService.receiveChunk(uploadId, chunkNumber, httpRequest);
        return ResponseEntity.ok(body);
    }

    /**
     * Completes a chunked upload by assembling chunk files on disk into the final asset.
     * <p>
     * 1. Logs the complete request for the given {@code upload_id}.
     * 2. Delegates to {@link FileUploadCompleteService} to scan disk, verify chunks, assemble, and hash-check.
     * 3. Returns 409 {@code COMPLETE_REQUIRES_RECEIVED} when status is {@code initiated}.
     * 4. Returns 409 {@code CHUNKS_MISSING} when status is {@code receiving} and chunks are missing; 400
     *    {@code CHUNKS_MISSING} when status was {@code received} but disk has gaps (repair downgrade).
     * 5. Returns {@code transfer_pending}, {@code local_only}, or idempotent HTTP 200 when already stored.
     * 6. Terminal errors ({@code SIZE_MISMATCH}, {@code HASH_MISMATCH}, {@code FILE_NAME_MISMATCH},
     *    {@code INVALID_TOTAL_CHUNKS}) set row status {@code failed} after rollback — client must use a new upload_id.
     * <p>
     * Production log keys: {@code complete_upload:complete_started}, {@code chunks_missing},
     * {@code chunks_missing_early_complete}, {@code complete_done}.
     */
    @Operation(
            summary = FileUploadConstants.OpenApi.COMPLETE_SUMMARY,
            description = FileUploadConstants.OpenApi.COMPLETE_DESCRIPTION)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Chunks assembled and file stored (or idempotent success when already complete)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FileUploadCompleteResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.COMPLETE_200))),
            @ApiResponse(
                    responseCode = "400",
                    description = FileUploadConstants.OpenApi.RESPONSE_400_COMPLETE_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {
                                StructuredAuthErrorResponse.class,
                                FileUploadChunksMissingErrorResponse.class,
                                ApiErrorResponse.class
                            }),
                            examples = {
                                    @ExampleObject(
                                            name = "CHUNKS_MISSING",
                                            value = FileUploadOpenApiExamples.CHUNKS_MISSING),
                                    @ExampleObject(
                                            name = "SIZE_MISMATCH",
                                            value = FileUploadOpenApiExamples.COMPLETE_SIZE_MISMATCH),
                                    @ExampleObject(
                                            name = "INVALID_TOTAL_CHUNKS",
                                            value = FileUploadOpenApiExamples.COMPLETE_INVALID_TOTAL_CHUNKS),
                                    @ExampleObject(
                                            name = "FILE_NAME_MISMATCH",
                                            value = FileUploadOpenApiExamples.COMPLETE_FILE_NAME_MISMATCH_400),
                                    @ExampleObject(
                                            name = "STRATEGY_NOT_CHUNKED",
                                            value = FileUploadOpenApiExamples.VALIDATION_ERROR)
                            })),
            @ApiResponse(
                    responseCode = "401",
                    description = FileUploadConstants.OpenApi.RESPONSE_401_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = JwtUnauthorizedErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.JWT_UNAUTHORIZED))),
            @ApiResponse(
                    responseCode = "404",
                    description = FileUploadConstants.OpenApi.RESPONSE_404_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = StructuredAuthErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.UPLOAD_NOT_FOUND))),
            @ApiResponse(
                    responseCode = "409",
                    description = FileUploadConstants.OpenApi.RESPONSE_409_COMPLETE_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {
                                StructuredAuthErrorResponse.class,
                                FileUploadChunksMissingErrorResponse.class
                            }),
                            examples = {
                                    @ExampleObject(
                                            name = "COMPLETE_REQUIRES_RECEIVED",
                                            value = FileUploadOpenApiExamples.COMPLETE_REQUIRES_RECEIVED),
                                    @ExampleObject(
                                            name = "CHUNKS_MISSING_RECEIVING",
                                            value = FileUploadOpenApiExamples.CHUNKS_MISSING_RECEIVING),
                                    @ExampleObject(
                                            name = "FILE_STATUS_NOT_ELIGIBLE",
                                            value = FileUploadOpenApiExamples.FILE_STATUS_NOT_ELIGIBLE),
                                    @ExampleObject(
                                            name = "HASH_MISMATCH",
                                            value = FileUploadOpenApiExamples.COMPLETE_HASH_MISMATCH),
                                    @ExampleObject(
                                            name = "FILE_NAME_MISMATCH",
                                            value = FileUploadOpenApiExamples.COMPLETE_FILE_NAME_MISMATCH),
                                    @ExampleObject(
                                            name = "UPLOAD_COMPLETE_IN_PROGRESS",
                                            value = FileUploadOpenApiExamples.UPLOAD_COMPLETE_IN_PROGRESS)
                            })),
            @ApiResponse(
                    responseCode = "500",
                    description = FileUploadConstants.OpenApi.RESPONSE_500_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.INTERNAL_SERVER_ERROR))),
            @ApiResponse(
                    responseCode = "503",
                    description = FileUploadConstants.OpenApi.RESPONSE_503_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.DATABASE_TRANSIENT_ERROR)))
    })
    @PostMapping(value = "/{upload_id}/complete", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FileUploadCompleteResponse> completeUpload(
            @Parameter(
                    description = "UUID returned from POST /api/uploads/initiate",
                    example = FileUploadOpenApiExamples.EXAMPLE_UPLOAD_ID,
                    required = true)
            @PathVariable("upload_id")
            String uploadId,
            HttpServletRequest httpRequest) {

        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_COMPLETE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_COMPLETE,
                FileUploadConstants.STEP_REQUEST_RECEIVED,
                null,
                JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse(null));

        FileUploadCompleteResponse body = fileUploadCompleteService.completeUpload(uploadId, httpRequest);
        return ResponseEntity.ok(body);
    }

    /**
     * Returns current upload status for polling.
     * <p>
     * 1. Validates {@code upload_id} and Bearer token.
     * 2. Loads the upload row and maps DB status to the API response shape.
     * 3. For chunked uploads in progress, includes chunk counts and which chunk files exist on disk.
     */
    @Operation(
            summary = FileUploadConstants.OpenApi.STATUS_SUMMARY,
            description = FileUploadConstants.OpenApi.STATUS_DESCRIPTION)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Current upload status",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = FileUploadStatusResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "receiving",
                                            value = FileUploadOpenApiExamples.STATUS_200),
                                    @ExampleObject(
                                            name = "received",
                                            value = FileUploadOpenApiExamples.STATUS_200_RECEIVED),
                                    @ExampleObject(
                                            name = "failed",
                                            value = FileUploadOpenApiExamples.STATUS_200_FAILED)
                            })),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid upload_id (INVALID_UPLOAD_ID)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = StructuredAuthErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.VALIDATION_ERROR))),
            @ApiResponse(
                    responseCode = "401",
                    description = FileUploadConstants.OpenApi.RESPONSE_401_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = JwtUnauthorizedErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.JWT_UNAUTHORIZED))),
            @ApiResponse(
                    responseCode = "404",
                    description = FileUploadConstants.OpenApi.RESPONSE_404_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = StructuredAuthErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.UPLOAD_NOT_FOUND))),
            @ApiResponse(
                    responseCode = "500",
                    description = FileUploadConstants.OpenApi.RESPONSE_500_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.INTERNAL_SERVER_ERROR))),
            @ApiResponse(
                    responseCode = "503",
                    description = FileUploadConstants.OpenApi.RESPONSE_503_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = FileUploadOpenApiExamples.DATABASE_TRANSIENT_ERROR)))
    })
    @GetMapping(value = "/{upload_id}/status", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FileUploadStatusResponse> getUploadStatus(
            @Parameter(
                    description = "UUID returned from POST /api/uploads/initiate",
                    example = FileUploadOpenApiExamples.EXAMPLE_UPLOAD_ID,
                    required = true)
            @PathVariable("upload_id")
            String uploadId,
            HttpServletRequest httpRequest) {

        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_UPLOAD_STATUS,
                uploadId,
                FileUploadConstants.PHASE_STATUS,
                FileUploadConstants.STEP_REQUEST_RECEIVED,
                null,
                JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse(null));

        FileUploadStatusResponse body = fileUploadStatusQueryService.getStatus(uploadId, httpRequest);
        return ResponseEntity.ok(body);
    }
}
