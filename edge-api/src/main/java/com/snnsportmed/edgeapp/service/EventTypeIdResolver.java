package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import java.util.Map;

/**
 * Loads all rows from {@code event_type} and returns a lookup for resolving logical codes to surrogate ids.
 * {@link EventTypeService#getAllEventTypes()} returns entities; this returns codes-to-id lookup for audit writes.
 */
public interface EventTypeIdResolver {

    EventTypeIdLookup getAllEventTypes();

    int requireId(AuditEventTypeCode code);

    int requireId(String eventTypeCode);

    String renderAuditMessage(AuditEventTypeCode code, Map<String, String> placeholders);

    String renderAuditMessage(String eventTypeCode, Map<String, String> placeholders);
}
