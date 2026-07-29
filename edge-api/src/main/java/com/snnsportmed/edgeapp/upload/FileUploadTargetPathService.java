package com.snnsportmed.edgeapp.upload;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.exception.BaseException;
import jakarta.annotation.PostConstruct;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Validates {@code target_file_path}, resolves placeholders into {@code local_path}, and classifies upload
 * destination (cloud/local/PACS) from env-configured prefix bases and templates.
 * <p>
 * At initiate, {@link #validateForInitiate} applies device-specific prefix rules (not a strict env template match
 * for every device). {@link #validate(String, String, String)} is the strict template matcher used elsewhere.
 */
@Service
public class FileUploadTargetPathService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadTargetPathService.class);
    private static final Pattern UNRESOLVED_PLACEHOLDER = Pattern.compile("\\{[^}]+}", Pattern.CASE_INSENSITIVE);
    private static final Pattern WINDOWS_DRIVE = Pattern.compile("^[a-zA-Z]:[/\\\\].*");

    private static final int EXTERNAL_LOCAL = 0;
    private static final int EXTERNAL_CLOUD = 1;
    private static final int EXTERNAL_PACS = 2;

    private final EdgeProperties edgeProperties;
    private final FileUploadFileTypeRegistry fileTypeRegistry;

    public FileUploadTargetPathService(
            EdgeProperties edgeProperties, FileUploadFileTypeRegistry fileTypeRegistry) {
        this.edgeProperties = edgeProperties;
        this.fileTypeRegistry = fileTypeRegistry;
    }

    @PostConstruct
    void normalizeConfiguredTemplates() {
        EdgeProperties.FileUploadProperties fp = edgeProperties.getFileUploadProperties();
        fp.setPathImages(normalizeTemplate(fp.getPathImages()));
        fp.setPathVideos(normalizeTemplate(fp.getPathVideos()));
        fp.setPathAudio(normalizeTemplate(fp.getPathAudio()));
        fp.setPathPdfs(normalizeTemplate(fp.getPathPdfs()));
        fp.setPathTextAnnotations(normalizeTemplate(fp.getPathTextAnnotations()));
        fp.setPathDocuments(normalizeTemplate(fp.getPathDocuments()));
        fp.setPathDicom(normalizeTemplate(fp.getPathDicom()));
        fp.setPathServiceLog(normalizeTemplate(fp.getPathServiceLog()));
        fp.setPathAuditLog(normalizeTemplate(fp.getPathAuditLog()));
        fp.setBasePathProcedures(normalizeTemplate(fp.getBasePathProcedures()));
        fp.setBasePathLogsService(normalizeTemplate(fp.getBasePathLogsService()));
        fp.setBasePathLogsAudit(normalizeTemplate(fp.getBasePathLogsAudit()));
        if (fp.getAllPaths() != null) {
            fp.setAllPaths(fp.getAllPaths().stream().map(this::normalizeTemplate).toList());
        }
        validateStartupConfiguration(fp);
    }

    /**
     * Strict template match for {@code file_type} and filename extension.
     * <p>
     * Not used at upload initiate; see {@link #validateForInitiate(String, String, String, String)} for
     * device-specific prefix validation.
     */
    public void validate(String fileType, String fileName, String targetFilePath) {
        String ext = FileUploadExtensionSupport.extractExtension(fileName);
        String normalizedType = fileType == null ? "" : fileType.trim().toLowerCase(Locale.ROOT);
        List<String> allowedTemplates = templatesFor(normalizedType, ext);
        if (allowedTemplates.isEmpty()) {
            throw new BaseException(
                    FileUploadConstants.messageInvalidTargetFilePathForType(normalizedType, ext),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_INVALID_TARGET_FILE_PATH,
                    true,
                    false);
        }
        String normalizedPath = normalizeClientPath(targetFilePath);
        boolean matched =
                allowedTemplates.stream().anyMatch(t -> PathTemplateMatcher.matches(normalizedPath, t));
        if (!matched) {
            log.warn(
                    "{} validation_failed reason=path_template_mismatch file_type={} extension={} target_file_path={}",
                    FileUploadConstants.LOG_RESOLVE_TARGET_PATH,
                    normalizedType,
                    ext,
                    normalizedPath);
            throw new BaseException(
                    FileUploadConstants.messageTargetFilePathFileTypeMismatch(),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH,
                    true,
                    false);
        }
    }

    /**
     * Initiate-time path validation for tablet and CCU uploads.
     * <p>
     * 1. Binds {@code file_type} log to log prefixes (both directions).
     * 2. Rejects legacy {@code /procedures/dicom/{uploadid}/} paths.
     * 3. Tablet: rejects DICOM metadata only; requires procedure or log prefix.
     * 4. CCU: {@code file_type} dicom may use any procedure subpath; non-dicom {@code file_type} with a {@code .dcm}
     *    filename requires {@code /procedures/{uploadid}/dicom/}; same mandatory base-path gates as tablet.
     */
    public void validateForInitiate(
            String initiatedBy, String fileType, String fileName, String targetFilePath) {
        EdgeProperties.FileUploadProperties fp = edgeProperties.getFileUploadProperties();
        rejectLogFileTypeOutsideLogPrefixes(fileType, targetFilePath, fp);
        rejectLegacyDicomRootPath(targetFilePath);
        String device = FileUploadPathPrefixSupport.normalizeDevice(initiatedBy);
        if (fp.getInitiatedByTablet().equalsIgnoreCase(device)) {
            rejectTabletDicomMetadata(fileType, fileName);
            validateProcedureOrLogPathPrefix(targetFilePath, fileType, fp);
            return;
        }
        if (fp.getInitiatedByCcu().equalsIgnoreCase(device)) {
            requireCcuDicomMetadataUnderDicomSegment(fileType, fileName, targetFilePath, fp);
            validateProcedureOrLogPathPrefix(targetFilePath, fileType, fp);
        }
    }

    private void rejectLegacyDicomRootPath(String targetFilePath) {
        String normalizedPath = normalizeClientPath(targetFilePath);
        if (FileUploadPathPrefixSupport.isLegacyDicomRootPath(normalizedPath)) {
            throw new BaseException(
                    FileUploadConstants.messageLegacyDicomRootPathNotSupported(),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_INVALID_TARGET_FILE_PATH,
                    true,
                    false);
        }
    }

    /**
     * CCU: {@code file_type} dicom (any extension) may sit on any procedure subpath — destination is set by
     * {@link #classifyCcu}. A non-dicom {@code file_type} with a {@code .dcm} filename still requires the
     * {@code /procedures/{uploadid}/dicom/} segment.
     */
    private void requireCcuDicomMetadataUnderDicomSegment(
            String fileType,
            String fileName,
            String targetFilePath,
            EdgeProperties.FileUploadProperties fp) {
        String normalizedType = fileType == null ? "" : fileType.trim().toLowerCase(Locale.ROOT);
        String dicomType = fileTypeRegistry.dicom();
        if (dicomType.equals(normalizedType)) {
            return;
        }
        String ext = FileUploadExtensionSupport.extractExtension(fileName);
        boolean dcmExtension =
                fileTypeRegistry.extensionsFor(dicomType).contains(ext)
                        && !FileUploadExtensionSupport.isZip(ext);
        if (!dcmExtension) {
            return;
        }
        String normalizedPath = normalizeClientPath(targetFilePath);
        String dicomSegment = FileUploadPathPrefixSupport.dicomSegmentPrefix(fp.getBasePathProcedures());
        if (!FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, dicomSegment)) {
            throw new BaseException(
                    FileUploadConstants.messageDicomPathRequiresDicomSegment(),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH,
                    true,
                    false);
        }
    }

    private void requireLogFileTypeOnLogPaths(String fileType) {
        String normalized = fileType == null ? "" : fileType.trim().toLowerCase(Locale.ROOT);
        String logType = fileTypeRegistry.log();
        if (!logType.equals(normalized)) {
            throw new BaseException(
                    FileUploadConstants.messageLogFileTypeRequiredForLogBasePath(logType),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH,
                    true,
                    false);
        }
    }

    private void rejectLogFileTypeOutsideLogPrefixes(
            String fileType, String targetFilePath, EdgeProperties.FileUploadProperties fp) {
        String normalizedType = fileType == null ? "" : fileType.trim().toLowerCase(Locale.ROOT);
        String logType = fileTypeRegistry.log();
        if (!logType.equals(normalizedType)) {
            return;
        }
        String normalizedPath = normalizeClientPath(targetFilePath);
        boolean onLogPath =
                FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, fp.getBasePathLogsService())
                        || FileUploadPathPrefixSupport.startsWithPrefix(
                                normalizedPath, fp.getBasePathLogsAudit());
        if (!onLogPath) {
            throw new BaseException(
                    FileUploadConstants.messageLogFileTypeRequiresLogPath(logType),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH,
                    true,
                    false);
        }
    }

    private void rejectTabletDicomMetadata(String fileType, String fileName) {
        String normalizedType = fileType == null ? "" : fileType.trim().toLowerCase(Locale.ROOT);
        String dicomType = fileTypeRegistry.dicom();
        String ext = FileUploadExtensionSupport.extractExtension(fileName);
        boolean dicomExtensionOnFile =
                fileTypeRegistry.extensionsFor(dicomType).contains(ext)
                        && !FileUploadExtensionSupport.isZip(ext);
        if (dicomType.equals(normalizedType) || dicomExtensionOnFile) {
            throw tabletDicomNotAllowedException();
        }
    }

    private void validateProcedureOrLogPathPrefix(
            String targetFilePath, String fileType, EdgeProperties.FileUploadProperties fp) {
        String normalizedPath = normalizeClientPath(targetFilePath);
        boolean logsServicePrefix =
                FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, fp.getBasePathLogsService());
        boolean logsAuditPrefix =
                FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, fp.getBasePathLogsAudit());
        boolean prefixOk =
                FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, fp.getBasePathProcedures())
                        || logsServicePrefix
                        || logsAuditPrefix;
        if (!prefixOk) {
            log.warn(
                    "{} validation_failed reason=path_prefix_mismatch target_file_path={}",
                    FileUploadConstants.LOG_RESOLVE_TARGET_PATH,
                    truncateForLog(normalizedPath));
            throw new BaseException(
                    FileUploadConstants.messageTargetFilePathFileTypeMismatch(),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH,
                    true,
                    false);
        }
        if (logsServicePrefix || logsAuditPrefix) {
            requireLogFileTypeOnLogPaths(fileType);
        }
    }

    private BaseException tabletDicomNotAllowedException() {
        return new BaseException(
                FileUploadConstants.messageDicomUploadNotAllowedForTablet(fileTypeRegistry.dicom()),
                HttpStatus.BAD_REQUEST,
                FileUploadConstants.ERROR_CODE_DICOM_UPLOAD_NOT_ALLOWED_FOR_TABLET,
                true,
                false);
    }

    public String resolve(String uploadId, Long procedureId, String targetFilePath) {
        String normalized = normalizeClientPath(targetFilePath);

        if (normalized.toLowerCase(Locale.ROOT).contains(FileUploadConstants.PATH_PLACEHOLDER_PROCEDURE_ID)
                && procedureId == null) {
            log.warn(
                    "{} upload_id={} phase={} step=path_validation_failed reason=procedure_id_required"
                            + " target_file_path={}",
                    FileUploadConstants.LOG_RESOLVE_TARGET_PATH,
                    uploadId,
                    FileUploadConstants.PHASE_INITIATE,
                    truncateForLog(normalized));
            throw new BaseException(
                    FileUploadConstants.messageProcedureIdRequired(),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_PROCEDURE_ID_REQUIRED,
                    true,
                    false);
        }

        if (PathTemplateMatcher.splitPath(normalized).stream()
                .anyMatch(FileUploadConstants.PATH_PLACEHOLDER_KEY::equalsIgnoreCase)) {
            log.warn(
                    "{} upload_id={} phase={} step=path_validation_failed reason=key_required target_file_path={}",
                    FileUploadConstants.LOG_RESOLVE_TARGET_PATH,
                    uploadId,
                    FileUploadConstants.PHASE_INITIATE,
                    truncateForLog(normalized));
            throw new BaseException(
                    FileUploadConstants.messageKeyRequired(),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_KEY_REQUIRED,
                    true,
                    false);
        }

        String resolved = normalized;
        resolved = replacePlaceholder(resolved, FileUploadConstants.PATH_PLACEHOLDER_TOKEN_UPLOAD_ID, uploadId);
        if (procedureId != null) {
            resolved =
                    replacePlaceholder(
                            resolved,
                            FileUploadConstants.PATH_PLACEHOLDER_TOKEN_PROCEDURE_ID,
                            String.valueOf(procedureId));
        }

        Matcher unresolved = UNRESOLVED_PLACEHOLDER.matcher(resolved);
        if (unresolved.find()) {
            String placeholder = unresolved.group();
            log.warn(
                    "{} upload_id={} phase={} step=path_validation_failed reason=placeholder_unresolved"
                            + " placeholder={} target_file_path={}",
                    FileUploadConstants.LOG_RESOLVE_TARGET_PATH,
                    uploadId,
                    FileUploadConstants.PHASE_INITIATE,
                    placeholder,
                    truncateForLog(normalized));
            throw new BaseException(
                    FileUploadConstants.messagePathPlaceholderUnresolved(placeholder),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_PATH_PLACEHOLDER_UNRESOLVED,
                    true,
                    false);
        }

        return PathTemplateMatcher.normalizeRelativePath(resolved);
    }

    public UploadDestinationClassification classify(
            String initiatedBy, String fileType, String targetFilePath) {
        return classify(null, initiatedBy, fileType, targetFilePath);
    }

    /**
     * Classifies external transfer destination from {@code initiated_by}, {@code file_type}, and wire path.
     * <p>
     * Tablet: log prefix → cloud logs; procedure prefix → cloud media.
     * CCU: log prefix with {@code log} → cloud logs; procedure prefix with {@code dicom/} segment → PACS;
     * other procedure paths → local only.
     */
    public UploadDestinationClassification classify(
            String uploadId, String initiatedBy, String fileType, String targetFilePath) {
        String normalizedPath = normalizeClientPath(targetFilePath);
        EdgeProperties.FileUploadProperties fp = edgeProperties.getFileUploadProperties();
        String device = FileUploadPathPrefixSupport.normalizeDevice(initiatedBy);
        String normalizedType = fileType == null ? "" : fileType.trim().toLowerCase(Locale.ROOT);

        UploadDestinationClassification result;
        if (fp.getInitiatedByTablet().equalsIgnoreCase(device)) {
            result = classifyTablet(normalizedPath, fp);
        } else if (fp.getInitiatedByCcu().equalsIgnoreCase(device)) {
            result = classifyCcu(normalizedPath, normalizedType, fp);
        } else {
            result = new UploadDestinationClassification(EXTERNAL_LOCAL, null);
        }

        log.info(
                "{} upload_id={} phase={} step={} initiated_by={} file_type={} external_upload_required={}"
                        + " s3_bucket_present={}",
                FileUploadConstants.LOG_CLASSIFY_UPLOAD_DESTINATION,
                uploadId == null ? "-" : uploadId,
                FileUploadConstants.PHASE_INITIATE,
                FileUploadConstants.STEP_DESTINATION_CLASSIFIED,
                device,
                normalizedType,
                result.externalUploadRequired(),
                StringUtils.hasText(result.s3Bucket()));
        return result;
    }

    private static UploadDestinationClassification classifyTablet(
            String normalizedPath, EdgeProperties.FileUploadProperties fp) {
        if (FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, fp.getBasePathLogsService())
                || FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, fp.getBasePathLogsAudit())) {
            return new UploadDestinationClassification(EXTERNAL_CLOUD, fp.getS3BucketCloudLogs());
        }
        if (FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, fp.getBasePathProcedures())) {
            return new UploadDestinationClassification(EXTERNAL_CLOUD, fp.getS3BucketCloudMedia());
        }
        return new UploadDestinationClassification(EXTERNAL_LOCAL, null);
    }

    private UploadDestinationClassification classifyCcu(
            String normalizedPath, String fileType, EdgeProperties.FileUploadProperties fp) {
        String logType = fileTypeRegistry.log();
        boolean onLogPath =
                FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, fp.getBasePathLogsService())
                        || FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, fp.getBasePathLogsAudit());
        if (onLogPath && logType.equals(fileType)) {
            return new UploadDestinationClassification(EXTERNAL_CLOUD, fp.getS3BucketCloudLogs());
        }
        if (FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, fp.getBasePathProcedures())) {
            String dicomSegment = FileUploadPathPrefixSupport.dicomSegmentPrefix(fp.getBasePathProcedures());
            if (FileUploadPathPrefixSupport.startsWithPrefix(normalizedPath, dicomSegment)) {
                return new UploadDestinationClassification(EXTERNAL_PACS, null);
            }
            return new UploadDestinationClassification(EXTERNAL_LOCAL, null);
        }
        return new UploadDestinationClassification(EXTERNAL_LOCAL, null);
    }

    private void validateStartupConfiguration(EdgeProperties.FileUploadProperties fp) {
        if (FileUploadPathPrefixSupport.allowedInitiatedBySet(fp).isEmpty()) {
            throw new IllegalStateException("FILE_UPLOAD_ALLOWED_INITIATED_BY must not be empty");
        }
        if (!FileUploadPathPrefixSupport.allowedInitiatedBySet(fp)
                .contains(fp.getInitiatedByTablet().trim().toLowerCase(Locale.ROOT))) {
            throw new IllegalStateException(
                    "FILE_UPLOAD_INITIATED_BY_TABLET must appear in FILE_UPLOAD_ALLOWED_INITIATED_BY");
        }
        if (!FileUploadPathPrefixSupport.allowedInitiatedBySet(fp)
                .contains(fp.getInitiatedByCcu().trim().toLowerCase(Locale.ROOT))) {
            throw new IllegalStateException(
                    "FILE_UPLOAD_INITIATED_BY_CCU must appear in FILE_UPLOAD_ALLOWED_INITIATED_BY");
        }
        requireBasePath(fp.getBasePathProcedures(), "LOCAL_FILE_UPLOAD_BASE_PATH_PROCEDURES");
        requireBasePath(fp.getBasePathLogsService(), "LOCAL_FILE_UPLOAD_BASE_PATH_LOGS_SERVICE");
        requireBasePath(fp.getBasePathLogsAudit(), "LOCAL_FILE_UPLOAD_BASE_PATH_LOGS_AUDIT");
        assertTemplateUnderBasePath(fp.getPathImages(), fp.getBasePathProcedures(), "LOCAL_FILE_UPLOAD_PATH_IMAGES");
        assertTemplateUnderBasePath(fp.getPathVideos(), fp.getBasePathProcedures(), "LOCAL_FILE_UPLOAD_PATH_VIDEOS");
        assertTemplateUnderBasePath(fp.getPathDicom(), fp.getBasePathProcedures(), "LOCAL_FILE_UPLOAD_PATH_DICOM");
        assertTemplateUnderBasePath(fp.getPathServiceLog(), fp.getBasePathLogsService(), "LOCAL_FILE_UPLOAD_PATH_SERVICE_LOG");
        assertTemplateUnderBasePath(fp.getPathAuditLog(), fp.getBasePathLogsAudit(), "LOCAL_FILE_UPLOAD_PATH_AUDIT_LOG");
        fileTypeRegistry.validateAtStartup(fp);
    }

    private static void requireBasePath(String basePath, String label) {
        if (!StringUtils.hasText(basePath)) {
            throw new IllegalStateException(label + " must be configured");
        }
    }

    private static void assertTemplateUnderBasePath(String template, String basePath, String label) {
        if (!StringUtils.hasText(template) || !StringUtils.hasText(basePath)) {
            return;
        }
        String normTemplate = PathTemplateMatcher.normalizeRelativePath(template).toLowerCase(Locale.ROOT);
        String normBasePath = PathTemplateMatcher.normalizeRelativePath(basePath).toLowerCase(Locale.ROOT);
        if (!normTemplate.startsWith(normBasePath)) {
            throw new IllegalStateException(label + " must start with its configured base path");
        }
    }

    private String normalizeClientPath(String path) {
        String n = PathTemplateMatcher.normalizeSlashes(path);
        if (!StringUtils.hasText(n)) {
            throw new BaseException(
                    "target_file_path is required",
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_INVALID_TARGET_FILE_PATH,
                    true,
                    false);
        }
        validateClientPathStructure(n);
        return PathTemplateMatcher.normalizeRelativePath(n);
    }

    private void validateClientPathStructure(String slashNormalizedPath) {
        if (WINDOWS_DRIVE.matcher(slashNormalizedPath).matches()) {
            throw new BaseException(
                    "target_file_path must be relative",
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_INVALID_TARGET_FILE_PATH,
                    true,
                    false);
        }
        PathTemplateMatcher.PathStructureIssue issue =
                PathTemplateMatcher.validateClientPathStructure(slashNormalizedPath);
        if (issue == null) {
            return;
        }
        String message =
                switch (issue) {
                    case SPECIAL_CHARACTERS ->
                            FileUploadConstants.messageInvalidTargetFilePathSpecialCharacters();
                    case INVALID_PLACEHOLDER ->
                            FileUploadConstants.messageInvalidTargetFilePathPlaceholder();
                    case FORMAT -> FileUploadConstants.messageInvalidTargetFilePathFormat();
                };
        throw new BaseException(
                message,
                HttpStatus.BAD_REQUEST,
                FileUploadConstants.ERROR_CODE_INVALID_TARGET_FILE_PATH,
                true,
                false);
    }

    private String normalizeTemplate(String path) {
        return StringUtils.hasText(path) ? PathTemplateMatcher.normalizeRelativePath(path) : path;
    }

    private List<String> templatesFor(String fileType, String ext) {
        if (fileTypeRegistry.isExtensionDisallowed(fileType, ext)) {
            return List.of();
        }
        EdgeProperties.FileUploadProperties fp = edgeProperties.getFileUploadProperties();
        if (fileType.equals(fileTypeRegistry.document())) {
            if (fileTypeRegistry.documentPdfsRouteExtensions().contains(ext)) {
                return List.of(fp.getPathPdfs());
            }
            if (fileTypeRegistry.documentHtmlRouteExtensions().contains(ext)) {
                return List.of(fp.getPathTextAnnotations());
            }
            if (fileTypeRegistry.documentDocumentsRouteExtensions().contains(ext)) {
                return List.of(fp.getPathDocuments());
            }
            return List.of();
        }
        if (fileType.equals(fileTypeRegistry.dicom())) {
            return List.of(fp.getPathDicom());
        }
        if (fileType.equals(fileTypeRegistry.image())) {
            return FileUploadExtensionSupport.isZip(ext)
                    ? List.of(fp.getPathDocuments())
                    : List.of(fp.getPathImages());
        }
        if (fileType.equals(fileTypeRegistry.video())) {
            return FileUploadExtensionSupport.isZip(ext)
                    ? List.of(fp.getPathDocuments())
                    : List.of(fp.getPathVideos());
        }
        if (fileType.equals(fileTypeRegistry.audio())) {
            return FileUploadExtensionSupport.isZip(ext)
                    ? List.of(fp.getPathDocuments())
                    : List.of(fp.getPathAudio());
        }
        if (fileType.equals(fileTypeRegistry.log())) {
            return List.of(fp.getPathServiceLog(), fp.getPathAuditLog());
        }
        if (fileType.equals(fileTypeRegistry.other())) {
            return List.of(fp.getPathDocuments());
        }
        return List.of();
    }

    private static String replacePlaceholder(String path, String name, String value) {
        return path.replaceAll(
                "(?i)\\{" + Pattern.quote(name) + "}",
                Matcher.quoteReplacement(value));
    }

    private static String truncateForLog(String path) {
        return path.length() <= 200 ? path : path.substring(0, 200) + "...";
    }
}
