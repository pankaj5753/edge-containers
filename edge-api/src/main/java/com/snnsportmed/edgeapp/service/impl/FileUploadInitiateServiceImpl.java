package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.request.FileUploadInitiateRequest;
import com.snnsportmed.edgeapp.dto.response.FileUploadInitiateResponse;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.upload.FileUploadTargetPathService;
import com.snnsportmed.edgeapp.upload.UploadDestinationClassification;
import com.snnsportmed.edgeapp.exception.InvalidMetadataException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.security.JwtUsernameExtractor;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.DiskSpaceService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.service.FileUploadInitiateService;
import com.snnsportmed.edgeapp.validation.FileMetadataValidator;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Starts uploads: validates input, checks disk space, persists {@link FileUpload}, writes audit.
 */
@Service
@RequiredArgsConstructor
public class FileUploadInitiateServiceImpl implements FileUploadInitiateService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadInitiateServiceImpl.class);

    private final EdgeProperties edgeProperties;
    private final DiskSpaceService diskSpaceService;
    private final FileUploadRepository fileUploadRepository;
    private final AuditLogService auditLogService;
    private final EventTypeIdResolver eventTypeIdResolver;
    private final FileMetadataValidator fileMetadataValidator;
    private final FileUploadTargetPathService fileUploadTargetPathService;

    /**
     * Runs the full initiate flow for one upload request.
     * <p>
     * 1. Normalizes and logs incoming metadata.
     * 2. Validates business rules (Bearer, file type/name, content hash, device-specific {@code target_file_path}
     *    prefix rules — shared procedure/log bases; CCU DICOM under {@code /procedures/{uploadid}/dicom/}).
     * 3. Picks single vs chunked strategy and computes {@code total_chunks} when chunked.
     * 4. Checks disk space, generates {@code upload_id}, resolves local path and destination.
     * 5. Saves the {@code file_uploads} row and writes upload-initiated audit in the same transaction.
     * 6. Returns {@code upload_id}, strategy, chunk size, and total chunks to the client.
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FileUploadInitiateResponse initiateUpload(FileUploadInitiateRequest request, HttpServletRequest httpRequest) {

        //perform normalization of request parameters
        String trimmedFiletype = trim(request.getFiletype());
        String trimmedFilename = trim(request.getFilename());
        String trimmedInitiatedBy = trim(request.getInitiatedby());
        String trimmedTargetFilePath = trim(request.getTargetfilepath());
        String trimmedContentHash = trim(request.getContenthash());

        Optional<String> jwtUsername = JwtUsernameExtractor.resolveUsernameFromSecurityContext();
        String uploadedBy = jwtUsername.orElse(null);
        String jwtUsernameLog = FileUploadConstants.jwtUsernameForLog(uploadedBy);

        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_INITIATE_UPLOAD,
                null,
                FileUploadConstants.PHASE_INITIATE,
                FileUploadConstants.STEP_REQUEST_VALIDATING,
                "procedure_id="
                        + request.getProcedureid()
                        + " file_type="
                        + trimmedFiletype
                        + " file_name="
                        + trimmedFilename
                        + " file_size_bytes="
                        + request.getFilesizebytes()
                        + " initiated_by="
                        + trimmedInitiatedBy
                        + " target_file_path="
                        + trimmedTargetFilePath
                        + " content_hash_len="
                        + trimmedContentHash.length(),
                jwtUsernameLog);

        validateBusinessRules(
                httpRequest,
                trimmedInitiatedBy,
                trimmedFiletype,
                trimmedFilename,
                trimmedTargetFilePath,
                trimmedContentHash);

        String normalizedFileType = normalizeLower(trimmedFiletype);
        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_INITIATE_UPLOAD,
                null,
                FileUploadConstants.PHASE_INITIATE,
                FileUploadConstants.STEP_VALIDATION_PASSED,
                "procedure_id="
                        + request.getProcedureid()
                        + " file_type="
                        + normalizedFileType
                        + " file_name="
                        + trimmedFilename
                        + " target_file_path="
                        + trimmedTargetFilePath,
                jwtUsernameLog);

        String uploadId = UUID.randomUUID().toString();
        long totalStartNanos = FileUploadTimingSupport.startNanos();

        EdgeProperties.FileUploadProperties fileuploadproperties = edgeProperties.getFileUploadProperties();
        long fileSizeBytes = request.getFilesizebytes();

        FileUploadStrategy strategy = determineFileUploadStrategy(fileSizeBytes, fileuploadproperties);
        long chunkSizeBytes = fileuploadproperties.getDefaultChunkSizeBytes();
        Integer totalChunks =
                (strategy == FileUploadStrategy.CHUNKED)
                        ? calculateTotalChunks(fileSizeBytes, chunkSizeBytes)
                        : null;

        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_INITIATE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_INITIATE,
                FileUploadConstants.STEP_STRATEGY_SELECTED,
                "file_size_bytes="
                        + fileSizeBytes
                        + " strategy="
                        + strategy
                        + " chunk_size_bytes="
                        + chunkSizeBytes
                        + " total_chunks="
                        + totalChunks,
                jwtUsernameLog);

        diskSpaceService.validateRequiredDiskSpace(fileSizeBytes, uploadId);
        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_INITIATE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_INITIATE,
                FileUploadConstants.STEP_DISK_SPACE_OK,
                "file_size_bytes=" + fileSizeBytes,
                jwtUsernameLog);

        String resolvedLocalPath =
                fileUploadTargetPathService.resolve(uploadId, request.getProcedureid(), trimmedTargetFilePath);
        UploadDestinationClassification destination =
                fileUploadTargetPathService.classify(
                        uploadId, trimmedInitiatedBy, normalizedFileType, trimmedTargetFilePath);

        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_INITIATE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_INITIATE,
                FileUploadConstants.STEP_PATH_RESOLVED,
                "local_path="
                        + resolvedLocalPath
                        + " external_upload_required="
                        + destination.externalUploadRequired()
                        + " s3_bucket_present="
                        + StringUtils.hasText(destination.s3Bucket())
                        + " strategy="
                        + strategy,
                jwtUsernameLog);

        FileUpload fileUpload =
                buildFileUploadEntity(
                        request,
                        uploadId,
                        fileSizeBytes,
                        strategy,
                        totalChunks,
                        destination,
                        resolvedLocalPath,
                        normalizedFileType,
                        trimmedFilename,
                        trimmedContentHash,
                        trimmedInitiatedBy,
                        uploadedBy);

        long uploadProgressStartNanos = FileUploadTimingSupport.startNanos();
        fileUploadRepository.save(fileUpload);
        long uploadProgressMs = FileUploadTimingSupport.elapsedMs(uploadProgressStartNanos);

        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_INITIATE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_INITIATE,
                FileUploadConstants.STEP_DATABASE_ROW_SAVED,
                "entity_id="
                        + fileUpload.getId()
                        + " external_upload_required="
                        + fileUpload.getExternaluploadrequired()
                        + " upload_strategy="
                        + fileUpload.getUploadstrategy()
                        + " status="
                        + fileUpload.getStatus(),
                jwtUsernameLog);

        long auditStartNanos = FileUploadTimingSupport.startNanos();
        logUploadInitiatedAudit(
                httpRequest,
                eventTypeIdResolver,
                trimmedFilename,
                uploadedBy,
                fileSizeBytes,
                uploadId,
                jwtUsernameLog);
        long auditMs = FileUploadTimingSupport.elapsedMs(auditStartNanos);
        long totalMs = FileUploadTimingSupport.elapsedMs(totalStartNanos);

        FileUploadLifecycleTiming timing =
                new FileUploadLifecycleTiming().uploadProgressMs(uploadProgressMs).auditMs(auditMs).totalMs(totalMs);

        String initiatedStatus = FileUploadStatus.INITIATED.asDb();
        if (strategy == FileUploadStrategy.CHUNKED) {
            FileUploadLogSupport.infoWithTiming(
                    log,
                    FileUploadConstants.LOG_INITIATE_UPLOAD,
                    uploadId,
                    FileUploadConstants.PHASE_INITIATE,
                    FileUploadConstants.STEP_INITIATE_FINISHED,
                    "response_strategy="
                            + strategy.name().toLowerCase(Locale.ROOT)
                            + " chunk_size_bytes="
                            + chunkSizeBytes
                            + " total_chunks="
                            + totalChunks,
                    timing,
                    jwtUsernameLog);
            return FileUploadInitiateResponse.builder()
                    .uploadid(uploadId)
                    .status(initiatedStatus)
                    .strategy(strategy.name().toLowerCase(Locale.ROOT))
                    .chunkSizeBytes(chunkSizeBytes)
                    .totalChunks(totalChunks)
                    .build();
        }
        FileUploadLogSupport.infoWithTiming(
                log,
                FileUploadConstants.LOG_INITIATE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_INITIATE,
                FileUploadConstants.STEP_INITIATE_FINISHED,
                "response_strategy=" + strategy.name().toLowerCase(Locale.ROOT),
                timing,
                jwtUsernameLog);
        return FileUploadInitiateResponse.builder()
                .uploadid(uploadId)
                .status(initiatedStatus)
                .strategy(strategy.name().toLowerCase(Locale.ROOT))
                .build();
    }

    /** Picks single when file size is at or below {@code singleThresholdBytes}, otherwise chunked. */
    private static FileUploadStrategy determineFileUploadStrategy(
            long fileSizeBytes, EdgeProperties.FileUploadProperties fileuploadproperties) {
        return fileSizeBytes <= fileuploadproperties.getSingleThresholdBytes()
                ? FileUploadStrategy.SINGLE
                : FileUploadStrategy.CHUNKED;
    }

    /**
     * Builds a new {@link FileUpload} entity from the request (not saved here).
     * <p>
     * 1. Copies identifiers, file metadata, and content hash (64-hex SHA-256 only).
     * 2. Sets strategy, chunk counts, resolved local path, and S3/destination flags.
     * 3. Initializes status to {@code initiated} with retry count zero.
     */
    private FileUpload buildFileUploadEntity(
            FileUploadInitiateRequest request,
            String uploadId,
            long fileSizeBytes,
            FileUploadStrategy strategy,
            Integer totalChunks,
            UploadDestinationClassification destination,
            String resolvedLocalPath,
            String normalizedFileType,
            String trimmedFilename,
            String trimmedContentHashWire,
            String trimmedInitiatedBy,
            String uploadedBy) {
        FileUpload fileUpload = new FileUpload();
        fileUpload.setUploadid(uploadId);
        fileUpload.setProcedureid(stringValue(request.getProcedureid()));
        fileUpload.setFiletype(normalizedFileType);
        fileUpload.setFilename(trimmedFilename);
        fileUpload.setFilesizebytes(fileSizeBytes);
        fileUpload.setContentHash(extractSha256Hex(trimmedContentHashWire));
        fileUpload.setUploadstrategy(strategy.name().toLowerCase(Locale.ROOT));
        fileUpload.setTotalchunks(totalChunks);
        fileUpload.setReceivedchunks(strategy == FileUploadStrategy.CHUNKED ? 0 : null);
        fileUpload.setLocalpath(resolvedLocalPath);
        fileUpload.setS3bucket(destination.s3Bucket());
        fileUpload.setS3key(null);
        fileUpload.setExternaluploadrequired(destination.externalUploadRequired());
        fileUpload.setStatus(FileUploadStatus.INITIATED.asDb());
        fileUpload.setRetrycount(0);
        fileUpload.setUploadedby(uploadedBy);
        fileUpload.setUploadedbydevice(trimmedInitiatedBy);
        return fileUpload;
    }

    private static int requireFileUploadInitiatedAuditEventType(EventTypeIdResolver resolver) {
        try {
            return resolver.requireId(AuditEventTypeCode.FILE_UPLOAD_INITIATED);
        } catch (IllegalArgumentException ex) {
            throw new BaseException(
                    "Audit event type not configured in event_type: "
                            + AuditEventTypeCode.FILE_UPLOAD_INITIATED.code(),
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "AUDIT_EVENT_TYPE_NOT_CONFIGURED",
                    ex);
        }
    }

    /**
     * Renders {@code local_audit_log.message} from {@code event_type.message_template} for upload initiated.
     */
    private static String getRenderedAuditMessage(
            EventTypeIdResolver eventTypeIdResolver,
            String trimmedFilename,
            long fileSizeBytes,
            String uploadId) {
        return eventTypeIdResolver.renderAuditMessage(
                AuditEventTypeCode.FILE_UPLOAD_INITIATED,
                Map.of(
                        "filename",
                        trimmedFilename == null ? "" : trimmedFilename,
                        "filesize",
                        String.valueOf(fileSizeBytes),
                        "uploadid",
                        uploadId == null ? "" : uploadId));
    }

    /**
     * Persists the file-upload-initiated audit row via {@link AuditLogService}.
     * <p>
     * 1. Resolves the {@code FILE_UPLOAD_INITIATED} event type and renders the message template.
     * 2. Sets actor from JWT and client IP from the request.
     * 3. Writes the audit row; failures propagate so the initiate transaction rolls back.
     */
    private void logUploadInitiatedAudit(
            HttpServletRequest httpRequest,
            EventTypeIdResolver eventTypeIdResolver,
            String trimmedFilename,
            String uploadedByFromJwt,
            long fileSizeBytes,
            String uploadId,
            String jwtUsernameLog) {
        int eventTypeId = requireFileUploadInitiatedAuditEventType(eventTypeIdResolver);
        String clientIp = ClientIpResolver.resolve(httpRequest);
        AuditLog auditLog = new AuditLog();
        auditLog.setEventtype(eventTypeId);
        auditLog.setActor(
                StringUtils.hasText(uploadedByFromJwt) ? uploadedByFromJwt : null);
        auditLog.setSourceip(StringUtils.hasText(clientIp) ? clientIp : null);
        auditLog.setMessage(getRenderedAuditMessage(eventTypeIdResolver, trimmedFilename, fileSizeBytes, uploadId));
        auditLogService.logAuditEvent(auditLog);
        FileUploadLogSupport.info(
                log,
                FileUploadConstants.LOG_INITIATE_UPLOAD,
                uploadId,
                FileUploadConstants.PHASE_INITIATE,
                FileUploadConstants.STEP_AUDIT_LOG_WRITTEN,
                "event_type=" + eventTypeId,
                jwtUsernameLog);
    }

    /**
     * Validates initiate payload before any DB or disk work.
     * <p>
     * 1. Requires a Bearer token header (presence only; JWT validation is Spring Security).
     * 2. Checks {@code initiated_by} is tablet or CCU.
     * 3. Validates file type, name, and extension against configured allowlists.
     * 4. Requires a well-formed {@code sha256:<64 hex>} content hash.
     * 5. Validates {@code target_file_path}: prefix gates for procedure and log bases; CCU DICOM under
     *    {@code /procedures/{uploadid}/dicom/}; tablet rejects DICOM metadata only.
     */
    private void validateBusinessRules(
            HttpServletRequest httpRequest,
            String trimmedInitiatedBy,
            String trimmedFiletype,
            String trimmedFilename,
            String trimmedTargetFilePath,
            String trimmedContentHash) {
        FileUploadValidationSupport.validateBearerPresent(httpRequest);

        fileMetadataValidator.validateInitiatedBy(trimmedInitiatedBy);

        String fileType = normalizeLower(trimmedFiletype);
        fileMetadataValidator.validate(fileType, trimmedFilename);

        if (!StringUtils.hasText(trimmedContentHash)) {
            throw new InvalidMetadataException(FileUploadConstants.messageContentHashRequired());
        }

        if (!isValidSha256ContentHash(trimmedContentHash)) {
            throw new BaseException(
                    FileUploadConstants.MSG_INVALID_CONTENT_HASH,
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CONTENT_HASH");
        }

        if (!StringUtils.hasText(trimmedTargetFilePath)) {
            throw new InvalidMetadataException("target_file_path is required");
        }

        fileUploadTargetPathService.validateForInitiate(
                trimmedInitiatedBy, fileType, trimmedFilename, trimmedTargetFilePath);
    }

    /**
     * Computes how many chunks the client must send.
     * <p>
     * 1. Divides file size by configured chunk size (ceiling, no floating point).
     * 2. Rejects non-positive chunk size as server misconfiguration.
     * 3. Rejects file sizes that would exceed {@code Integer.MAX_VALUE} chunks.
     */
    private static int calculateTotalChunks(long fileSizeBytes, long chunkSizeBytes) {
        if (chunkSizeBytes <= 0) {
            throw new BaseException(
                    FileUploadConstants.MSG_UPLOAD_CHUNK_CONFIG_INVALID,
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "UPLOAD_CHUNK_CONFIG_INVALID");
        }
        long total = (fileSizeBytes + chunkSizeBytes - 1L) / chunkSizeBytes;
        if (total > Integer.MAX_VALUE) {
            throw new BaseException(
                    FileUploadConstants.MSG_FILE_SIZE_EXCEEDS_CHUNKED_LIMIT,
                    HttpStatus.BAD_REQUEST,
                    "FILE_SIZE_EXCEEDS_CHUNKED_LIMIT");
        }
        return (int) total;
    }

    private String normalizeLower(String value) {
        return trim(value).toLowerCase(Locale.ROOT);
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private String extractSha256Hex(String contentHash) {
        if (contentHash == null) {
            return null;
        }
        String normalized = contentHash.trim();
        String prefix = FileUploadConstants.CONTENT_HASH_SHA256_PREFIX;
        return normalized.toLowerCase(Locale.ROOT).startsWith(prefix)
                ? normalized.substring(prefix.length())
                : normalized;
    }

    /**
     * Uses {@link FileUploadConstants#FULL_CONTENT_HASH_PATTERN} plus rejection of whitespace and hyphens in the
     * digest.
     */
    private boolean isValidSha256ContentHash(String trimmed) {
        if (trimmed == null || trimmed.isEmpty()) {
            return false;
        }
        if (containsSuspiciousContentHashCharacters(trimmed)) {
            return false;
        }
        return FileUploadConstants.FULL_CONTENT_HASH_PATTERN.matcher(trimmed).matches();
    }

    private boolean containsSuspiciousContentHashCharacters(String value) {
        if (value.indexOf(' ') >= 0
                || value.indexOf('\t') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0) {
            return true;
        }
        int prefixLen = FileUploadConstants.CONTENT_HASH_SHA256_PREFIX.length();
        if (value.length() <= prefixLen) {
            return false;
        }
        String digest = value.substring(prefixLen);
        return digest.indexOf('-') >= 0;
    }
}
