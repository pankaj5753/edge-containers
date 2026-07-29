package com.snnsportmed.edgeapp.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.exception.BaseException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class FileUploadTargetPathServiceTest {

    private static final String TABLET = "tablet";
    private static final String CCU = "ccu";

    @Mock
    private EdgeProperties edgeProperties;

    private FileUploadTargetPathService service;

    @BeforeEach
    void setUp() {
        service = buildService(configuredProperties());
    }

    private FileUploadTargetPathService buildService(EdgeProperties.FileUploadProperties fp) {
        when(edgeProperties.getFileUploadProperties()).thenReturn(fp);
        FileUploadFileTypeRegistry registry = new FileUploadFileTypeRegistry(edgeProperties);
        FileUploadTargetPathService targetPathService =
                new FileUploadTargetPathService(edgeProperties, registry);
        ReflectionTestUtils.invokeMethod(targetPathService, "normalizeConfiguredTemplates");
        return targetPathService;
    }

    private static EdgeProperties.FileUploadProperties configuredProperties() {
        return configuredPropertiesWithVideoExtensions("mp4,mov,mpeg,avi,zip");
    }

    private static EdgeProperties.FileUploadProperties configuredPropertiesWithVideoExtensions(
            String videoExtensions) {
        EdgeProperties.FileUploadProperties fp = new EdgeProperties.FileUploadProperties();
        fp.setPathAudio("/procedures/{uploadid}/public/{procedureid}/{key}/audiosAnnotations");
        fp.setPathDocuments("/procedures/{uploadid}/public/{procedureid}/{key}/others/original/");
        fp.setPathImages("/procedures/{uploadid}/public/{procedureid}/{key}/images/original/");
        fp.setPathVideos("/procedures/{uploadid}/public/{procedureid}/{key}/videos/original/");
        fp.setPathPdfs("/procedures/{uploadid}/public/{procedureid}/{key}/pdfs/original/");
        fp.setPathTextAnnotations("/procedures/{uploadid}/public/{procedureid}/{key}/textAnnotations/");
        fp.setPathDicom("/procedures/{uploadid}/dicom/{procedureid}/others/original/");
        fp.setPathServiceLog("/logs/service/{uploadid}/");
        fp.setPathAuditLog("/logs/audit/{uploadid}/");
        fp.setAllowedInitiatedBy(List.of(TABLET, CCU));
        fp.setInitiatedByTablet(TABLET);
        fp.setInitiatedByCcu(CCU);
        fp.setBasePathProcedures("/procedures/{uploadid}/");
        fp.setBasePathLogsService("/logs/service/{uploadid}/");
        fp.setBasePathLogsAudit("/logs/audit/{uploadid}/");
        fp.setS3BucketCloudMedia("media-bucket");
        fp.setS3BucketCloudLogs("logs-bucket");
        fp.setAllowedFileTypes(List.of("image", "video", "log", "dicom", "audio", "document", "other"));
        fp.setFileTypeImage("image");
        fp.setFileTypeVideo("video");
        fp.setFileTypeLog("log");
        fp.setFileTypeDicom("dicom");
        fp.setFileTypeAudio("audio");
        fp.setFileTypeDocument("document");
        fp.setFileTypeOther("other");
        fp.setImageExtensions(List.of("jpg,jpeg,tiff,tif,png,svg,bmp,zip"));
        fp.setVideoExtensions(List.of(videoExtensions));
        fp.setAudioExtensions(List.of("mp3,wav,zip"));
        fp.setLogExtensions(List.of("txt,json,zip,log"));
        fp.setDicomExtensions(List.of("dcm,zip"));
        fp.setDocumentExtensions(List.of("zip,pdf,html"));
        fp.setOtherExtensions(List.of("zip"));
        fp.setDocumentPathPdfsExtensions(List.of("pdf"));
        fp.setDocumentPathHtmlExtensions(List.of("html"));
        fp.setDocumentPathDocumentsExtensions(List.of("zip"));
        fp.setAllPaths(
                List.of(
                        fp.getPathImages(),
                        fp.getPathVideos(),
                        fp.getPathAudio(),
                        fp.getPathDocuments(),
                        fp.getPathPdfs(),
                        fp.getPathTextAnnotations(),
                        fp.getPathServiceLog(),
                        fp.getPathAuditLog()));
        return fp;
    }

    @Test
    void resolve_userExamplePath_substitutesUploadIdAndProcedureId() {
        String uploadId = "0c6ce7fe-024a-49f7-bd67-08c73d51e4f4";
        String path =
                "/procedures/{uploadid}/public/{procedureid}/2c6ce7fe-124a-59f7-ad67-18c73251e4f4/images/original/";

        String resolved = service.resolve(uploadId, 123456L, path);

        assertThat(resolved)
                .isEqualTo(
                        "/procedures/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/public/123456/2c6ce7fe-124a-59f7-ad67-18c73251e4f4/images/original/");
        assertThat(resolved).doesNotContain("{");
    }

    @Test
    void resolve_substitutesUploadIdAndProcedureId() {
        String uploadId = "7f3a-uuid";
        String path =
                "/procedures/{uploadid}/public/{procedureid}/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/images/original/";

        String resolved = service.resolve(uploadId, 12345L, path);

        assertThat(resolved)
                .isEqualTo(
                        "/procedures/7f3a-uuid/public/12345/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/images/original/");
        assertThat(resolved).doesNotContain("{");
    }

    @Test
    void resolve_literalProcedureSegment_doesNotRequireProcedureId() {
        String uploadId = "7f3a-uuid";
        String path =
                "/procedures/{uploadid}/public/12345/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/images/original/";

        String resolved = service.resolve(uploadId, null, path);

        assertThat(resolved).contains("/public/12345/");
    }

    @Test
    void resolve_rejectsUnresolvedKeyPlaceholder() {
        assertThatThrownBy(
                        () ->
                                service.resolve(
                                        "id",
                                        1L,
                                        "/procedures/{uploadid}/public/1/{key}/images/original/"))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                            assertThat(be.getErrorCode()).isEqualTo(FileUploadConstants.ERROR_CODE_KEY_REQUIRED);
                        });
    }

    @Test
    void resolve_ensuresTrailingSlashOnAudioPath() {
        String uploadId = "7f3a-uuid";
        String path =
                "/procedures/{uploadid}/public/12345/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/audiosAnnotations";

        String resolved = service.resolve(uploadId, null, path);

        assertThat(resolved).endsWith("audiosAnnotations/");
    }

    @Test
    void resolve_requiresProcedureIdWhenPlaceholderPresent() {
        assertThatThrownBy(
                        () ->
                                service.resolve(
                                        "id",
                                        null,
                                        "/procedures/{uploadid}/public/{procedureid}/uuid/images/original/"))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_PROCEDURE_ID_REQUIRED);
    }

    @Test
    void validate_acceptsAudioPathWithOrWithoutTrailingSlashOnInput() {
        String key = "0c6ce7fe-024a-49f7-bd67-08c73d51e4f4";
        String withSlash =
                "/procedures/{uploadid}/public/12345/" + key + "/audiosAnnotations/";
        String withoutSlash =
                "/procedures/{uploadid}/public/12345/" + key + "/audiosAnnotations";

        assertThatCode(() -> service.validate("audio", "clip.mp3", withSlash)).doesNotThrowAnyException();
        assertThatCode(() -> service.validate("audio", "clip.wav", withoutSlash)).doesNotThrowAnyException();
    }

    @Test
    void validate_acceptsAudioPathWhenEnvTemplateOmitsTrailingSlash() {
        String key = "0c6ce7fe-024a-49f7-bd67-08c73d51e4f4";
        String path = "/procedures/{uploadid}/public/12345/" + key + "/audiosAnnotations";

        assertThatCode(() -> service.validate("audio", "clip.mp3", path)).doesNotThrowAnyException();
    }

    @Test
    void validate_imageZip_matchesOthersOriginal_notImagesOriginal() {
        String key = "0c6ce7fe-024a-49f7-bd67-08c73d51e4f4";
        String othersPath =
                "/procedures/{uploadid}/public/12345/" + key + "/others/original/";
        String imagesPath =
                "/procedures/{uploadid}/public/12345/" + key + "/images/original/";

        assertThatCode(() -> service.validate("image", "bundle.zip", othersPath)).doesNotThrowAnyException();
        assertThatThrownBy(() -> service.validate("image", "bundle.zip", imagesPath))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validate_videoZip_matchesOthersOriginal() {
        String key = "0c6ce7fe-024a-49f7-bd67-08c73d51e4f4";
        String path = "/procedures/{uploadid}/public/12345/" + key + "/others/original/";

        assertThatCode(() -> service.validate("video", "bundle.zip", path)).doesNotThrowAnyException();
    }

    @Test
    void validate_audioZip_matchesOthersOriginal() {
        String key = "0c6ce7fe-024a-49f7-bd67-08c73d51e4f4";
        String path = "/procedures/{uploadid}/public/12345/" + key + "/others/original/";

        assertThatCode(() -> service.validate("audio", "bundle.zip", path)).doesNotThrowAnyException();
    }

    @Test
    void validate_otherZip_matchesDocumentsPath() {
        String key = "0c6ce7fe-024a-49f7-bd67-08c73d51e4f4";
        String path = "/procedures/{uploadid}/public/12345/" + key + "/others/original/";

        assertThatCode(() -> service.validate("other", "bundle.zip", path)).doesNotThrowAnyException();
        assertThatThrownBy(() -> service.validate("other", "bundle.zip", path.replace("others", "images")))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_tablet_customPath_acceptsWithoutTemplateMatch() {
        String path =
                "/procedures/{uploadid}/public/{procedureid}/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/custom/local-only/";

        assertThatCode(() -> service.validateForInitiate(TABLET, "image", "photo.jpg", path))
                .doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_tablet_otherOnProcedurePath_accepts() {
        String path = "/procedures/{uploadid}/testimages/something/src/images/original/";

        assertThatCode(() -> service.validateForInitiate(TABLET, "other", "bundle.zip", path))
                .doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_tablet_logOnProcedurePath_rejects() {
        String path = "/procedures/{uploadid}/testimages/something/src/images/original/";

        assertThatThrownBy(() -> service.validateForInitiate(TABLET, "log", "arthroscopy-lateral.zip", path))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
                            assertThat(be.getMessage())
                                    .isEqualTo(FileUploadConstants.messageLogFileTypeRequiresLogPath("log"));
                        });
    }

    @Test
    void validateForInitiate_ccu_logOnProcedurePath_rejects() {
        String path = "/procedures/{uploadid}/testimages/something/src/images/original/";

        assertThatThrownBy(() -> service.validateForInitiate(CCU, "log", "arthroscopy-lateral.zip", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_tablet_invalidPrefix_throwsTemplateMismatch() {
        assertThatThrownBy(
                        () ->
                                service.validateForInitiate(
                                        TABLET, "image", "photo.jpg", "/invalid/{uploadid}/images/original/"))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_tablet_dicomFileType_rejected() {
        assertThatThrownBy(
                        () ->
                                service.validateForInitiate(
                                        TABLET,
                                        "dicom",
                                        "study.dcm",
                                        "/procedures/{uploadid}/dicom/{procedureid}/key/others/original/"))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_DICOM_UPLOAD_NOT_ALLOWED_FOR_TABLET);
    }

    @Test
    void validateForInitiate_tablet_logService_log_accepts() {
        String path = "/logs/service/{uploadid}/";

        assertThatCode(() -> service.validateForInitiate(TABLET, "log", "app.txt", path))
                .doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_tablet_logService_other_rejects() {
        String path = "/logs/service/{uploadid}/";

        assertThatThrownBy(() -> service.validateForInitiate(TABLET, "other", "bundle.zip", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_tablet_logAuditCustom_other_rejects() {
        String path = "/logs/audit/{uploadid}/custom/subfolder/";

        assertThatThrownBy(() -> service.validateForInitiate(TABLET, "other", "bundle.zip", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_tablet_logService_video_rejects() {
        String path = "/logs/service/{uploadid}/";

        assertThatThrownBy(() -> service.validateForInitiate(TABLET, "video", "clip.mp4", path))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
                            assertThat(be.getMessage())
                                    .isEqualTo(
                                            FileUploadConstants.messageLogFileTypeRequiredForLogBasePath("log"));
                        });
    }

    @Test
    void validateForInitiate_tablet_logAuditCustom_image_rejects() {
        String path = "/logs/audit/{uploadid}/custom/subfolder/";

        assertThatThrownBy(() -> service.validateForInitiate(TABLET, "image", "photo.jpg", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_tablet_dicomPathWithImageFileType_allowed() {
        String path = "/procedures/{uploadid}/dicom/{procedureid}/images/original/";

        assertThatCode(() -> service.validateForInitiate(TABLET, "image", "photo.jpg", path))
                .doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_ccu_customDicomPrefix_accepts() {
        String path = "/procedures/{uploadid}/dicom/{procedureid}/test/original/";

        assertThatCode(() -> service.validateForInitiate(CCU, "dicom", "study.dcm", path))
                .doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_ccu_legacyDicomRoot_rejects() {
        String path = "/procedures/dicom/{uploadid}/test/original/";

        assertThatThrownBy(() -> service.validateForInitiate(CCU, "dicom", "study.dcm", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_INVALID_TARGET_FILE_PATH);
    }

    @Test
    void validateForInitiate_ccu_dicomOffSegment_accepts() {
        String path = "/procedures/{uploadid}/{procedureid}/study.dcm";

        assertThatCode(() -> service.validateForInitiate(CCU, "dicom", "study.dcm", path))
                .doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_ccu_dicomZipOffSegment_accepts() {
        String path = "/procedures/{uploadid}/staging/bundles/";

        assertThatCode(() -> service.validateForInitiate(CCU, "dicom", "study-bundle.zip", path))
                .doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_ccu_imageDcmOffSegment_rejects() {
        String path = "/procedures/{uploadid}/staging/study.dcm";

        assertThatThrownBy(() -> service.validateForInitiate(CCU, "image", "study.dcm", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_ccu_logService_otherZip_rejects() {
        String path = "/logs/service/{uploadid}/";

        assertThatThrownBy(() -> service.validateForInitiate(CCU, "other", "bundle.zip", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_ccu_logServiceCustom_otherZip_rejects() {
        String path = "/logs/service/{uploadid}/custom/subfolder/";

        assertThatThrownBy(() -> service.validateForInitiate(CCU, "other", "bundle.zip", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_ccu_logAudit_otherZip_rejects() {
        String path = "/logs/audit/{uploadid}/";

        assertThatThrownBy(() -> service.validateForInitiate(CCU, "other", "bundle.zip", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_ccu_logAuditCustom_otherZip_rejects() {
        String path = "/logs/audit/{uploadid}/custom/subfolder/";

        assertThatThrownBy(() -> service.validateForInitiate(CCU, "other", "bundle.zip", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validate_videoWebm_matchesVideosPath_whenExtensionConfigured() {
        service = buildService(configuredPropertiesWithVideoExtensions("mp4,mov,mpeg,avi,webm,zip"));
        String key = "0c6ce7fe-024a-49f7-bd67-08c73d51e4f4";
        String videosPath =
                "/procedures/{uploadid}/public/12345/" + key + "/videos/original/";
        String othersPath =
                "/procedures/{uploadid}/public/12345/" + key + "/others/original/";

        assertThatCode(() -> service.validate("video", "clip.webm", videosPath)).doesNotThrowAnyException();
        assertThatThrownBy(() -> service.validate("video", "clip.webm", othersPath))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_ccu_customLogPrefix_accepts() {
        String path = "/logs/service/{uploadid}/test/others/original/";

        assertThatCode(() -> service.validateForInitiate(CCU, "log", "app.txt", path)).doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_ccu_logService_logTxt_accepts() {
        String path = "/logs/service/{uploadid}/";

        assertThatCode(() -> service.validateForInitiate(CCU, "log", "app.txt", path)).doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_ccu_logService_video_rejects() {
        String path = "/logs/service/{uploadid}/";

        assertThatThrownBy(() -> service.validateForInitiate(CCU, "video", "clip.mp4", path))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
                            assertThat(be.getMessage())
                                    .isEqualTo(
                                            FileUploadConstants.messageLogFileTypeRequiredForLogBasePath("log"));
                        });
    }

    @Test
    void validateForInitiate_ccu_logAuditCustom_video_rejects() {
        String path = "/logs/audit/{uploadid}/custom/subfolder/";

        assertThatThrownBy(() -> service.validateForInitiate(CCU, "video", "clip.mp4", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_ccu_ccuStagingPath_rejects() {
        String path = "/ccu-staging/{uploadid}/configs/original/";

        assertThatThrownBy(() -> service.validateForInitiate(CCU, "other", "bundle.zip", path))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);
    }

    @Test
    void validateForInitiate_ccu_customProcedurePath_accepts() {
        String path = "/procedures/{uploadid}/test/original/";

        assertThatCode(() -> service.validateForInitiate(CCU, "video", "clip.mp4", path))
                .doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_ccu_imagesTemplate_accepts() {
        String path =
                "/procedures/{uploadid}/public/{procedureid}/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/images/original/";

        assertThatCode(() -> service.validateForInitiate(CCU, "image", "photo.jpg", path))
                .doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_ccu_videosTemplate_accepts() {
        String path =
                "/procedures/{uploadid}/public/{procedureid}/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/videos/original/";

        assertThatCode(() -> service.validateForInitiate(CCU, "video", "clip.mp4", path))
                .doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_ccu_documentTemplate_accepts() {
        String path =
                "/procedures/{uploadid}/public/{procedureid}/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/others/original/";

        assertThatCode(() -> service.validateForInitiate(CCU, "other", "bundle.zip", path))
                .doesNotThrowAnyException();
    }

    @Test
    void classify_tablet_customPath_externalUploadCloud() {
        String path =
                "/procedures/{uploadid}/public/{procedureid}/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/custom/local-only/";

        UploadDestinationClassification result = service.classify(TABLET, "image", path);

        assertThat(result.externalUploadRequired()).isEqualTo(1);
        assertThat(result.s3Bucket()).isEqualTo("media-bucket");
    }

    @Test
    void classify_tablet_logCustomPrefix_externalUploadCloudLogs() {
        String path = "/logs/service/{uploadid}/test/others/original/";

        UploadDestinationClassification result = service.classify(TABLET, "log", path);

        assertThat(result.externalUploadRequired()).isEqualTo(1);
        assertThat(result.s3Bucket()).isEqualTo("logs-bucket");
    }

    @Test
    void classify_tablet_imagesPath_externalUploadCloud() {
        String path =
                "/procedures/{uploadid}/public/{procedureid}/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/images/original/";

        UploadDestinationClassification result = service.classify(TABLET, "image", path);

        assertThat(result.externalUploadRequired()).isEqualTo(1);
    }

    @Test
    void classify_ccu_dicomPath_externalUploadPacs() {
        String path = "/procedures/{uploadid}/dicom/{procedureid}/study.dcm";

        UploadDestinationClassification result = service.classify(CCU, "dicom", path);

        assertThat(result.externalUploadRequired()).isEqualTo(2);
    }

    @Test
    void classify_ccu_dicomDcmOffSegment_externalUploadLocalOnly() {
        String path = "/procedures/{uploadid}/{procedureid}/study.dcm";

        UploadDestinationClassification result = service.classify(CCU, "dicom", path);

        assertThat(result.externalUploadRequired()).isEqualTo(0);
        assertThat(result.s3Bucket()).isNull();
    }

    @Test
    void classify_ccu_dicomZipOffSegment_externalUploadLocalOnly() {
        String path = "/procedures/{uploadid}/staging/bundles/";

        UploadDestinationClassification result = service.classify(CCU, "dicom", path);

        assertThat(result.externalUploadRequired()).isEqualTo(0);
        assertThat(result.s3Bucket()).isNull();
    }

    @Test
    void classify_ccu_imagePath_externalUploadLocalOnly() {
        String path = "/procedures/{uploadid}/{procedureid}/images/original/";

        UploadDestinationClassification result = service.classify(CCU, "image", path);

        assertThat(result.externalUploadRequired()).isEqualTo(0);
    }

    @Test
    void classify_ccu_logPath_externalUploadCloudLogs() {
        String path = "/logs/service/{uploadid}/";

        UploadDestinationClassification result = service.classify(CCU, "log", path);

        assertThat(result.externalUploadRequired()).isEqualTo(1);
        assertThat(result.s3Bucket()).isEqualTo("logs-bucket");
    }

    @Test
    void classify_ccu_otherOnLogPath_rejectedAtValidate() {
        String path = "/logs/audit/{uploadid}/custom/";

        assertThatThrownBy(() -> service.validateForInitiate(CCU, "other", "bundle.zip", path))
                .isInstanceOf(BaseException.class);
    }

    @Test
    void classify_ccu_otherOnProcedurePath_externalUploadLocalOnly() {
        String path = "/procedures/{uploadid}/{procedureid}/others/original/";

        UploadDestinationClassification result = service.classify(CCU, "other", path);

        assertThat(result.externalUploadRequired()).isEqualTo(0);
    }

    @Test
    void classify_ccu_customProcedurePath_localOnly() {
        String path = "/procedures/{uploadid}/test/original/";

        UploadDestinationClassification result = service.classify(CCU, "video", path);

        assertThat(result.externalUploadRequired()).isEqualTo(0);
    }

    @Test
    void classify_ccu_pathOutsidePrefixes_externalUploadLocalOnly() {
        String path = "/edge-local/{uploadid}/configs/";

        UploadDestinationClassification result = service.classify(CCU, "image", path);

        assertThat(result.externalUploadRequired()).isEqualTo(0);
        assertThat(result.s3Bucket()).isNull();
    }

    @Test
    void validateForInitiate_rejectsRepeatedSlashes() {
        assertThatThrownBy(
                        () ->
                                service.validateForInitiate(
                                        TABLET, "video", "clip.mp4", "/procedures/{uploadid}////"))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_INVALID_TARGET_FILE_PATH);
                            assertThat(be.getMessage())
                                    .isEqualTo(FileUploadConstants.messageInvalidTargetFilePathFormat());
                        });
    }

    @Test
    void validateForInitiate_rejectsSpecialOnlySegment() {
        assertThatThrownBy(
                        () -> service.validateForInitiate(TABLET, "video", "clip.mp4", "/procedures/{uploadid}/&/"))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getMessage())
                                    .isEqualTo(
                                            FileUploadConstants.messageInvalidTargetFilePathSpecialCharacters());
                        });
    }

    @Test
    void validateForInitiate_rejectsUnknownPlaceholder() {
        assertThatThrownBy(
                        () ->
                                service.validateForInitiate(
                                        TABLET, "video", "clip.mp4", "/procedures/{uploadid}/{custom}/"))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getMessage())
                                    .isEqualTo(FileUploadConstants.messageInvalidTargetFilePathPlaceholder());
                        });
    }

    @Test
    void validateForInitiate_acceptsMixedSegmentNames() {
        String path = "/procedures/{uploadid}/pear's/";

        assertThatCode(() -> service.validateForInitiate(TABLET, "video", "clip.mp4", path))
                .doesNotThrowAnyException();
    }

    @Test
    void validateForInitiate_acceptsPathWithoutTrailingSlash() {
        assertThatCode(
                        () ->
                                service.validateForInitiate(
                                        TABLET, "video", "clip.mp4", "/procedures/{uploadid}"))
                .doesNotThrowAnyException();
    }
}
