package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.constants.FileUploadPurgeConstants;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import com.snnsportmed.edgeapp.upload.FileUploadPurgeRunSummary;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FileUploadLocalPurgeAuditServiceImplTest {

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private EventTypeIdResolver eventTypeIdResolver;

    private FileUploadLocalPurgeAuditServiceImpl auditService;

    @BeforeEach
    void setUp() {
        auditService = new FileUploadLocalPurgeAuditServiceImpl(auditLogService, eventTypeIdResolver);
        EventTypeIdLookup lookup =
                EventTypeIdLookup.from(
                        Map.of(
                                AuditEventTypeCode.FILE_UPLOAD_LOCAL_PURGE_COMPLETED.code(),
                                20,
                                AuditEventTypeCode.FILE_UPLOAD_LOCAL_PURGE_FAILED.code(),
                                21),
                        Map.of(
                                AuditEventTypeCode.FILE_UPLOAD_LOCAL_PURGE_COMPLETED.code(),
                                "purge dry_run {dry_run} scanned {scanned} errors {errors}",
                                AuditEventTypeCode.FILE_UPLOAD_LOCAL_PURGE_FAILED.code(),
                                "purge failed {detail}"));
        EventTypeIdResolverTestSupport.stubFromLookup(eventTypeIdResolver, lookup);
    }

    @Test
    void recordPurgeRunCompleted_persistsAuditRow() {
        FileUploadPurgeRunSummary summary =
                new FileUploadPurgeRunSummary(false, 100L, 5, 2, 3, 1024L, 1, 0);

        auditService.recordPurgeRunCompleted(summary, Instant.parse("2026-01-01T00:00:00Z"), 7);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        AuditLog row = captor.getValue();
        assertThat(row.getEventtype()).isEqualTo(20);
        assertThat(row.getActor()).isEqualTo(FileUploadPurgeConstants.PURGE_AUDIT_ACTOR);
        assertThat(row.getMessage()).contains("dry_run false").contains("scanned 5");
    }

    @Test
    void recordPurgeRunFailed_persistsAuditRow() {
        auditService.recordPurgeRunFailed("scheduled_run_failed");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        assertThat(captor.getValue().getEventtype()).isEqualTo(21);
        assertThat(captor.getValue().getMessage()).contains("scheduled_run_failed");
    }
}
