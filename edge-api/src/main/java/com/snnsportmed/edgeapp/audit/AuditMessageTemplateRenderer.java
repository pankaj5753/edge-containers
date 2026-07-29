package com.snnsportmed.edgeapp.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Applies {@code event_type.message_template} by replacing {@code {token}} placeholders. Remaining {@code {token}}
 * patterns in the result are left unchanged; each is logged at WARN.
 */
public final class AuditMessageTemplateRenderer {

    private static final Logger log = LoggerFactory.getLogger(AuditMessageTemplateRenderer.class);
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-zA-Z0-9_]+)}");

    private AuditMessageTemplateRenderer() {}

    public static String render(String template, Map<String, String> placeholders) {
        if (template == null) {
            return "";
        }
        String result = template;
        if (placeholders != null) {
            for (Map.Entry<String, String> e : placeholders.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    result = result.replace("{" + e.getKey() + "}", e.getValue());
                }
            }
        }
        warnRemainingPlaceholders(result);
        return result;
    }

    static void warnRemainingPlaceholders(String rendered) {
        Matcher m = PLACEHOLDER.matcher(rendered);
        while (m.find()) {
            log.warn(
                    "Unsubstituted audit message placeholder '{}' (no value supplied or unknown token)",
                    m.group(1));
        }
    }
}
