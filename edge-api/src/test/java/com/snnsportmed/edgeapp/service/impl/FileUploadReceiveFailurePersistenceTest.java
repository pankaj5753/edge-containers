package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadFailurePhase;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.upload.FileUploadReceiveFailedEvent;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FileUploadReceiveFailurePersistenceTest {

    private static final String AUDIT_TEMPLATE =
            "File upload failed with filename {filename}, size {filesize}, uploadid {uploadid}, phase {phase}, error_code {error_code}, error_detail {error_detail}";

    @Mock
    private FileUploadRepository fileUploadRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private EventTypeIdResolver eventTypeIdResolver;

    @InjectMocks
    private FileUploadReceiveFailurePersistence persistence;

    @Test
    void persist_writesAuditWithoutUpdatingStatus() {
        String uploadId = "upload-failure-audit-1";
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setFilename("clip.mp4");

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_FAILED.code(), 8),
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_FAILED.code(), AUDIT_TEMPLATE)));

        persistence.persist(
                new FileUploadReceiveFailedEvent(
                        uploadId,
                        FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                        "size mismatch",
                        "tester",
                        "127.0.0.1",
                        "clip.mp4",
                        100L,
                        FileUploadFailurePhase.CHUNK_RECEIVE));

        verify(fileUploadRepository, never()).save(any());
        verify(auditLogService).logAuditEvent(any(AuditLog.class));
        assertThat(row.getStatus()).isEqualTo(FileUploadStatus.INITIATED.asDb());
    }

    @ParameterizedTest
    @MethodSource("terminalStatuses")
    void persist_skipsAuditForTerminalStatuses(String status) {
        String uploadId = "upload-skip-" + status;
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setStatus(status);
        row.setFilename("clip.mp4");

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        persistence.persist(
                new FileUploadReceiveFailedEvent(
                        uploadId,
                        FileUploadConstants.ERROR_CODE_FILE_STATUS_NOT_ELIGIBLE_TO_PROCESS,
                        "not eligible",
                        "tester",
                        "127.0.0.1",
                        "clip.mp4",
                        100L,
                        FileUploadFailurePhase.CHUNK_RECEIVE));

        verify(auditLogService, never()).logAuditEvent(any());
        verify(fileUploadRepository, never()).save(any());
    }

    @ParameterizedTest
    @MethodSource("terminalStatuses")
    void persistChunkSuccessAuditFailure_skipsAuditForTerminalStatuses(String status) {
        String uploadId = "upload-chunk-audit-skip-" + status;
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setStatus(status);
        row.setFilename("clip.mp4");

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        persistence.persistChunkSuccessAuditFailure(uploadId, 2, "clip.mp4", "tester", "127.0.0.1");

        verify(auditLogService, never()).logAuditEvent(any());
        verify(fileUploadRepository, never()).save(any());
    }

    @Test
    void persistTerminalBusinessFailure_completePhase_setsFailedAndWritesAudit() {
        String uploadId = "upload-complete-terminal-1";
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setStatus(FileUploadStatus.RECEIVED.asDb());
        row.setFilename("clip.mp4");
        row.setFilesizebytes(100L);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_FAILED.code(), 8),
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_FAILED.code(), AUDIT_TEMPLATE)));

        persistence.persistTerminalBusinessFailure(
                new com.snnsportmed.edgeapp.upload.FileUploadTerminalBusinessFailedEvent(
                        uploadId,
                        FileUploadConstants.ERROR_CODE_HASH_MISMATCH,
                        FileUploadConstants.MSG_HASH_MISMATCH,
                        "tester",
                        "127.0.0.1",
                        "clip.mp4",
                        100L,
                        FileUploadFailurePhase.COMPLETE));

        assertThat(row.getStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
        verify(fileUploadRepository).save(row);
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        assertThat(captor.getValue().getMessage()).contains("phase complete");
        assertThat(captor.getValue().getMessage()).contains(FileUploadConstants.ERROR_CODE_HASH_MISMATCH);
    }

    @Test
    void persistTerminalBusinessFailure_singleReceivePhase_setsFailedAndWritesAudit() {
        String uploadId = "upload-single-terminal-1";
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setFilename("clip.mp4");
        row.setFilesizebytes(100L);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        when(fileUploadRepository.save(any(FileUpload.class))).thenAnswer(inv -> inv.getArgument(0));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_FAILED.code(), 8),
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_FAILED.code(), AUDIT_TEMPLATE)));

        persistence.persistTerminalBusinessFailure(
                new com.snnsportmed.edgeapp.upload.FileUploadTerminalBusinessFailedEvent(
                        uploadId,
                        FileUploadConstants.ERROR_CODE_SIZE_MISMATCH,
                        "size mismatch",
                        "tester",
                        "127.0.0.1",
                        "clip.mp4",
                        100L,
                        FileUploadFailurePhase.SINGLE_RECEIVE));

        assertThat(row.getStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
        verify(fileUploadRepository).save(row);
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        assertThat(captor.getValue().getMessage()).contains("phase single_receive");
        assertThat(captor.getValue().getMessage()).contains(FileUploadConstants.ERROR_CODE_SIZE_MISMATCH);
    }

    @Test
    void persistChunkSuccessAuditFailure_writesCompensatingAuditWithoutUpdatingStatus() {
        String uploadId = "upload-chunk-audit-fail-1";
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setStatus(FileUploadStatus.RECEIVING.asDb());
        row.setFilename("clip.mp4");

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_CHUNK_AUDIT_FAILED.code(), 22),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_CHUNK_AUDIT_FAILED.code(),
                                        "File upload chunk audit log failed for uploadid {uploadid}, filename {filename}, whereas chunk# {chunknumber} stored successfully.")));

        persistence.persistChunkSuccessAuditFailure(uploadId, 3, "clip.mp4", "tester", "127.0.0.1");

        verify(fileUploadRepository, never()).save(any());
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        assertThat(captor.getValue().getEventtype()).isEqualTo(22);
        assertThat(row.getStatus()).isEqualTo(FileUploadStatus.RECEIVING.asDb());
    }

    @Test
    void persistStoredSuccessAuditFailure_writesCompensatingAuditAtTransferPending() {
        String uploadId = "upload-stored-audit-fail-1";
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setStatus(FileUploadStatus.TRANSFER_PENDING.asDb());
        row.setFilename("clip.mp4");

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver,
                EventTypeIdLookup.from(
                                Map.of(AuditEventTypeCode.FILE_UPLOAD_COMPLETE_AUDIT_FAILED.code(), 23),
                                Map.of(
                                        AuditEventTypeCode.FILE_UPLOAD_COMPLETE_AUDIT_FAILED.code(),
                                        "File upload complete audit log failed for uploadid {uploadid}, filename {filename}, whereas file was stored successfully.")));

        persistence.persistStoredSuccessAuditFailure(uploadId, "clip.mp4", 100L, "tester", "127.0.0.1");

        verify(fileUploadRepository, never()).save(any());
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        assertThat(captor.getValue().getEventtype()).isEqualTo(23);
        assertThat(row.getStatus()).isEqualTo(FileUploadStatus.TRANSFER_PENDING.asDb());
    }

    private static Stream<String> terminalStatuses() {
        return Stream.of(
                FileUploadStatus.COMPLETED.asDb(),
                FileUploadStatus.TRANSFER_INPROGRESS.asDb(),
                FileUploadStatus.TRANSFER_PENDING.asDb(),
                FileUploadStatus.FAILED.asDb(),
                FileUploadStatus.LOCAL_ONLY.asDb());
    }
}
