package com.snnsportmed.edgeapp.audit;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventTypeIdLookupTest {

    private static final String INITIATED_TEMPLATE =
            "File upload initiated with filename {filename}, size {filesize}, uploadid {uploadid}";

    @Test
    void requireId_returnsMappedInt() {
        EventTypeIdLookup lookup =
                EventTypeIdLookup.from(
                        Map.of(AuditEventTypeCode.FILE_UPLOAD_INITIATED.code(), 42),
                        Map.of(AuditEventTypeCode.FILE_UPLOAD_INITIATED.code(), INITIATED_TEMPLATE));

        assertThat(lookup.requireId(AuditEventTypeCode.FILE_UPLOAD_INITIATED)).isEqualTo(42);
    }

    @Test
    void requireId_missing_throws() {
        EventTypeIdLookup lookup = EventTypeIdLookup.from(Map.of(), Map.of());

        assertThatThrownBy(() -> lookup.requireId(AuditEventTypeCode.FILE_UPLOAD_FAILED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("FILE_UPLOAD_FAILED");
    }

    @Test
    void renderAuditMessage_usesDbTemplateAndPlaceholders() {
        EventTypeIdLookup lookup =
                EventTypeIdLookup.from(
                        Map.of(AuditEventTypeCode.FILE_UPLOAD_INITIATED.code(), 5),
                        Map.of(AuditEventTypeCode.FILE_UPLOAD_INITIATED.code(), INITIATED_TEMPLATE));

        assertThat(
                        lookup.renderAuditMessage(
                                AuditEventTypeCode.FILE_UPLOAD_INITIATED,
                                Map.of(
                                        "filename",
                                        "a.mp4",
                                        "filesize",
                                        "99",
                                        "uploadid",
                                        "uid")))
                .isEqualTo("File upload initiated with filename a.mp4, size 99, uploadid uid");
    }

    @Test
    void renderAuditMessage_missingTemplate_throws() {
        EventTypeIdLookup lookup =
                EventTypeIdLookup.from(Map.of(AuditEventTypeCode.FILE_UPLOAD_INITIATED.code(), 5), Map.of());

        assertThatThrownBy(() -> lookup.renderAuditMessage(AuditEventTypeCode.FILE_UPLOAD_INITIATED, Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("message_template");
    }
}
