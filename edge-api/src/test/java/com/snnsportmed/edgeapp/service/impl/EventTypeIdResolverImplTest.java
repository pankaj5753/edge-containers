package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.entity.EventType;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.repository.EventTypeRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventTypeIdResolverImplTest {

    @Mock
    private EventTypeRepository eventTypeRepository;

    private EventTypeIdResolverImpl resolver;

    @BeforeEach
    void setUp() {
        EdgeProperties edgeProperties = new EdgeProperties();
        edgeProperties.getEventTypeCache().setTtlMinutes(15);
        resolver = new EventTypeIdResolverImpl(eventTypeRepository, edgeProperties);
    }

    @Test
    void getAllEventTypes_mapsAllRowsByEventTypeCode() {
        EventType row5 =
                row(
                        5L,
                        AuditEventTypeCode.FILE_UPLOAD_INITIATED.code(),
                        "started {filename}");
        EventType row7 =
                row(7L, AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING.code(), "done {uploadid}");
        when(eventTypeRepository.findAll()).thenReturn(List.of(row5, row7));

        EventTypeIdLookup lookup = resolver.getAllEventTypes();

        assertThat(lookup.requireId(AuditEventTypeCode.FILE_UPLOAD_INITIATED)).isEqualTo(5);
        assertThat(lookup.requireId(AuditEventTypeCode.FILE_UPLOAD_COMPLETED_AND_TRANSFER_PENDING))
                .isEqualTo(7);
        assertThat(
                        lookup.renderAuditMessage(
                                AuditEventTypeCode.FILE_UPLOAD_INITIATED, Map.of("filename", "x")))
                .isEqualTo("started x");
    }

    @Test
    void getAllEventTypes_usesCacheAcrossRepeatedCalls() {
        EventType row5 = row(5L, AuditEventTypeCode.FILE_UPLOAD_INITIATED.code(), "x");
        when(eventTypeRepository.findAll()).thenReturn(List.of(row5));

        resolver.getAllEventTypes();
        resolver.getAllEventTypes();

        verify(eventTypeRepository, times(1)).findAll();
    }

    @Test
    void requireId_reloadsOnceOnMissThenSucceeds() {
        EventType row5 = row(5L, AuditEventTypeCode.FILE_UPLOAD_INITIATED.code(), "x");
        EventType row9 = row(9L, "NEW_EVENT_TYPE", "new");
        when(eventTypeRepository.findAll())
                .thenReturn(List.of(row5))
                .thenReturn(List.of(row5, row9));

        assertThat(resolver.requireId("NEW_EVENT_TYPE")).isEqualTo(9);
        verify(eventTypeRepository, times(2)).findAll();
    }

    @Test
    void requireId_stillMissingAfterReloadThrows() {
        when(eventTypeRepository.findAll()).thenReturn(List.of());

        assertThatThrownBy(() -> resolver.requireId("MISSING_CODE"))
                .isInstanceOf(IllegalArgumentException.class);

        verify(eventTypeRepository, times(2)).findAll();
    }

    @Test
    void getAllEventTypes_duplicateEventTypeWithSameId_ok() {
        EventType a = row(5L, "FILE_UPLOAD_INITIATED", "x");
        EventType b = row(5L, "FILE_UPLOAD_INITIATED", "x");
        when(eventTypeRepository.findAll()).thenReturn(List.of(a, b));

        EventTypeIdLookup lookup = resolver.getAllEventTypes();

        assertThat(lookup.requireId(AuditEventTypeCode.FILE_UPLOAD_INITIATED)).isEqualTo(5);
    }

    @Test
    void getAllEventTypes_duplicateEventTypeWithConflictingTemplates_throws() {
        EventType a = row(5L, "FILE_UPLOAD_INITIATED", "same id different tpl A");
        EventType b = row(5L, "FILE_UPLOAD_INITIATED", "same id different tpl B");
        when(eventTypeRepository.findAll()).thenReturn(List.of(a, b));

        assertThatThrownBy(() -> resolver.getAllEventTypes())
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue("errorCode", "AUDIT_EVENT_TYPE_CONFIG_INVALID");
    }

    @Test
    void getAllEventTypes_duplicateEventTypeWithConflictingIds_throws() {
        EventType a = row(5L, "FILE_UPLOAD_INITIATED", "x");
        EventType b = row(99L, "FILE_UPLOAD_INITIATED", "y");
        when(eventTypeRepository.findAll()).thenReturn(List.of(a, b));

        assertThatThrownBy(() -> resolver.getAllEventTypes())
                .isInstanceOf(BaseException.class)
                .hasFieldOrPropertyWithValue("errorCode", "AUDIT_EVENT_TYPE_CONFIG_INVALID");
    }

    private static EventType row(long id, String eventType, String template) {
        EventType e = new EventType();
        e.setId(id);
        e.setEventType(eventType);
        e.setMessageTemplate(template);
        return e;
    }
}
