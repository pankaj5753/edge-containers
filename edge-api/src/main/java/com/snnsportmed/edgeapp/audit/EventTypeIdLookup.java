package com.snnsportmed.edgeapp.audit;

import java.util.Map;

/**
 * Immutable lookup from {@code event_type.event_type} to surrogate id and {@code message_template} (from one DB
 * read, e.g. same transaction as audit writes).
 */
public final class EventTypeIdLookup {

    private final Map<String, Integer> idsByEventType;
    private final Map<String, String> messageTemplatesByEventType;

    private EventTypeIdLookup(Map<String, Integer> idsByEventType, Map<String, String> messageTemplatesByEventType) {
        this.idsByEventType = idsByEventType;
        this.messageTemplatesByEventType = messageTemplatesByEventType;
    }

    public static EventTypeIdLookup from(
            Map<String, Integer> idsByEventType, Map<String, String> messageTemplatesByEventType) {
        return new EventTypeIdLookup(Map.copyOf(idsByEventType), Map.copyOf(messageTemplatesByEventType));
    }

    public int requireId(AuditEventTypeCode code) {
        return requireId(code.code());
    }

    public int requireId(String eventTypeCode) {
        Integer id = idsByEventType.get(eventTypeCode);
        if (id == null) {
            throw new IllegalArgumentException(
                    "Unknown audit event_type in lookup: '" + eventTypeCode + "'");
        }
        return id;
    }

    public String renderAuditMessage(AuditEventTypeCode code, Map<String, String> placeholders) {
        return renderAuditMessage(code.code(), placeholders);
    }

    public String renderAuditMessage(String eventTypeCode, Map<String, String> placeholders) {
        String template = messageTemplatesByEventType.get(eventTypeCode);
        if (template == null) {
            throw new IllegalArgumentException(
                    "No message_template in lookup for event_type: '" + eventTypeCode + "'");
        }
        return AuditMessageTemplateRenderer.render(template, placeholders);
    }
}
