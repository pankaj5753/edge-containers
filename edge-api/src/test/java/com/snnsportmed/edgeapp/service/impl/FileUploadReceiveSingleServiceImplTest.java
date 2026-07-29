package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.response.FileUploadSinglePutResponse;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.enums.FileUploadFailurePhase;
import com.snnsportmed.edgeapp.upload.FileUploadReceiveFailedEvent;
import com.snnsportmed.edgeapp.upload.FileUploadTerminalBusinessFailedEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;

@ExtendWith(MockitoExtension.class)
class FileUploadReceiveSingleServiceImplTest {

    private static final String FILE_UPLOAD_TRANSFER_PENDING_TEMPLATE =
            "File stored locally awaiting transfer: {filename} size {filesize} uploadid {uploadid} hash_verified {hash_verified}";

    @Mock
    private EdgeProperties edgeProperties;

    @Mock
    private FileUploadRepository fileUploadRepository;

    @SuppressWarnings("unused")
    @Mock
    private AuditLogService auditLogService;

    @Mock
    private EventTypeIdResolver eventTypeIdResolver;

    @Mock
    private FileUploadReceiveFailurePersistence fileUploadReceiveFailurePersistence;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private FileUploadReceiveSingleServiceImpl service;

    @BeforeEach
    void setUpService() {
        service =
                new FileUploadReceiveSingleServiceImpl(
                        edgeProperties,
                        fileUploadRepository,
                        auditLogService,
                        eventTypeIdResolver,
                        eventPublisher,
                        spy(new FileUploadSuccessAuditFailureSupport(fileUploadReceiveFailurePersistence)));
    }

    private static String localPathFor(String uploadId) {
        return "/procedures/" + uploadId + "/public/100/test-key/images/original/";
    }

    private static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void safeFileNameComponent_usesLastSegment() {
        assertThat(FileUploadReceiveSingleServiceImpl.safeFileNameComponent("a/b/clip.mp4")).isEqualTo("clip.mp4");
        assertThat(FileUploadReceiveSingleServiceImpl.safeFileNameComponent("a\\b\\clip.mp4")).isEqualTo("clip.mp4");
    }

    @Test
    void safeFileNameComponent_fallsBackForUnsafe() {
        assertThat(FileUploadReceiveSingleServiceImpl.safeFileNameComponent("..")).isEqualTo("upload.dat");
        assertThat(FileUploadReceiveSingleServiceImpl.safeFileNameComponent("a/..")).isEqualTo("upload.dat");
    }

    @Test
    void receiveSingleUpload_createsUploadIdDirectoryAndStoresFile(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "d68e76b8-5964-4ebe-a1fc-d27fbb879e4d";
        byte[] body = "hello".getBytes(StandardCharsets.UTF_8);
        Path perUploadDirBefore = uploadsRoot.resolve(uploadId);
        assertThat(Files.exists(perUploadDirBefore)).isFalse();

        EdgeProperties.App app = new EdgeProperties.App();
        app.setBasePath(uploadsRoot.resolve("app-base").toString());
        app.setUploadsPath(uploadsRoot.toAbsolutePath().normalize().toString());
        when(edgeProperties.getApp()).thenReturn(app);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("arthroscopy-lateral-test.jpg");
        row.setFiletype("image");
        row.setFilesizebytes((long) body.length);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(1);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        7),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        FILE_UPLOAD_TRANSFER_PENDING_TEMPLATE)));

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);
        httpRequest.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        Logger svcLogger = (Logger) LoggerFactory.getLogger(FileUploadReceiveSingleServiceImpl.class);
        ListAppender<ILoggingEvent> logAppender = new ListAppender<>();
        logAppender.start();
        svcLogger.addAppender(logAppender);
        FileUploadSinglePutResponse response;
        try {
            response = service.receiveSingleUpload(uploadId, httpRequest);
        } finally {
            svcLogger.detachAppender(logAppender);
        }

        String joined =
                logAppender.list.stream().map(ILoggingEvent::getFormattedMessage).collect(Collectors.joining("\n"));
        assertThat(joined)
                .contains("receive_ready")
                .contains(uploadId)
                .contains("receive_finished")
                .contains("audit_event_type_id=7");

        assertThat(response.getUploadId()).isEqualTo(uploadId);
        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.TRANSFER_PENDING.asDb());
        assertThat(response.getMessage())
                .isEqualTo(FileUploadConstants.MSG_SUCCESS_SINGLE_STORED_CLOUD_TRANSFER);

        Path receiveDir =
                FileUploadStorageSupport.resolveReceiveDirectory(
                        uploadsRoot.toAbsolutePath().normalize(),
                        row.getUploadedbydevice(),
                        row.getLocalpath());
        assertThat(Files.isDirectory(receiveDir)).isTrue();
        Path finalFile = receiveDir.resolve("arthroscopy-lateral-test.jpg");
        assertThat(Files.exists(finalFile)).isTrue();
        assertThat(Files.readAllBytes(finalFile)).isEqualTo(body);

        verify(fileUploadRepository).save(any(FileUpload.class));
    }

    @Test
    void receiveSingleUpload_auditFailure_returns200KeepsFileAndDbStatus(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "single-audit-fail-1";
        byte[] body = "hello".getBytes(StandardCharsets.UTF_8);

        EdgeProperties.App app = new EdgeProperties.App();
        app.setUploadsPath(uploadsRoot.toAbsolutePath().normalize().toString());
        when(edgeProperties.getApp()).thenReturn(app);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("clip.mp4");
        row.setFilesizebytes((long) body.length);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(1);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        7),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        FILE_UPLOAD_TRANSFER_PENDING_TEMPLATE)));
        doThrow(new DataIntegrityViolationException("audit db down"))
                .when(auditLogService)
                .logAuditEvent(any());

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);
        httpRequest.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        FileUploadSinglePutResponse response = service.receiveSingleUpload(uploadId, httpRequest);

        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.TRANSFER_PENDING.asDb());
        Path finalFile =
                FileUploadStorageSupport.resolveReceiveDirectory(
                                uploadsRoot.toAbsolutePath().normalize(),
                                row.getUploadedbydevice(),
                                row.getLocalpath())
                        .resolve("clip.mp4");
        assertThat(Files.exists(finalFile)).isTrue();
        assertThat(Files.readAllBytes(finalFile)).isEqualTo(body);
        verify(fileUploadReceiveFailurePersistence)
                .persistStoredSuccessAuditFailure(
                        eq(uploadId), eq("clip.mp4"), eq((long) body.length), any(), any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    private static final String FILE_UPLOAD_LOCAL_ONLY_TEMPLATE =
            "File upload stored locally only (no cloud transfer): {filename} size {filesize} uploadid {uploadid} hash_verified {hash_verified}";

    @Test
    void receiveSingleUpload_localOnlyDestination_logsLocalOnlyAudit(@TempDir Path uploadsRoot) {
        String uploadId = "a1b2c3d4-e5f6-7890-abcd-ef1234567890";
        byte[] body = "local-only".getBytes(StandardCharsets.UTF_8);

        EdgeProperties.App app = new EdgeProperties.App();
        app.setBasePath(uploadsRoot.resolve("app-base").toString());
        app.setUploadsPath(uploadsRoot.toAbsolutePath().normalize().toString());
        when(edgeProperties.getApp()).thenReturn(app);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("local-only.jpg");
        row.setFiletype("image");
        row.setFilesizebytes((long) body.length);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_LOCAL_ONLY.code(), 18),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_LOCAL_ONLY.code(),
                                        FILE_UPLOAD_LOCAL_ONLY_TEMPLATE)));

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);
        httpRequest.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        FileUploadSinglePutResponse response = service.receiveSingleUpload(uploadId, httpRequest);

        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.LOCAL_ONLY.asDb());
        assertThat(response.getMessage())
                .isEqualTo(FileUploadConstants.MSG_SUCCESS_SINGLE_STORED_LOCAL_ONLY);
        verify(auditLogService).logAuditEvent(any());
        verify(eventTypeIdResolver).requireId(AuditEventTypeCode.FILE_UPLOAD_LOCAL_ONLY);
    }

    @Test
    void receiveSingleUpload_transferPending_usesCloudTransferMessage(@TempDir Path uploadsRoot) {
        String uploadId = "c1d2e3f4-a5b6-7890-cdef-123456789abc";
        byte[] body = "cloud".getBytes(StandardCharsets.UTF_8);

        EdgeProperties.App app = new EdgeProperties.App();
        app.setBasePath(uploadsRoot.resolve("app-base").toString());
        app.setUploadsPath(uploadsRoot.toAbsolutePath().normalize().toString());
        when(edgeProperties.getApp()).thenReturn(app);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("cloud.jpg");
        row.setFiletype("image");
        row.setFilesizebytes((long) body.length);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(FileUploadStatus.EXTERNAL_UPLOAD_CLOUD);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        7),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        FILE_UPLOAD_TRANSFER_PENDING_TEMPLATE)));

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);
        httpRequest.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        FileUploadSinglePutResponse response = service.receiveSingleUpload(uploadId, httpRequest);

        assertThat(response.getMessage())
                .isEqualTo(FileUploadConstants.MSG_SUCCESS_SINGLE_STORED_CLOUD_TRANSFER);
    }

    @Test
    void receiveSingleUpload_pacsDestination_usesPacsTransferMessage(@TempDir Path uploadsRoot) {
        String uploadId = "d1e2f3a4-b5c6-7890-def1-23456789abcd";
        byte[] body = "pacs".getBytes(StandardCharsets.UTF_8);

        EdgeProperties.App app = new EdgeProperties.App();
        app.setBasePath(uploadsRoot.resolve("app-base").toString());
        app.setUploadsPath(uploadsRoot.toAbsolutePath().normalize().toString());
        when(edgeProperties.getApp()).thenReturn(app);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("study.dcm");
        row.setFiletype("dicom");
        row.setFilesizebytes((long) body.length);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(FileUploadStatus.EXTERNAL_UPLOAD_PACS);
        row.setRetrycount(0);
        row.setUploadedbydevice("ccu");
        row.setLocalpath(
                "/procedures/"
                        + uploadId
                        + "/dicom/100/others/original/");

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        7),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        FILE_UPLOAD_TRANSFER_PENDING_TEMPLATE)));

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);
        httpRequest.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        FileUploadSinglePutResponse response = service.receiveSingleUpload(uploadId, httpRequest);

        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.TRANSFER_PENDING.asDb());
        assertThat(response.getMessage())
                .isEqualTo(FileUploadConstants.MSG_SUCCESS_SINGLE_STORED_PACS_TRANSFER);
    }

    @Test
    void receiveSingleUpload_completedStatus_returns409() {
        String uploadId = "b2c3d4e5-f6a7-8901-bcde-f12345678901";
        byte[] body = "x".getBytes(StandardCharsets.UTF_8);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("done.bin");
        row.setFiletype("log");
        row.setFilesizebytes((long) body.length);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.COMPLETED.asDb());
        row.setExternaluploadrequired(1);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);

        assertThatThrownBy(() -> service.receiveSingleUpload(uploadId, httpRequest))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS);
                        });

        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void receiveSingleUpload_terminalStatuses_return409_withoutFailureEvent() {
        for (FileUploadStatus terminal :
                new FileUploadStatus[] {
                    FileUploadStatus.TRANSFER_PENDING,
                    FileUploadStatus.LOCAL_ONLY,
                    FileUploadStatus.FAILED,
                    FileUploadStatus.TRANSFER_INPROGRESS
                }) {
            String uploadId = UUID.randomUUID().toString();
            byte[] body = "x".getBytes(StandardCharsets.UTF_8);

            FileUpload row = new FileUpload();
            row.setUploadid(uploadId);
            row.setFilename("term.bin");
            row.setFiletype("log");
            row.setFilesizebytes((long) body.length);
            row.setContentHash("");
            row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
            row.setStatus(terminal.asDb());
            row.setExternaluploadrequired(1);
            row.setUploadedbydevice("tablet");
            row.setLocalpath(localPathFor(uploadId));

            when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

            MockHttpServletRequest httpRequest = new MockHttpServletRequest();
            httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
            httpRequest.setContent(body);

            assertThatThrownBy(() -> service.receiveSingleUpload(uploadId, httpRequest))
                    .as("status=%s", terminal.asDb())
                    .satisfies(
                            ex -> {
                                BaseException be = (BaseException) ex;
                                assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                                assertThat(be.getErrorCode())
                                        .isEqualTo(
                                                FileUploadConstants.ERROR_CODE_FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS);
                            });
        }

        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void receive_single_contentLengthHeaderMismatch_failsFast() {
        String uploadId = "f1e2d3c4-b5a6-7890-abcd-ef1234567890";

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("small.bin");
        row.setFiletype("log");
        row.setFilesizebytes(500L);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest httpRequest =
                new MockHttpServletRequest() {
                    @Override
                    public long getContentLengthLong() {
                        return 100L;
                    }
                };
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(new byte[] {1, 2, 3});

        assertThatThrownBy(() -> service.receiveSingleUpload(uploadId, httpRequest))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                            assertThat(be.getErrorCode()).isEqualTo(FileUploadConstants.ERROR_CODE_SIZE_MISMATCH);
                            assertThat(be.isRetry()).isFalse();
                            assertThat(be.getUploadStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
                        });

        verify(eventPublisher)
                .publishEvent(
                        argThat(
                                (Object evt) ->
                                        evt instanceof FileUploadTerminalBusinessFailedEvent te
                                                && uploadId.equals(te.uploadId())
                                                && FileUploadConstants.ERROR_CODE_SIZE_MISMATCH.equals(
                                                        te.errorCode())
                                                && te.phase() == FileUploadFailurePhase.SINGLE_RECEIVE));
        verify(eventPublisher, never()).publishEvent(any(FileUploadReceiveFailedEvent.class));
    }

    @Test
    void receiveSingleUpload_sizeMismatch_publishesTerminalEvent() {
        String uploadId = "a1b2c3d4-e5f6-7890-abcd-ef1234567890";
        byte[] body = "ab".getBytes(StandardCharsets.UTF_8);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("nope.bin");
        row.setFiletype("image");
        row.setFilesizebytes(500L);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);
        httpRequest.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        assertThatThrownBy(() -> service.receiveSingleUpload(uploadId, httpRequest))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.isRetry()).isFalse();
                            assertThat(be.getUploadStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
                        });

        verify(eventPublisher)
                .publishEvent(
                        argThat(
                                (Object evt) ->
                                        evt instanceof FileUploadTerminalBusinessFailedEvent te
                                                && uploadId.equals(te.uploadId())
                                                && FileUploadConstants.ERROR_CODE_SIZE_MISMATCH.equals(
                                                        te.errorCode())
                                                && te.phase() == FileUploadFailurePhase.SINGLE_RECEIVE));
        verify(eventPublisher, never()).publishEvent(any(FileUploadReceiveFailedEvent.class));
    }

    @Test
    void receiveSingleUpload_sizeMismatch_cleansUpPartFile(@TempDir Path uploadsRoot) {
        String uploadId = "size-mismatch-cleanup-1";
        byte[] body = "ab".getBytes(StandardCharsets.UTF_8);

        EdgeProperties.App app = new EdgeProperties.App();
        app.setUploadsPath(uploadsRoot.toAbsolutePath().normalize().toString());
        when(edgeProperties.getApp()).thenReturn(app);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("nope.bin");
        row.setFiletype("image");
        row.setFilesizebytes(500L);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest httpRequest =
                new MockHttpServletRequest() {
                    @Override
                    public long getContentLengthLong() {
                        return -1L;
                    }
                };
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);
        httpRequest.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        assertThatThrownBy(() -> service.receiveSingleUpload(uploadId, httpRequest)).isInstanceOf(BaseException.class);

        Path receiveDir =
                FileUploadStorageSupport.resolveReceiveDirectory(
                        uploadsRoot.toAbsolutePath().normalize(),
                        row.getUploadedbydevice(),
                        row.getLocalpath());
        assertThat(Files.exists(receiveDir.resolve("nope.bin.part"))).isFalse();
        assertThat(Files.exists(receiveDir.resolve("nope.bin"))).isFalse();
    }

    @Test
    void receiveSingleUpload_unknownUploadId_returns404_noFailureEvent() {
        String uploadId = "11111111-2222-3333-4444-555555555555";

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.empty());

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(new byte[0]);

        assertThatThrownBy(() -> service.receiveSingleUpload(uploadId, httpRequest))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                            assertThat(be.getErrorCode()).isEqualTo(FileUploadConstants.ERROR_CODE_UPLOAD_NOT_FOUND);
                        });

        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void receiveSingleUpload_nonSingleStrategy_returns400_publishesFailureEvent() {
        String uploadId = "22222222-3333-4444-5555-666666666666";
        byte[] body = "ab".getBytes(StandardCharsets.UTF_8);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("clip.mp4");
        row.setFiletype("video");
        row.setFilesizebytes((long) body.length);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.CHUNKED.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);

        assertThatThrownBy(() -> service.receiveSingleUpload(uploadId, httpRequest)).isInstanceOf(BaseException.class);

        verify(eventPublisher)
                .publishEvent(
                        argThat(
                                (Object evt) ->
                                        evt instanceof FileUploadReceiveFailedEvent fe
                                                && uploadId.equals(fe.uploadId())
                                                && FileUploadConstants.ERROR_CODE_STRATEGY_NOT_SINGLE.equals(
                                                        fe.errorCode())));
    }

    @Test
    void receiveSingleUpload_hashMismatch_returns409_publishesTerminalEvent(@TempDir Path uploadsRoot) {
        String uploadId = "33333333-4444-5555-6666-777777777777";
        byte[] body = "payload-bytes".getBytes(StandardCharsets.UTF_8);
        String wrongHash =
                "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff";

        assertThat(sha256Hex(body)).isNotEqualToIgnoringCase(wrongHash);

        EdgeProperties.App app = new EdgeProperties.App();
        app.setUploadsPath(uploadsRoot.toAbsolutePath().normalize().toString());
        when(edgeProperties.getApp()).thenReturn(app);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("file.bin");
        row.setFiletype("log");
        row.setFilesizebytes((long) body.length);
        row.setContentHash(wrongHash);
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);

        assertThatThrownBy(() -> service.receiveSingleUpload(uploadId, httpRequest))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(be.getErrorCode()).isEqualTo(FileUploadConstants.ERROR_CODE_HASH_MISMATCH);
                            assertThat(be.isRetry()).isFalse();
                            assertThat(be.getUploadStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
                        });

        verify(eventPublisher)
                .publishEvent(
                        argThat(
                                (Object evt) ->
                                        evt instanceof FileUploadTerminalBusinessFailedEvent te
                                                && uploadId.equals(te.uploadId())
                                                && FileUploadConstants.ERROR_CODE_HASH_MISMATCH.equals(
                                                        te.errorCode())
                                                && te.phase() == FileUploadFailurePhase.SINGLE_RECEIVE));
        verify(eventPublisher, never()).publishEvent(any(FileUploadReceiveFailedEvent.class));
    }

    @Test
    void receiveSingleUpload_afterTerminalFailure_returnsNotEligible() {
        String uploadId = "44444444-5555-6666-7777-888888888888";
        byte[] body = "ab".getBytes(StandardCharsets.UTF_8);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("clip.mp4");
        row.setFiletype("video");
        row.setFilesizebytes((long) body.length);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.FAILED.asDb());
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);

        assertThatThrownBy(() -> service.receiveSingleUpload(uploadId, httpRequest))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS);
                        });

        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void receiveSingleUpload_fileNameMismatch_failsBeforeHash(@TempDir Path uploadsRoot) {
        String uploadId = "filename-mismatch-single-1";
        byte[] body = "hello".getBytes(StandardCharsets.UTF_8);

        EdgeProperties.App app = new EdgeProperties.App();
        app.setUploadsPath(uploadsRoot.toAbsolutePath().normalize().toString());
        when(edgeProperties.getApp()).thenReturn(app);

        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("nested/clip.jpg");
        row.setFiletype("image");
        row.setFilesizebytes((long) body.length);
        row.setContentHash("sha256:" + sha256Hex(body));
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setExternaluploadrequired(1);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        httpRequest.setContent(body);
        httpRequest.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        assertThatThrownBy(() -> service.receiveSingleUpload(uploadId, httpRequest))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_FILE_NAME_MISMATCH);
                            assertThat(be.isRetry()).isFalse();
                            assertThat(be.getUploadStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
                        });

        verify(fileUploadRepository, never()).save(any());
        verify(eventPublisher)
                .publishEvent(
                        argThat(
                                (Object evt) ->
                                        evt instanceof FileUploadTerminalBusinessFailedEvent te
                                                && FileUploadConstants.ERROR_CODE_FILE_NAME_MISMATCH.equals(
                                                        te.errorCode())
                                                && te.phase() == FileUploadFailurePhase.SINGLE_RECEIVE));
        verify(eventPublisher, never()).publishEvent(any(FileUploadReceiveFailedEvent.class));
    }
}
