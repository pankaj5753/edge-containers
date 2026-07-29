package com.snnsportmed.edgeapp.service.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.snnsportmed.edgeapp.audit.AuditEventTypeCode;
import com.snnsportmed.edgeapp.audit.EventTypeIdLookup;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.entity.EventType;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.repository.EventTypeRepository;
import com.snnsportmed.edgeapp.service.EventTypeIdResolver;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class EventTypeIdResolverImpl implements EventTypeIdResolver {

    private static final String CACHE_KEY = "all";

    private final EventTypeRepository eventTypeRepository;
    private final Cache<String, EventTypeIdLookup> cache;

    public EventTypeIdResolverImpl(EventTypeRepository eventTypeRepository, EdgeProperties edgeProperties) {
        this.eventTypeRepository = eventTypeRepository;
        int ttlMinutes = edgeProperties.getEventTypeCache().getTtlMinutes();
        this.cache =
                Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(ttlMinutes)).build();
    }

    @Override
    public EventTypeIdLookup getAllEventTypes() {
        return cache.get(CACHE_KEY, key -> loadFromDb());
    }

    @Override
    public int requireId(AuditEventTypeCode code) {
        return requireId(code.code());
    }

    @Override
    public int requireId(String eventTypeCode) {
        return withReloadOnMiss(lookup -> lookup.requireId(eventTypeCode));
    }

    @Override
    public String renderAuditMessage(AuditEventTypeCode code, Map<String, String> placeholders) {
        return renderAuditMessage(code.code(), placeholders);
    }

    @Override
    public String renderAuditMessage(String eventTypeCode, Map<String, String> placeholders) {
        return withReloadOnMiss(lookup -> lookup.renderAuditMessage(eventTypeCode, placeholders));
    }

    private <T> T withReloadOnMiss(Function<EventTypeIdLookup, T> action) {
        try {
            return action.apply(getAllEventTypes());
        } catch (IllegalArgumentException firstMiss) {
            cache.invalidateAll();
            return action.apply(getAllEventTypes());
        }
    }

    private EventTypeIdLookup loadFromDb() {
        List<EventType> rows = eventTypeRepository.findAll();
        Map<String, Integer> idsByCode = new HashMap<>();
        Map<String, String> templatesByCode = new HashMap<>();
        for (EventType row : rows) {
            String code = row.getEventType();
            int id = Math.toIntExact(row.getId());
            String template = row.getMessageTemplate();
            putId(idsByCode, code, id);
            putTemplate(templatesByCode, code, template);
        }
        return EventTypeIdLookup.from(idsByCode, templatesByCode);
    }

    private static void putId(Map<String, Integer> idsByCode, String code, int id) {
        Integer replaced = idsByCode.put(code, id);
        if (replaced != null && replaced != id) {
            throw new BaseException(
                    "event_type has conflicting ids for event_type '" + code + "'",
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "AUDIT_EVENT_TYPE_CONFIG_INVALID");
        }
    }

    private static void putTemplate(Map<String, String> templatesByCode, String code, String template) {
        String replaced = templatesByCode.put(code, template);
        if (replaced != null && !replaced.equals(template)) {
            throw new BaseException(
                    "event_type has conflicting message_template for event_type '" + code + "'",
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "AUDIT_EVENT_TYPE_CONFIG_INVALID");
        }
    }
}
