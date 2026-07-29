package com.snnsportmed.edgeapp.exception;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import java.util.Locale;

public final class HttpMessageNotReadableSupport {

    private HttpMessageNotReadableSupport() {}

    /** Jackson failed to bind {@code resend} on {@code MfaChallengeRequest} (e.g. string {@code "tru"}). */
    public static boolean isInvalidMfaChallengeResendField(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof InvalidFormatException invalidFormat && referencesField(invalidFormat, "resend")) {
                return true;
            }
            if (t instanceof MismatchedInputException mismatched && referencesField(mismatched, "resend")) {
                return true;
            }
        }
        return false;
    }

    private static boolean referencesField(JsonMappingException ex, String fieldName) {
        return ex.getPath() != null
                && ex.getPath().stream().anyMatch(ref -> fieldName.equals(ref.getFieldName()));
    }

    public static boolean isJacksonLongNumericOverflow(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String m = t.getMessage();
            if (m == null) {
                continue;
            }
            String lower = m.toLowerCase(Locale.ROOT);
            if (lower.contains("out of range of long")
                    || lower.contains("out of range of java.lang.long")) {
                return true;
            }
        }
        return false;
    }
}
