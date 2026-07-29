package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.response.FileUploadChunkReceivedResponse;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.service.FileUploadChunkMetadataService;
import com.snnsportmed.edgeapp.service.UploadInFlightRegistry;
import com.snnsportmed.edgeapp.upload.FileUploadReceiveFailedEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;

@ExtendWith(MockitoExtension.class)
class FileUploadReceiveChunkServiceImplTest {

    private static final long TEST_CHUNK_SIZE_BYTES = 100L;

    private static final String CHUNK_RECEIVED_TEMPLATE =
            "File upload chunk received for filename {filename}, chunk# {chunknumber}, totalchunksexpected"
                    + " {totalchunksexpected}, uploadid {uploadid}";
    private static final String ALL_CHUNKS_TEMPLATE =
            "File upload all chunks received for filename {filename}, totalchunksreceived {totalchunksreceived},"
                    + " totalchunksexpected {totalchunksexpected}, lastchunk# {chunknumber}, uploadid {uploadid}";

    @Mock
    private EdgeProperties edgeProperties;

    @Mock
    private FileUploadRepository fileUploadRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private EventTypeIdResolver eventTypeIdResolver;

    @Mock
    private FileUploadReceiveFailurePersistence fileUploadReceiveFailurePersistence;

    @Mock
    private FileUploadChunkMetadataService fileUploadChunkMetadataService;

    private UploadInFlightRegistry uploadInFlightRegistry;

    private FileUploadReceiveChunkServiceImpl service;

    @BeforeEach
    void setUpService() {
        uploadInFlightRegistry = new UploadInFlightRegistry();
        service =
                new FileUploadReceiveChunkServiceImpl(
                        edgeProperties,
                        fileUploadRepository,
                        auditLogService,
                        eventTypeIdResolver,
                        fileUploadReceiveFailurePersistence,
                        spy(new FileUploadSuccessAuditFailureSupport(fileUploadReceiveFailurePersistence)),
                        fileUploadChunkMetadataService,
                        uploadInFlightRegistry);
    }

    @Test
    void receive_chunk_contentLengthHeaderMismatch_failsFast(@TempDir Path uploadsRoot) {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 10, 1000L);
        stubEdge(uploadsRoot);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req =
                new MockHttpServletRequest() {
                    @Override
                    public long getContentLengthLong() {
                        return 99;
                    }
                };
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(new byte[100]);
        req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        assertThatThrownBy(() -> service.receiveChunk(uploadId, 1, req))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                            assertThat(be.getErrorCode()).isEqualTo(FileUploadConstants.ERROR_CODE_SIZE_MISMATCH);
                        });

        verify(fileUploadReceiveFailurePersistence).persist(any(FileUploadReceiveFailedEvent.class));
        verify(fileUploadChunkMetadataService, never()).afterChunkStored(any(), any(), any(Boolean.class));
        Path chunkFile = chunkFilePath(uploadsRoot, row, "chunk_1");
        assertThat(Files.exists(chunkFile)).isFalse();
    }

    @Test
    void receive_chunk_streamLargerThanExpected_failsAfterCap(@TempDir Path uploadsRoot) {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 3, 250L);
        stubEdge(uploadsRoot);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req =
                new MockHttpServletRequest() {
                    @Override
                    public long getContentLengthLong() {
                        return -1;
                    }
                };
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(new byte[80]);
        req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        assertThatThrownBy(() -> service.receiveChunk(uploadId, 3, req))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                            assertThat(be.getErrorCode()).isEqualTo(FileUploadConstants.ERROR_CODE_SIZE_MISMATCH);
                        });

        verify(fileUploadReceiveFailurePersistence).persist(any(FileUploadReceiveFailedEvent.class));
        verify(fileUploadChunkMetadataService, never()).afterChunkStored(any(), any(), any(Boolean.class));
        assertThat(Files.exists(chunkFilePath(uploadsRoot, row, "chunk_3"))).isFalse();
    }

    @Test
    void receive_chunk_lastChunkSmallerThanChunkSize_succeeds(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 2, 150L);
        stubEdge(uploadsRoot);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadChunkMetadataService.afterChunkStored(uploadId, chunkFilePath(uploadsRoot, row, "chunk_2").getParent(), false))
                .thenAnswer(
                        inv -> {
                            row.setReceivedchunks(2);
                            row.setStatus(FileUploadStatus.RECEIVED.asDb());
                            return row;
                        });
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_CHUNK_RECEIVED.code(),
                                        17,
                                        AuditEventTypeCode.FILE_UPLOAD_ALL_CHUNKS_RECEIVED.code(),
                                        18),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_CHUNK_RECEIVED.code(),
                                        CHUNK_RECEIVED_TEMPLATE,
                                        AuditEventTypeCode.FILE_UPLOAD_ALL_CHUNKS_RECEIVED.code(),
                                        ALL_CHUNKS_TEMPLATE)));

        byte[] body = "x".repeat(50).getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(body);
        req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        FileUploadChunkReceivedResponse resp = service.receiveChunk(uploadId, 2, req);

        assertThat(resp.getChunkNumber()).isEqualTo(2);
        assertThat(resp.getChunksReceived()).isEqualTo(2);
        assertThat(resp.getTotalChunks()).isEqualTo(2);
        assertThat(resp.getStatus()).isEqualTo("received");

        Path chunkFile = chunkFilePath(uploadsRoot, row, "chunk_2");
        assertThat(Files.readAllBytes(chunkFile)).isEqualTo(body);

        verify(fileUploadChunkMetadataService)
                .afterChunkStored(
                        uploadId,
                        chunkFilePath(uploadsRoot, row, "chunk_2").getParent(),
                        false);
        verify(auditLogService).logAuditEvent(any());
        verify(fileUploadReceiveFailurePersistence, never()).persist(any());
    }

    @Test
    void receive_chunk_invalidChunkNumber_persistsFailure(@TempDir Path uploadsRoot) {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 50, 5000L);
        stubEdge(uploadsRoot);
        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(new byte[100]);
        req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        assertThatThrownBy(() -> service.receiveChunk(uploadId, 55, req))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_INVALID_CHUNK_NUMBER);
                        });

        verify(fileUploadReceiveFailurePersistence).persist(any(FileUploadReceiveFailedEvent.class));
        verify(fileUploadChunkMetadataService, never()).afterChunkStored(any(), any(), any(Boolean.class));
    }

    @Test
    void receive_chunk_rewrite_skipsIncrement(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 2, 150L);
        row.setReceivedchunks(1);
        row.setStatus(FileUploadStatus.RECEIVING.asDb());
        stubEdge(uploadsRoot);

        byte[] firstChunk = "a".repeat(100).getBytes(StandardCharsets.UTF_8);
        Path receiveDir = chunkFilePath(uploadsRoot, row, "chunk_1").getParent();
        Files.createDirectories(receiveDir);
        Files.write(chunkFilePath(uploadsRoot, row, "chunk_1"), firstChunk);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadChunkMetadataService.afterChunkStored(any(), any(), eq(true)))
                .thenReturn(row);
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_CHUNK_RECEIVED.code(), 12),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_CHUNK_RECEIVED.code(),
                                        CHUNK_RECEIVED_TEMPLATE)));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(firstChunk);
        req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        service.receiveChunk(uploadId, 1, req);

        verify(fileUploadChunkMetadataService).afterChunkStored(any(), any(), eq(true));
    }

    @Test
    void receive_chunk_midUploadAuditFailure_returns200AndKeepsChunk(@TempDir Path uploadsRoot) {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 10, 1000L);
        stubEdge(uploadsRoot);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadChunkMetadataService.afterChunkStored(
                        uploadId, chunkFilePath(uploadsRoot, row, "chunk_1").getParent(), false))
                .thenAnswer(
                        inv -> {
                            row.setReceivedchunks(1);
                            row.setStatus(FileUploadStatus.RECEIVING.asDb());
                            return row;
                        });
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_CHUNK_RECEIVED.code(), 12),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_CHUNK_RECEIVED.code(),
                                        CHUNK_RECEIVED_TEMPLATE)));
        doThrow(new DataIntegrityViolationException("FK constraint fails"))
                .when(auditLogService)
                .logAuditEvent(any());

        byte[] body = "x".repeat(100).getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(body);
        req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        FileUploadChunkReceivedResponse response = service.receiveChunk(uploadId, 1, req);

        assertThat(response.getChunksReceived()).isEqualTo(1);
        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.RECEIVING.asDb());
        Path chunkFile = chunkFilePath(uploadsRoot, row, "chunk_1");
        assertThat(Files.exists(chunkFile)).isTrue();
        verify(fileUploadReceiveFailurePersistence)
                .persistChunkSuccessAuditFailure(
                        eq(uploadId), eq(1), eq(row.getFilename()), any(), any());
        verify(fileUploadReceiveFailurePersistence, never()).persist(any());
    }

    @Test
    void receive_chunk_lastChunkAuditFailure_returns200AndKeepsChunk(@TempDir Path uploadsRoot) {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 2, 150L);
        stubEdge(uploadsRoot);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadChunkMetadataService.afterChunkStored(
                        uploadId, chunkFilePath(uploadsRoot, row, "chunk_2").getParent(), false))
                .thenAnswer(
                        inv -> {
                            row.setReceivedchunks(2);
                            row.setStatus(FileUploadStatus.RECEIVED.asDb());
                            return row;
                        });
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_CHUNK_RECEIVED.code(),
                                        12,
                                        AuditEventTypeCode.FILE_UPLOAD_ALL_CHUNKS_RECEIVED.code(),
                                        18),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_CHUNK_RECEIVED.code(),
                                        CHUNK_RECEIVED_TEMPLATE,
                                        AuditEventTypeCode.FILE_UPLOAD_ALL_CHUNKS_RECEIVED.code(),
                                        ALL_CHUNKS_TEMPLATE)));
        doThrow(new DataIntegrityViolationException("FK constraint fails"))
                .when(auditLogService)
                .logAuditEvent(any());

        byte[] body = "x".repeat(50).getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(body);
        req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        FileUploadChunkReceivedResponse response = service.receiveChunk(uploadId, 2, req);

        assertThat(response.getChunksReceived()).isEqualTo(2);
        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.RECEIVED.asDb());
        Path chunkFile = chunkFilePath(uploadsRoot, row, "chunk_2");
        assertThat(Files.exists(chunkFile)).isTrue();
        verify(fileUploadReceiveFailurePersistence)
                .persistChunkSuccessAuditFailure(
                        eq(uploadId), eq(2), eq(row.getFilename()), any(), any());
        verify(fileUploadReceiveFailurePersistence, never()).persist(any());
    }

    @Test
    void receive_chunk_rewrite_lastChunkAuditFailure_returns200AndKeepsChunk(@TempDir Path uploadsRoot)
            throws Exception {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 2, 150L);
        row.setReceivedchunks(2);
        row.setStatus(FileUploadStatus.RECEIVING.asDb());
        stubEdge(uploadsRoot);

        byte[] lastChunk = "x".repeat(50).getBytes(StandardCharsets.UTF_8);
        Path receiveDir = chunkFilePath(uploadsRoot, row, "chunk_2").getParent();
        Files.createDirectories(receiveDir);
        Files.write(chunkFilePath(uploadsRoot, row, "chunk_2"), lastChunk);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadChunkMetadataService.afterChunkStored(any(), any(), eq(true)))
                .thenAnswer(
                        inv -> {
                            row.setStatus(FileUploadStatus.RECEIVED.asDb());
                            return row;
                        });
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_ALL_CHUNKS_RECEIVED.code(), 19),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_ALL_CHUNKS_RECEIVED.code(),
                                        ALL_CHUNKS_TEMPLATE)));
        doThrow(new DataIntegrityViolationException("FK constraint fails"))
                .when(auditLogService)
                .logAuditEvent(any());

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(lastChunk);
        req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        FileUploadChunkReceivedResponse response = service.receiveChunk(uploadId, 2, req);

        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.RECEIVED.asDb());
        verify(fileUploadChunkMetadataService).afterChunkStored(any(), any(), eq(true));
        verify(fileUploadReceiveFailurePersistence)
                .persistChunkSuccessAuditFailure(
                        eq(uploadId), eq(2), eq(row.getFilename()), any(), any());
    }

    @Test
    void receiveChunk_receivedStatus_allowsPutAndReturnsDiskStatus(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 2, 150L);
        row.setStatus(FileUploadStatus.RECEIVED.asDb());
        row.setReceivedchunks(2);
        stubEdge(uploadsRoot);

        byte[] lastChunk = "x".repeat(50).getBytes(StandardCharsets.UTF_8);
        Path receiveDir = chunkFilePath(uploadsRoot, row, "chunk_2").getParent();
        Files.createDirectories(receiveDir);
        Files.writeString(chunkFilePath(uploadsRoot, row, "chunk_1"), "a".repeat(100));
        Files.write(chunkFilePath(uploadsRoot, row, "chunk_2"), lastChunk);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadChunkMetadataService.afterChunkStored(any(), any(), eq(true)))
                .thenAnswer(
                        inv -> {
                            row.setStatus(FileUploadStatus.RECEIVED.asDb());
                            return row;
                        });

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(lastChunk);
        req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        FileUploadChunkReceivedResponse response = service.receiveChunk(uploadId, 2, req);

        assertThat(response.getStatus()).isEqualTo(FileUploadStatus.RECEIVED.asDb());
        verify(fileUploadChunkMetadataService).afterChunkStored(any(), any(), eq(true));
    }

    @Test
    void receiveChunk_completeInProgress_returns409WithRetryTrue() {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 5, 500L);
        row.setStatus(FileUploadStatus.RECEIVING.asDb());

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        Object lock = uploadInFlightRegistry.tryAcquireComplete(uploadId).orElseThrow();
        try {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
            req.setContent(new byte[100]);

            assertThatThrownBy(() -> service.receiveChunk(uploadId, 1, req))
                    .isInstanceOf(BaseException.class)
                    .satisfies(
                            ex -> {
                                BaseException be = (BaseException) ex;
                                assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                                assertThat(be.getErrorCode())
                                        .isEqualTo(FileUploadConstants.ERROR_CODE_UPLOAD_RECEIVE_IN_PROGRESS);
                                assertThat(be.isRetry()).isTrue();
                                assertThat(be.getMessage())
                                        .isEqualTo(FileUploadConstants.messageChunkBlockedByCompleteInProgress());
                            });
        } finally {
            uploadInFlightRegistry.releaseComplete(uploadId, lock);
        }

        verify(fileUploadChunkMetadataService, never()).afterChunkStored(any(), any(), any(Boolean.class));
    }

    @Test
    void receiveChunk_transferPending_returns409WithRetryFalse() {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 2, 150L);
        row.setStatus(FileUploadStatus.TRANSFER_PENDING.asDb());

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(new byte[50]);

        assertThatThrownBy(() -> service.receiveChunk(uploadId, 1, req))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS);
                            assertThat(be.isRetry()).isFalse();
                        });

        verify(fileUploadChunkMetadataService, never()).afterChunkStored(any(), any(), any(Boolean.class));
    }

    @Test
    void receiveChunk_transferInProgress_returns409() {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 2, 150L);
        row.setStatus(FileUploadStatus.TRANSFER_INPROGRESS.asDb());

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(new byte[50]);

        assertThatThrownBy(() -> service.receiveChunk(uploadId, 1, req))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS);
                        });

        verify(fileUploadChunkMetadataService, never()).prepareForChunkReceive(any(), any());
    }

    @Test
    void receiveChunk_terminalStatuses_return409() {
        for (FileUploadStatus terminal :
                new FileUploadStatus[] {
                    FileUploadStatus.TRANSFER_PENDING,
                    FileUploadStatus.LOCAL_ONLY,
                    FileUploadStatus.FAILED,
                    FileUploadStatus.COMPLETED
                }) {
            String uploadId = UUID.randomUUID().toString();
            FileUpload row = chunkedRow(uploadId, 2, 150L);
            row.setStatus(terminal.asDb());

            when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

            MockHttpServletRequest req = new MockHttpServletRequest();
            req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
            req.setContent(new byte[50]);

            assertThatThrownBy(() -> service.receiveChunk(uploadId, 1, req))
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

        verify(fileUploadChunkMetadataService, never()).prepareForChunkReceive(any(), any());
        verify(fileUploadChunkMetadataService, never()).afterChunkStored(any(), any(), any(Boolean.class));
    }

    @Test
    void receive_chunk_rewrite_lastChunkAuditSuccess_returnsReceived(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 2, 150L);
        row.setReceivedchunks(2);
        row.setStatus(FileUploadStatus.RECEIVING.asDb());
        stubEdge(uploadsRoot);

        byte[] lastChunk = "x".repeat(50).getBytes(StandardCharsets.UTF_8);
        Path receiveDir = chunkFilePath(uploadsRoot, row, "chunk_2").getParent();
        Files.createDirectories(receiveDir);
        Files.write(chunkFilePath(uploadsRoot, row, "chunk_2"), lastChunk);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadChunkMetadataService.afterChunkStored(any(), any(), eq(true)))
                .thenAnswer(
                        inv -> {
                            row.setStatus(FileUploadStatus.RECEIVED.asDb());
                            return row;
                        });
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_ALL_CHUNKS_RECEIVED.code(), 19),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_ALL_CHUNKS_RECEIVED.code(),
                                        ALL_CHUNKS_TEMPLATE)));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(lastChunk);
        req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        FileUploadChunkReceivedResponse resp = service.receiveChunk(uploadId, 2, req);

        assertThat(resp.getStatus()).isEqualTo("received");
        assertThat(resp.getChunksReceived()).isEqualTo(2);
        verify(auditLogService).logAuditEvent(any());
        verify(fileUploadReceiveFailurePersistence, never()).persistChunkSuccessAuditFailure(any(), anyInt(), any(), any(), any());
    }

    @Test
    void receive_chunk_rewrite_progressAuditRuns(@TempDir Path uploadsRoot) throws Exception {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, 10, 1000L);
        row.setReceivedchunks(1);
        row.setStatus(FileUploadStatus.RECEIVING.asDb());
        stubEdge(uploadsRoot);

        byte[] firstChunk = "a".repeat(100).getBytes(StandardCharsets.UTF_8);
        Path receiveDir = chunkFilePath(uploadsRoot, row, "chunk_1").getParent();
        Files.createDirectories(receiveDir);
        Files.write(chunkFilePath(uploadsRoot, row, "chunk_1"), firstChunk);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadChunkMetadataService.afterChunkStored(any(), any(), eq(true)))
                .thenAnswer(
                        inv -> {
                            row.setStatus(FileUploadStatus.RECEIVING.asDb());
                            return row;
                        });
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_CHUNK_RECEIVED.code(), 12),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_CHUNK_RECEIVED.code(),
                                        CHUNK_RECEIVED_TEMPLATE)));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");
        req.setContent(firstChunk);
        req.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);

        service.receiveChunk(uploadId, 1, req);

        verify(fileUploadChunkMetadataService).afterChunkStored(any(), any(), eq(true));
        verify(auditLogService).logAuditEvent(any());
        verify(fileUploadReceiveFailurePersistence, never()).persistChunkSuccessAuditFailure(any(), anyInt(), any(), any(), any());
    }

    private void stubEdge(Path uploadsRoot) {
        EdgeProperties.App app = new EdgeProperties.App();
        app.setBasePath(uploadsRoot.resolve("base").toString());
        app.setUploadsPath(uploadsRoot.toAbsolutePath().normalize().toString());
        lenient().when(edgeProperties.getApp()).thenReturn(app);

        EdgeProperties.FileUploadProperties fup = new EdgeProperties.FileUploadProperties();
        fup.setDefaultChunkSizeBytes(TEST_CHUNK_SIZE_BYTES);
        lenient().when(edgeProperties.getFileUploadProperties()).thenReturn(fup);
    }

    private static Path chunkFilePath(Path uploadsRoot, FileUpload row, String chunkName) {
        Path base = uploadsRoot.toAbsolutePath().normalize();
        Path receiveDir = FileUploadStorageSupport.resolveReceiveDirectory(
                base, row.getUploadedbydevice(), row.getLocalpath());
        return receiveDir.resolve(chunkName);
    }

    private static FileUpload chunkedRow(String uploadId, int totalChunks, long fileSizeBytes) {
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("part.bin");
        row.setFiletype("log");
        row.setFilesizebytes(fileSizeBytes);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.CHUNKED.name());
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setTotalchunks(totalChunks);
        row.setReceivedchunks(0);
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath("/procedures/" + uploadId + "/public/100/key/chunk_test/");
        return row;
    }
}
