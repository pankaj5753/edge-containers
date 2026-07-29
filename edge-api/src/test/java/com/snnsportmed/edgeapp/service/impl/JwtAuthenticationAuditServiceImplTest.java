package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.entity.AuditLog;
import com.snnsportmed.edgeapp.service.AuditLogService;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationAuditServiceImplTest {

    private static final int FAILED_ID = 12;
    private static final int SUCCESS_ID = 13;
    private static final int SKIPPED_ID = 14;

    private static final String TEMPLATE_FAILED =
            "failed path={requestpath} reason={failurereason} http={httpstatus}";
    private static final String TEMPLATE_SUCCESS =
            "ok path={requestpath}";
    private static final String TEMPLATE_SKIPPED = "skip path={requestpath}";

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private EventTypeIdResolver eventTypeIdResolver;

    @Mock
    private HttpServletRequest request;

    @InjectMocks
    private JwtAuthenticationAuditServiceImpl service;

    @BeforeEach
    void stubFullJwtLookup() {
        EventTypeIdLookup lookup =
                EventTypeIdLookup.from(
                        Map.of(
                                AuditEventTypeCode.JWT_TOKEN_VALIDATION_FAILED.code(),
                                FAILED_ID,
                                AuditEventTypeCode.JWT_TOKEN_VALIDATION_SUCCESS.code(),
                                SUCCESS_ID,
                                AuditEventTypeCode.JWT_TOKEN_VALIDATION_SKIPPED.code(),
                                SKIPPED_ID),
                        Map.of(
                                AuditEventTypeCode.JWT_TOKEN_VALIDATION_FAILED.code(),
                                TEMPLATE_FAILED,
                                AuditEventTypeCode.JWT_TOKEN_VALIDATION_SUCCESS.code(),
                                TEMPLATE_SUCCESS,
                                AuditEventTypeCode.JWT_TOKEN_VALIDATION_SKIPPED.code(),
                                TEMPLATE_SKIPPED));
        EventTypeIdResolverTestSupport.stubFromLookup(eventTypeIdResolver, lookup);
    }

    @Test
    void logBearerValidationFailed_persistsRenderedAuditRow() {
        stubClientIpChain(request, "10.0.0.1");
        when(request.getRequestURI()).thenReturn("/api/x");

        service.logBearerValidationFailed(request, "bad token", "User");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        AuditLog row = captor.getValue();
        assertThat(row.getEventtype()).isEqualTo(FAILED_ID);
        assertThat(row.getActor()).isEqualTo("User");
        assertThat(row.getSourceip()).isEqualTo("10.0.0.1");
        assertThat(row.getMessage())
                .isEqualTo(
                        "failed path=/api/x reason=bad token http="
                                + HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    void logBearerValidationFailed_escapesDoubleQuotesInPlaceholders() {
        stubClientIpChain(request, "1.1.1.1");
        when(request.getRequestURI()).thenReturn("/p");

        service.logBearerValidationFailed(request, "say \"hi\"", "User");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        assertThat(captor.getValue().getMessage()).contains("reason=say 'hi'");
    }

    @Test
    void logBearerValidationFailed_nullPathAndBlankIp() {
        stubClientIpChain(request, "");
        when(request.getRequestURI()).thenReturn(null);

        service.logBearerValidationFailed(request, "x", "User");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        AuditLog row = captor.getValue();
        assertThat(row.getSourceip()).isNull();
        assertThat(row.getMessage()).contains("path=").doesNotContain("path=null");
    }

    @Test
    void logBearerValidationSuccess_persistsActorAndMessage() {
        service.logBearerValidationSuccess("192.168.1.2", "/res", "user-123");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        AuditLog row = captor.getValue();
        assertThat(row.getEventtype()).isEqualTo(SUCCESS_ID);
        assertThat(row.getActor()).isEqualTo("user-123");
        assertThat(row.getSourceip()).isEqualTo("192.168.1.2");
        assertThat(row.getMessage()).isEqualTo("ok path=/res");
    }

    @Test
    void logBearerValidationSuccess_blankSubjectStoresNullActor() {
        service.logBearerValidationSuccess("10.0.0.3", "/p", "   ");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        assertThat(captor.getValue().getActor()).isNull();
    }

    @Test
    void logPermittedPathSkipped_persistsSkippedRow() {
        stubClientIpChain(request, "127.0.0.1");
        when(request.getRequestURI()).thenReturn("/api/health");

        service.logPermittedPathSkipped(request);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).logAuditEvent(captor.capture());
        AuditLog row = captor.getValue();
        assertThat(row.getEventtype()).isEqualTo(SKIPPED_ID);
        assertThat(row.getActor()).isNull();
        assertThat(row.getMessage()).isEqualTo("skip path=/api/health");
    }

    @Test
    void whenAuditLogThrows_failurePathDoesNotPropagate() {
        stubClientIpChain(request, "9.9.9.9");
        when(request.getRequestURI()).thenReturn("/a");
        doThrow(new RuntimeException("db down")).when(auditLogService).logAuditEvent(any(AuditLog.class));

        service.logBearerValidationFailed(request, "r", "User");

        verify(auditLogService).logAuditEvent(any(AuditLog.class));
    }

    @Test
    void whenJwtEventTypeMissingFromLookup_noAuditPersisted() {
        reset(eventTypeIdResolver);
        EventTypeIdResolverTestSupport.stubFromLookup(
                eventTypeIdResolver, EventTypeIdLookup.from(Map.of(), Map.of()));

        stubClientIpChain(request, "1.2.3.4");
        when(request.getRequestURI()).thenReturn("/x");

        service.logBearerValidationFailed(request, "missing row", "User");

        verify(auditLogService, never()).logAuditEvent(any());
    }

    /** Match {@link com.snnsportmed.edgeapp.web.ClientIpResolver} so tests do not rely on default mock header behavior. */
    private static void stubClientIpChain(HttpServletRequest request, String remoteAddr) {
        when(request.getHeader("X-Forwarded-For")).thenReturn(null);
        when(request.getHeader("X-Real-IP")).thenReturn(null);
        when(request.getRemoteAddr()).thenReturn(remoteAddr);
    }
}
