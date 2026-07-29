package com.snnsportmed.edgeapp.service.impl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.response.FileUploadCompleteResponse;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.exception.FileUploadChunksMissingException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.service.UploadInFlightRegistry;
import com.snnsportmed.edgeapp.upload.FileUploadTerminalBusinessFailedEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;

@ExtendWith(MockitoExtension.class)
class FileUploadCompleteServiceImplTest {

    private static final String AUDIT_TRANSFER_TEMPLATE =
            "File upload completed locally and awaiting transfer for file: {filename} size {filesize} uploadid {uploadid} hash_verified {hash_verified}";

    private static final String AUDIT_LOCAL_ONLY_TEMPLATE =
            "File upload stored locally only (no cloud transfer): {filename} size {filesize} uploadid {uploadid} hash_verified {hash_verified}";

    @Mock
    private EdgeProperties edgeProperties;

    @Mock
    private FileUploadRepository fileUploadRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private FileUploadReceiveFailurePersistence fileUploadReceiveFailurePersistence;

    @Mock
    private EventTypeIdResolver eventTypeIdResolver;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private FileUploadCompleteServiceImpl service;

    @BeforeEach
    void setUpService() {
        UploadInFlightRegistry uploadInFlightRegistry = new UploadInFlightRegistry();
        service =
                new FileUploadCompleteServiceImpl(
                        edgeProperties,
                        fileUploadRepository,
                        auditLogService,
                        eventTypeIdResolver,
                        spy(new FileUploadSuccessAuditFailureSupport(fileUploadReceiveFailurePersistence)),
                        eventPublisher,
                        uploadInFlightRegistry);
    }

    private static String localPathFor(String uploadId) {
        return "/procedures/" + uploadId + "/public/100/test-key/videos/original/";
    }

    private static String sha256Hex(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    private void stubUploadsRoot(Path uploadsRoot) {
        EdgeProperties.App app = new EdgeProperties.App();
        app.setUploadsPath(uploadsRoot.toAbsolutePath().normalize().toString());
        when(edgeProperties.getApp()).thenReturn(app);
    }

    private FileUpload chunkedRow(String uploadId, int totalChunks, long fileSize, String contentHash, int external) {
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("procedure_video.mp4");
        row.setFiletype("video");
        row.setFilesizebytes(fileSize);
        row.setContentHash(contentHash);
        row.setUploadstrategy(FileUploadStrategy.CHUNKED.name());
        row.setStatus(FileUploadStatus.RECEIVED.asDb());
        row.setTotalchunks(totalChunks);
        row.setReceivedchunks(totalChunks);
        row.setExternaluploadrequired(external);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPathFor(uploadId));
        return row;
    }

    private Path receiveDir(Path uploadsRoot, FileUpload row) {
        return FileUploadStorageSupport.resolveReceiveDirectory(
                uploadsRoot.toAbsolutePath().normalize(), row.getUploadedbydevice(), row.getLocalpath());
    }

    private void writeChunks(Path receiveDir, int totalChunks, byte[] chunkPayload) throws Exception {
        Files.createDirectories(receiveDir);
        for (int n = 1; n <= totalChunks; n++) {
            Files.write(receiveDir.resolve("chunk_" + n), chunkPayload);
        }
    }

    @Test
    void completeUpload_assemblesFileAndSetsTransferPending(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "complete-happy-1";
        byte[] chunk = "abcd".getBytes(StandardCharsets.UTF_8);
        int totalChunks = 2;
        long fileSize = chunk.length * (long) totalChunks;
        FileUpload row = chunkedRow(uploadId, totalChunks, fileSize, "", FileUploadStatus.EXTERNAL_UPLOAD_CLOUD);

        stubUploadsRoot(uploadsRoot);
        Path dir = receiveDir(uploadsRoot, row);
        writeChunks(dir, totalChunks, chunk);

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(), 7),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        AUDIT_TRANSFER_TEMPLATE)));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);

        FileUploadCompleteResponse response = service.completeUpload(uploadId, request);

        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.TRANSFER_PENDING.asDb());
        assertThat(response.getFileSizeBytes()).isEqualTo(fileSize);
        assertThat(response.getTotalChunksAssembled()).isEqualTo(totalChunks);
        assertThat(response.isHashVerified()).isFalse();
        assertThat(Files.readAllBytes(dir.resolve("procedure_video.mp4"))).isEqualTo("abcdabcd".getBytes(StandardCharsets.UTF_8));
        assertThat(Files.exists(dir.resolve("chunk_1"))).isFalse();
        assertThat(Files.exists(dir.resolve("chunk_2"))).isFalse();
        verify(auditLogService).logAuditEvent(any());
    }

    @Test
    void completeUpload_auditFailure_returns200KeepsFinalFileAndChunksRemoved(@TempDir Path uploadsRoot)
            throws Exception {
        String uploadId = "complete-audit-fail-1";
        byte[] chunk = "abcd".getBytes(StandardCharsets.UTF_8);
        int totalChunks = 2;
        long fileSize = chunk.length * (long) totalChunks;
        FileUpload row = chunkedRow(uploadId, totalChunks, fileSize, "", FileUploadStatus.EXTERNAL_UPLOAD_CLOUD);

        stubUploadsRoot(uploadsRoot);
        Path dir = receiveDir(uploadsRoot, row);
        writeChunks(dir, totalChunks, chunk);

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(), 7),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        AUDIT_TRANSFER_TEMPLATE)));
        doThrow(new DataIntegrityViolationException("audit db down"))
                .when(auditLogService)
                .logAuditEvent(any());

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadCompleteResponse response = service.completeUpload(uploadId, request);

        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.TRANSFER_PENDING.asDb());
        assertThat(Files.isRegularFile(dir.resolve("procedure_video.mp4"))).isTrue();
        assertThat(Files.exists(dir.resolve("chunk_1"))).isFalse();
        verify(fileUploadReceiveFailurePersistence)
                .persistStoredSuccessAuditFailure(
                        eq(uploadId), eq(row.getFilename()), eq(fileSize), any(), any());
    }

    @Test
    void completeUpload_sweepsExtraChunkBeyondTotal(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "complete-extra-chunk";
        byte[] chunk = "x".getBytes(StandardCharsets.UTF_8);
        FileUpload row = chunkedRow(uploadId, 1, chunk.length, "", FileUploadStatus.EXTERNAL_UPLOAD_CLOUD);

        stubUploadsRoot(uploadsRoot);
        Path dir = receiveDir(uploadsRoot, row);
        writeChunks(dir, 1, chunk);
        Files.writeString(dir.resolve("chunk_6"), "orphan");

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(), 7),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        AUDIT_TRANSFER_TEMPLATE)));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        service.completeUpload(uploadId, request);

        assertThat(Files.exists(dir.resolve("chunk_1"))).isFalse();
        assertThat(Files.exists(dir.resolve("chunk_6"))).isFalse();
        assertThat(Files.isRegularFile(dir.resolve("procedure_video.mp4"))).isTrue();
    }

    @Test
    void completeUpload_localOnly_logsLocalOnlyAudit(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "complete-local-1";
        byte[] chunk = "x".getBytes(StandardCharsets.UTF_8);
        FileUpload row = chunkedRow(uploadId, 1, 1L, "", FileUploadStatus.EXTERNAL_UPLOAD_LOCAL_ONLY);

        stubUploadsRoot(uploadsRoot);
        writeChunks(receiveDir(uploadsRoot, row), 1, chunk);

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_LOCAL_ONLY.code(), 18),
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_LOCAL_ONLY.code(), AUDIT_LOCAL_ONLY_TEMPLATE)));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadCompleteResponse response = service.completeUpload(uploadId, request);

        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.LOCAL_ONLY.asDb());
        verify(auditLogService).logAuditEvent(any());
    }

    @Test
    void completeUpload_chunksMissing_downgradesToReceivingAndThrows(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "complete-missing-1";
        FileUpload row = chunkedRow(uploadId, 3, 30L, "", 1);

        stubUploadsRoot(uploadsRoot);
        Path dir = receiveDir(uploadsRoot, row);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("chunk_1"), "aaa");
        Files.writeString(dir.resolve("chunk_3"), "ccc");

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        assertThatThrownBy(() -> service.completeUpload(uploadId, request))
                .isInstanceOf(FileUploadChunksMissingException.class)
                .satisfies(
                        ex -> {
                            FileUploadChunksMissingException missing = (FileUploadChunksMissingException) ex;
                            assertThat(missing.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                            assertThat(missing.getMissingChunks()).containsExactly(2);
                            assertThat(missing.getChunksReceived()).isEqualTo(2);
                            assertThat(missing.getTotalChunks()).isEqualTo(3);
                            assertThat(missing.getMessage())
                                    .isEqualTo(FileUploadConstants.messageChunksMissingRepairMode(1));
                        });

        assertThat(row.getStatus()).isEqualTo(FileUploadStatus.RECEIVING.asDb());
        assertThat(row.getReceivedchunks()).isEqualTo(2);
        verify(fileUploadRepository).save(row);
        verify(auditLogService, never()).logAuditEvent(any());
    }

    @Test
    void completeUpload_whileReceiving_chunksMissing_returnsChunksMissing409(@TempDir Path uploadsRoot)
            throws Exception {
        String uploadId = "complete-receiving-missing-1";
        FileUpload row = chunkedRow(uploadId, 3, 30L, "", 1);
        row.setStatus(FileUploadStatus.RECEIVING.asDb());
        row.setReceivedchunks(2);

        stubUploadsRoot(uploadsRoot);
        Path dir = receiveDir(uploadsRoot, row);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("chunk_1"), "aaa");
        Files.writeString(dir.resolve("chunk_3"), "ccc");

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        assertThatThrownBy(() -> service.completeUpload(uploadId, request))
                .isInstanceOf(FileUploadChunksMissingException.class)
                .satisfies(
                        ex -> {
                            FileUploadChunksMissingException missing = (FileUploadChunksMissingException) ex;
                            assertThat(missing.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(missing.getMissingChunks()).containsExactly(2);
                            assertThat(missing.getChunksReceived()).isEqualTo(2);
                            assertThat(missing.getTotalChunks()).isEqualTo(3);
                        });

        assertThat(row.getStatus()).isEqualTo(FileUploadStatus.RECEIVING.asDb());
        assertThat(row.getReceivedchunks()).isEqualTo(2);
        verify(fileUploadRepository).save(row);
        verify(auditLogService, never()).logAuditEvent(any());
    }

    @Test
    void completeUpload_whileReceiving_allChunksOnDisk_succeeds(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "complete-receiving-ready-1";
        byte[] chunk = "ab".getBytes(StandardCharsets.UTF_8);
        int totalChunks = 2;
        long fileSize = chunk.length * (long) totalChunks;
        FileUpload row = chunkedRow(uploadId, totalChunks, fileSize, "", FileUploadStatus.EXTERNAL_UPLOAD_CLOUD);
        row.setStatus(FileUploadStatus.RECEIVING.asDb());
        row.setReceivedchunks(1);

        stubUploadsRoot(uploadsRoot);
        writeChunks(receiveDir(uploadsRoot, row), totalChunks, chunk);

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(), 7),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        AUDIT_TRANSFER_TEMPLATE)));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadCompleteResponse response = service.completeUpload(uploadId, request);

        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.TRANSFER_PENDING.asDb());
        assertThat(response.getTotalChunksAssembled()).isEqualTo(totalChunks);
    }

    @Test
    void completeUpload_whileInitiated_returnsCompleteRequiresReceived() {
        String uploadId = "complete-initiated-1";
        FileUpload row = chunkedRow(uploadId, 3, 30L, "", 1);
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setReceivedchunks(0);

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        assertThatThrownBy(() -> service.completeUpload(uploadId, request))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_COMPLETE_REQUIRES_RECEIVED);
                            assertThat(be.getMessage())
                                    .isEqualTo(
                                            FileUploadConstants.messageCompleteRequiresReceived(
                                                    FileUploadStatus.INITIATED.asDb()));
                        });

        verify(fileUploadRepository, never()).save(any());
        verify(auditLogService, never()).logAuditEvent(any());
    }

    @Test
    void completeUpload_hashMismatch_deletesAssembledFile(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "complete-hash-1";
        byte[] chunk = "data".getBytes(StandardCharsets.UTF_8);
        String wrongHash = "sha256:" + "a".repeat(64);
        FileUpload row = chunkedRow(uploadId, 1, chunk.length, wrongHash, 1);

        stubUploadsRoot(uploadsRoot);
        Path dir = receiveDir(uploadsRoot, row);
        writeChunks(dir, 1, chunk);

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        assertThatThrownBy(() -> service.completeUpload(uploadId, request))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(be.getErrorCode()).isEqualTo(FileUploadConstants.ERROR_CODE_HASH_MISMATCH);
                            assertThat(be.isRetry()).isFalse();
                            assertThat(be.getUploadStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
                        });

        ArgumentCaptor<FileUploadTerminalBusinessFailedEvent> eventCaptor =
                ArgumentCaptor.forClass(FileUploadTerminalBusinessFailedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().errorCode())
                .isEqualTo(FileUploadConstants.ERROR_CODE_HASH_MISMATCH);
        assertThat(eventCaptor.getValue().phase()).isEqualTo(com.snnsportmed.edgeapp.enums.FileUploadFailurePhase.COMPLETE);

        assertThat(Files.exists(dir.resolve("procedure_video.mp4"))).isFalse();
        assertThat(row.getStatus()).isEqualTo(FileUploadStatus.RECEIVED.asDb());
    }

    @Test
    void completeUpload_idempotentWhenTransferPending(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "complete-idem-1";
        byte[] body = "assembled".getBytes(StandardCharsets.UTF_8);
        FileUpload row = chunkedRow(uploadId, 1, body.length, "", 1);
        row.setStatus(FileUploadStatus.TRANSFER_PENDING.asDb());

        stubUploadsRoot(uploadsRoot);
        Path dir = receiveDir(uploadsRoot, row);
        Files.createDirectories(dir);
        Files.write(dir.resolve("procedure_video.mp4"), body);

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadCompleteResponse response = service.completeUpload(uploadId, request);

        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.TRANSFER_PENDING.asDb());
        verify(fileUploadRepository, never()).save(any());
        verify(auditLogService, never()).logAuditEvent(any());
    }

    @Test
    void completeUpload_strategyNotChunked_returns400() {
        String uploadId = "complete-single-1";
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name());
        row.setStatus(FileUploadStatus.RECEIVED.asDb());

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        assertThatThrownBy(() -> service.completeUpload(uploadId, request))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                            assertThat(be.getErrorCode()).isEqualTo(FileUploadConstants.ERROR_CODE_STRATEGY_NOT_CHUNKED);
                        });
    }

    @Test
    void completeUpload_verifiesHashWhenProvided(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "complete-hash-ok";
        byte[] chunk = "good".getBytes(StandardCharsets.UTF_8);
        String hash = "sha256:" + sha256Hex(chunk);
        FileUpload row = chunkedRow(uploadId, 1, chunk.length, hash, 1);

        stubUploadsRoot(uploadsRoot);
        writeChunks(receiveDir(uploadsRoot, row), 1, chunk);

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(), 7),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(),
                                        AUDIT_TRANSFER_TEMPLATE)));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadCompleteResponse response = service.completeUpload(uploadId, request);

        assertThat(response.isHashVerified()).isTrue();
    }

    @Test
    void completeUpload_fileNameMismatch_failsBeforeHash(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "complete-filename-mismatch-1";
        byte[] chunk = "abcd".getBytes(StandardCharsets.UTF_8);
        FileUpload row = chunkedRow(uploadId, 1, chunk.length, "", 1);
        row.setFilename("nested/procedure_video.mp4");

        stubUploadsRoot(uploadsRoot);
        writeChunks(receiveDir(uploadsRoot, row), 1, chunk);

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        assertThatThrownBy(() -> service.completeUpload(uploadId, request))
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

        verify(eventPublisher).publishEvent(any(FileUploadTerminalBusinessFailedEvent.class));
        assertThat(row.getStatus()).isEqualTo(FileUploadStatus.RECEIVED.asDb());
        verify(fileUploadRepository, never()).save(any());
        verify(auditLogService, never()).logAuditEvent(any());
    }

    @Test
    void completeUpload_sizeMismatch_publishesTerminalEvent(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = "complete-size-mismatch-1";
        byte[] chunk = "tiny".getBytes(StandardCharsets.UTF_8);
        FileUpload row = chunkedRow(uploadId, 1, 999L, "", 1);

        stubUploadsRoot(uploadsRoot);
        writeChunks(receiveDir(uploadsRoot, row), 1, chunk);

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        assertThatThrownBy(() -> service.completeUpload(uploadId, request))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                            assertThat(be.getErrorCode()).isEqualTo(FileUploadConstants.ERROR_CODE_SIZE_MISMATCH);
                            assertThat(be.isRetry()).isFalse();
                            assertThat(be.getUploadStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
                        });

        verify(eventPublisher).publishEvent(any(FileUploadTerminalBusinessFailedEvent.class));
    }

    @Test
    void completeUpload_invalidTotalChunks_publishesTerminalEvent() {
        String uploadId = "complete-invalid-total-1";
        FileUpload row = chunkedRow(uploadId, 0, 10L, "", 1);
        row.setTotalchunks(0);

        when(fileUploadRepository.findByUploadidForUpdate(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        assertThatThrownBy(() -> service.completeUpload(uploadId, request))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_INVALID_TOTAL_CHUNKS);
                            assertThat(be.isRetry()).isFalse();
                            assertThat(be.getUploadStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
                        });

        verify(eventPublisher).publishEvent(any(FileUploadTerminalBusinessFailedEvent.class));
        verify(fileUploadRepository, never()).save(any());
    }
}
