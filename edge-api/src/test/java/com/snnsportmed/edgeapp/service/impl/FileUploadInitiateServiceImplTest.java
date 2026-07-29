package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.request.FileUploadInitiateRequest;
import com.snnsportmed.edgeapp.dto.response.FileUploadInitiateResponse;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.exception.InvalidMetadataException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.DiskSpaceService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.upload.FileUploadTargetPathService;
import com.snnsportmed.edgeapp.upload.UploadDestinationClassification;
import com.snnsportmed.edgeapp.validation.FileMetadataValidator;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileUploadInitiateServiceImplTest {

    private static final String FILE_UPLOAD_INITIATED_TEMPLATE =
            "File upload initiated with filename {filename}, size {filesize}, uploadid {uploadid}";

    private static final String VALID_CONTENT_HASH =
            "sha256:"
                    + "a".repeat(16)
                    + "b".repeat(16)
                    + "c".repeat(16)
                    + "d".repeat(16);

    /** Sizes relative to mocked {@link EdgeProperties#getFileUploadProperties()} threshold. */
    private static final long SINGLE_THRESHOLD_BYTES = 1_024L;

    private static final long DEFAULT_CHUNK_BYTES = 256L;

    @Mock
    private EdgeProperties edgeProperties;

    @Mock
    private DiskSpaceService diskSpaceService;

    @Mock
    private FileUploadRepository fileUploadRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private EventTypeIdResolver eventTypeIdResolver;

    @Mock
    private HttpServletRequest httpRequest;

    @Mock
    private FileMetadataValidator fileMetadataValidator;

    @Mock
    private FileUploadTargetPathService fileUploadTargetPathService;

    @InjectMocks
    private FileUploadInitiateServiceImpl service;

    private static final String SAMPLE_TARGET_FILE_PATH =
            "/procedures/{uploadid}/public/{procedureid}/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/videos/original/";

    @BeforeEach
    void stubFileMetadataValidator() {
        lenient().doNothing().when(fileMetadataValidator).validate(anyString(), anyString());
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // --- Reflection: private helpers on FileUploadInitiateServiceImpl ---

    @Test
    void isValidSha256ContentHash_acceptsCanonicalFormat() {
        assertThat(invokeIsValidSha256ContentHash(VALID_CONTENT_HASH)).isTrue();
    }

    @Test
    void isValidSha256ContentHash_rejectsWrongLengthDigest() {
        assertThat(invokeIsValidSha256ContentHash("sha256:" + "a".repeat(63))).isFalse();
    }

    @Test
    void isValidSha256ContentHash_rejectsNonHex() {
        assertThat(invokeIsValidSha256ContentHash("sha256:" + "g".repeat(64))).isFalse();
    }

    @Test
    void isValidSha256ContentHash_rejectsSpaceInValue() {
        assertThat(
                        invokeIsValidSha256ContentHash(
                                VALID_CONTENT_HASH.substring(0, 10)
                                        + " "
                                        + VALID_CONTENT_HASH.substring(10)))
                .isFalse();
    }

    @Test
    void isValidSha256ContentHash_rejectsHyphenInDigest() {
        String withHyphen =
                "sha256:" + "a".repeat(32) + "-" + "b".repeat(31);
        assertThat(invokeIsValidSha256ContentHash(withHyphen)).isFalse();
    }

    @Test
    void fullContentHashPattern_matchesConstantRegex() {
        assertThat(FileUploadConstants.FULL_CONTENT_HASH_PATTERN.matcher(VALID_CONTENT_HASH).matches())
                .isTrue();
    }

    @Test
    void calculateTotalChunks_integerCeiling_matchesExpectation() {
        assertThat(invokeCalculateTotalChunks(1792L, 256L)).isEqualTo(7);
        assertThat(invokeCalculateTotalChunks(256L, 256L)).isEqualTo(1);
        assertThat(invokeCalculateTotalChunks(0L, 256L)).isEqualTo(0);
        assertThat(invokeCalculateTotalChunks(1L, 256L)).isEqualTo(1);
    }

    @Test
    void calculateTotalChunks_rejectsNonPositiveChunkSize() {
        assertThatThrownBy(() -> invokeCalculateTotalChunks(100L, 0L))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue("errorCode", "UPLOAD_CHUNK_CONFIG_INVALID")
                .hasFieldOrPropertyWithValue("status", HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    void calculateTotalChunks_rejectsOverflow() {
        long fileBytes = (Integer.MAX_VALUE + 1L) * 1000L;
        assertThatThrownBy(() -> invokeCalculateTotalChunks(fileBytes, 1L))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue("errorCode", "FILE_SIZE_EXCEEDS_CHUNKED_LIMIT")
                .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST);
    }

    @Test
    void determineFileUploadStrategy_matchesSingleThreshold() {
        EdgeProperties.FileUploadProperties fp = new EdgeProperties.FileUploadProperties();
        fp.setSingleThresholdBytes(1_024L);
        assertThat(invokeDetermineFileUploadStrategy(512L, fp)).isEqualTo(FileUploadStrategy.SINGLE);
        assertThat(invokeDetermineFileUploadStrategy(1_024L, fp)).isEqualTo(FileUploadStrategy.SINGLE);
        assertThat(invokeDetermineFileUploadStrategy(1_025L, fp)).isEqualTo(FileUploadStrategy.CHUNKED);
    }

    private boolean invokeIsValidSha256ContentHash(String trimmed) {
        Boolean result = ReflectionTestUtils.invokeMethod(service, "isValidSha256ContentHash", trimmed);
        return Boolean.TRUE.equals(result);
    }

    private static int invokeCalculateTotalChunks(long fileSizeBytes, long chunkSizeBytes) {
        Integer result =
                ReflectionTestUtils.invokeMethod(
                        FileUploadInitiateServiceImpl.class,
                        "calculateTotalChunks",
                        fileSizeBytes,
                        chunkSizeBytes);
        return result != null ? result : 0;
    }

    private static FileUploadStrategy invokeDetermineFileUploadStrategy(
            long fileSizeBytes, EdgeProperties.FileUploadProperties fp) {
        Object result =
                ReflectionTestUtils.invokeMethod(
                        FileUploadInitiateServiceImpl.class,
                        "determineFileUploadStrategy",
                        fileSizeBytes,
                        fp);
        return (FileUploadStrategy) result;
    }

    // --- initiateUpload ---

    /** Stubs collaborators used after validation passes (success path and audit-failure path). Not used for early validation-only tests. */
    private void stubHappyPathMocks() {
        EdgeProperties.FileUploadProperties fp = new EdgeProperties.FileUploadProperties();
        fp.setSingleThresholdBytes(SINGLE_THRESHOLD_BYTES);
        fp.setDefaultChunkSizeBytes(DEFAULT_CHUNK_BYTES);
        fp.setDiskSafetyBufferBytes(512L);
        when(edgeProperties.getFileUploadProperties()).thenReturn(fp);
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                        Map.of(AuditEventTypeCode.FILE_UPLOAD_INITIATED.code(), 5),
                        Map.of(
                                AuditEventTypeCode.FILE_UPLOAD_INITIATED.code(),
                                FILE_UPLOAD_INITIATED_TEMPLATE)));
        doNothing().when(diskSpaceService).validateRequiredDiskSpace(anyLong(), any());
        doNothing()
                .when(fileUploadTargetPathService)
                .validateForInitiate(anyString(), anyString(), anyString(), anyString());
        when(fileUploadTargetPathService.resolve(anyString(), any(), anyString()))
                .thenAnswer(
                        inv ->
                                "/procedures/"
                                        + inv.getArgument(0)
                                        + "/public/100/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/videos/original/");
        when(fileUploadTargetPathService.classify(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new UploadDestinationClassification(1, "test-media-bucket"));
        when(httpRequest.getHeader(FileUploadConstants.AUTHORIZATION_HEADER)).thenReturn("Bearer test-jwt-token");
        when(fileUploadRepository.save(any(FileUpload.class)))
                .thenAnswer(inv -> {
                    FileUpload fu = inv.getArgument(0);
                    fu.setId(42L);
                    return fu;
                });
    }

    private void stubValidBearer() {
        when(httpRequest.getHeader(FileUploadConstants.AUTHORIZATION_HEADER)).thenReturn("Bearer test-jwt-token");
    }

    /**
     * When {@code X-Forwarded-For} is absent, {@link com.snnsportmed.edgeapp.web.ClientIpResolver} uses {@code X-Real-IP}
     * then {@link HttpServletRequest#getRemoteAddr()}.
     */
    private void stubClientIpFromRemoteAddr() {
        when(httpRequest.getRemoteAddr()).thenReturn("10.0.0.55");
    }

    @Test
    void initiateUpload_success_singleStrategy() {
        stubHappyPathMocks();
        stubClientIpFromRemoteAddr();
        FileUploadInitiateRequest request =
                validRequestBuilder().filesizebytes(SINGLE_THRESHOLD_BYTES / 2).build();

        FileUploadInitiateResponse response = service.initiateUpload(request, httpRequest);

        assertThat(response.getUploadid()).isNotBlank();
        assertThat(response.getStatus()).isEqualTo("initiated");
        assertThat(response.getStrategy()).isEqualTo("single");
        assertThat(response.getChunkSizeBytes()).isNull();
        assertThat(response.getTotalChunks()).isNull();

        ArgumentCaptor<FileUpload> fileCaptor = ArgumentCaptor.forClass(FileUpload.class);
        verify(fileUploadRepository).save(fileCaptor.capture());
        assertThat(fileCaptor.getValue().getUploadedby()).isNull();
        assertThat(fileCaptor.getValue().getUploadedbydevice()).isEqualTo("tablet");
        assertThat(fileCaptor.getValue().getLocalpath())
                .isEqualTo(
                        "/procedures/"
                                + response.getUploadid()
                                + "/public/100/0c6ce7fe-024a-49f7-bd67-08c73d51e4f4/videos/original/");

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getEventtype()).isEqualTo(5);
        assertThat(auditCaptor.getValue().getActor()).isNull();
        assertThat(auditCaptor.getValue().getMessage())
                .isEqualTo(
                        "File upload initiated with filename arthroscopy-lateral-view.mp4, size 512, uploadid "
                                + response.getUploadid());
        assertThat(auditCaptor.getValue().getSourceip()).isEqualTo("10.0.0.55");
        verify(diskSpaceService).validateRequiredDiskSpace(eq(SINGLE_THRESHOLD_BYTES / 2), anyString());
    }

    @Test
    void initiateUpload_localOnlyDestination_staysInitiatedUntilSinglePut() {
        stubHappyPathMocks();
        stubClientIpFromRemoteAddr();
        when(fileUploadTargetPathService.classify(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new UploadDestinationClassification(0, null));
        FileUploadInitiateRequest request =
                validRequestBuilder().filesizebytes(SINGLE_THRESHOLD_BYTES / 2).build();

        FileUploadInitiateResponse response = service.initiateUpload(request, httpRequest);

        assertThat(response.getStatus()).isEqualTo("initiated");

        ArgumentCaptor<FileUpload> fileCaptor = ArgumentCaptor.forClass(FileUpload.class);
        verify(fileUploadRepository).save(fileCaptor.capture());
        assertThat(fileCaptor.getValue().getExternaluploadrequired()).isZero();
        assertThat(fileCaptor.getValue().getStatus()).isEqualTo("initiated");
    }

    @Test
    void initiateUpload_withJwtOktaUsername_setsUploadedByAndActorFromClaim() {
        stubHappyPathMocks();
        stubClientIpFromRemoteAddr();
        Jwt jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "none")
                        .claim("username", "Okta_00u21r1oirbqaN65w1d8")
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        FileUploadInitiateRequest request =
                validRequestBuilder().filesizebytes(SINGLE_THRESHOLD_BYTES / 2).build();

        FileUploadInitiateResponse response = service.initiateUpload(request, httpRequest);

        ArgumentCaptor<FileUpload> fileCaptor = ArgumentCaptor.forClass(FileUpload.class);
        verify(fileUploadRepository).save(fileCaptor.capture());
        assertThat(fileCaptor.getValue().getUploadedby()).isEqualTo("Okta_00u21r1oirbqaN65w1d8");
        assertThat(fileCaptor.getValue().getUploadedbydevice()).isEqualTo("tablet");

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getActor()).isEqualTo("Okta_00u21r1oirbqaN65w1d8");
        assertThat(response.getUploadid()).isNotBlank();
    }

    @Test
    void initiateUpload_withJwtNonOktaUsername_usesFullClaimValue() {
        stubHappyPathMocks();
        stubClientIpFromRemoteAddr();
        Jwt jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "none")
                        .claim("username", "plainActorId")
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        FileUploadInitiateRequest request =
                validRequestBuilder().filesizebytes(SINGLE_THRESHOLD_BYTES / 2).build();

        service.initiateUpload(request, httpRequest);

        ArgumentCaptor<FileUpload> fileCaptor = ArgumentCaptor.forClass(FileUpload.class);
        verify(fileUploadRepository).save(fileCaptor.capture());
        assertThat(fileCaptor.getValue().getUploadedby()).isEqualTo("plainActorId");

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getActor()).isEqualTo("plainActorId");
    }

    @Test
    void initiateUpload_auditUsesFirstAddressFromXForwardedFor() {
        stubHappyPathMocks();
        when(httpRequest.getHeader("X-Forwarded-For")).thenReturn("203.0.113.10, 10.0.0.1");

        FileUploadInitiateRequest request =
                validRequestBuilder().filesizebytes(SINGLE_THRESHOLD_BYTES / 2).build();

        FileUploadInitiateResponse response = service.initiateUpload(request, httpRequest);

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getSourceip()).isEqualTo("203.0.113.10");
        assertThat(response.getUploadid()).isNotBlank();
    }

    @Test
    void initiateUpload_success_chunkedStrategy() {
        stubHappyPathMocks();
        stubClientIpFromRemoteAddr();
        long fileSize = SINGLE_THRESHOLD_BYTES + DEFAULT_CHUNK_BYTES * 3;
        FileUploadInitiateRequest request = validRequestBuilder().filesizebytes(fileSize).build();

        FileUploadInitiateResponse response = service.initiateUpload(request, httpRequest);

        assertThat(response.getStrategy()).isEqualTo("chunked");
        assertThat(response.getChunkSizeBytes()).isEqualTo(DEFAULT_CHUNK_BYTES);
        assertThat(response.getTotalChunks()).isEqualTo(7);

        verify(fileUploadRepository).save(any(FileUpload.class));
        verify(auditLogService).logAuditEvent(any(AuditLog.class));
    }

    @Test
    void initiateUpload_rejectsMissingBearer() {
        when(httpRequest.getHeader(FileUploadConstants.AUTHORIZATION_HEADER)).thenReturn(null);
        FileUploadInitiateRequest request = validRequestBuilder().build();

        assertThatThrownBy(() -> service.initiateUpload(request, httpRequest))
                .isInstanceOf(InvalidMetadataException.class);

        verifyNoInteractions(fileUploadRepository, auditLogService);
    }

    @Test
    void initiateUpload_rejectsInvalidTargetFilePath() {
        stubValidBearer();
        FileUploadInitiateRequest request = validRequestBuilder().build();
        doThrow(
                        new BaseException(
                                "path mismatch",
                                HttpStatus.BAD_REQUEST,
                                FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH,
                                true,
                                false))
                .when(fileUploadTargetPathService)
                .validateForInitiate(anyString(), anyString(), anyString(), anyString());

        assertThatThrownBy(() -> service.initiateUpload(request, httpRequest))
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue(
                        "errorCode", FileUploadConstants.ERROR_CODE_TARGET_FILE_PATH_FILE_TYPE_MISMATCH);

        verifyNoInteractions(fileUploadRepository, auditLogService);
    }

    @Test
    void initiateUpload_whenAuditFails_exceptionPropagates() {
        stubHappyPathMocks();
        stubClientIpFromRemoteAddr();
        FileUploadInitiateRequest request = validRequestBuilder().build();
        doThrow(new RuntimeException("audit write failed")).when(auditLogService).logAuditEvent(any(AuditLog.class));

        assertThatThrownBy(() -> service.initiateUpload(request, httpRequest))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("audit write failed");

        verify(fileUploadRepository).save(any(FileUpload.class));
        verify(auditLogService).logAuditEvent(any(AuditLog.class));
    }

    private static FileUploadInitiateRequest.FileUploadInitiateRequestBuilder validRequestBuilder() {
        return FileUploadInitiateRequest.builder()
                .procedureid(100L)
                .filetype("video")
                .filename("arthroscopy-lateral-view.mp4")
                .filesizebytes(SINGLE_THRESHOLD_BYTES / 2)
                .contenthash(VALID_CONTENT_HASH)
                .targetfilepath(SAMPLE_TARGET_FILE_PATH)
                .initiatedby("tablet");
    }
}
