package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/** Delegates {@link EventTypeIdResolver} mock methods to a fixed {@link EventTypeIdLookup}. */
final class EventTypeIdResolverTestSupport {

    private EventTypeIdResolverTestSupport() {}

    static void stubFromLookup(EventTypeIdResolver resolver, EventTypeIdLookup lookup) {
        when(resolver.requireId(any(AuditEventTypeCode.class)))
                .thenAnswer(invocation -> lookup.requireId((AuditEventTypeCode) invocation.getArgument(0)));
        lenient()
                .when(resolver.requireId(anyString()))
                .thenAnswer(invocation -> lookup.requireId((String) invocation.getArgument(0)));
        lenient()
                .when(resolver.renderAuditMessage(any(AuditEventTypeCode.class), any()))
                .thenAnswer(
                        invocation ->
                                lookup.renderAuditMessage(
                                        (AuditEventTypeCode) invocation.getArgument(0),
                                        invocation.getArgument(1)));
        lenient()
                .when(resolver.renderAuditMessage(anyString(), any()))
                .thenAnswer(
                        invocation ->
                                lookup.renderAuditMessage(
                                        (String) invocation.getArgument(0), invocation.getArgument(1)));
        lenient().when(resolver.getAllEventTypes()).thenReturn(lookup);
    }
}
