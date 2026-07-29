package com.snnsportmed.edgeapp.audit;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;

class AuditMessageTemplateRendererTest {

    @Test
    void render_substitutesAllPlaceholders() {
        String out =
                AuditMessageTemplateRenderer.render(
                        "x {a} y {b}", Map.of("a", "one", "b", "two"));

        assertThat(out).isEqualTo("x one y two");
    }

    @Test
    void render_leavesUnknownPlaceholdersAndStillReturnsString() {
        Logger rendererLog = (Logger) LoggerFactory.getLogger(AuditMessageTemplateRenderer.class);
        Level previous = rendererLog.getLevel();
        rendererLog.setLevel(Level.OFF);
        try {
            String out =
                    AuditMessageTemplateRenderer.render(
                            "need {missing}", Map.of());

            assertThat(out).isEqualTo("need {missing}");
        } finally {
            rendererLog.setLevel(previous);
        }
    }

    @Test
    void render_nullTemplate_returnsEmptyString() {
        assertThat(AuditMessageTemplateRenderer.render(null, Map.of())).isEmpty();
    }
}
