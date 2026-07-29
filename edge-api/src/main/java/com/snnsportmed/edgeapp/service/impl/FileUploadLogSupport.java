package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import org.slf4j.Logger;
import org.springframework.util.StringUtils;

/** Consistent lifecycle log lines for terminal and CloudWatch ({@code upload_id}, {@code phase}, {@code step}). */
public final class FileUploadLogSupport {

    private FileUploadLogSupport() {}

    public static void info(
            Logger log,
            String prefix,
            String uploadId,
            String phase,
            String step,
            String details,
            String userLog) {
        log.info("{}{}{}", formatHead(prefix, uploadId, phase, step, details), "", formatUserTail(userLog));
    }

    public static void infoWithTiming(
            Logger log,
            String prefix,
            String uploadId,
            String phase,
            String step,
            String details,
            FileUploadLifecycleTiming timing,
            String userLog) {
        log.info(
                "{}{}{}{}",
                formatHead(prefix, uploadId, phase, step, details),
                timing == null ? "" : timing.formatBlock(),
                "",
                formatUserTail(userLog));
    }

    public static void warn(
            Logger log,
            String prefix,
            String uploadId,
            String phase,
            String step,
            String details,
            String userLog) {
        log.warn("{}{}{}", formatHead(prefix, uploadId, phase, step, details), "", formatUserTail(userLog));
    }

    public static void warnWithTiming(
            Logger log,
            String prefix,
            String uploadId,
            String phase,
            String step,
            String details,
            FileUploadLifecycleTiming timing,
            String userLog) {
        log.warn(
                "{}{}{}{}",
                formatHead(prefix, uploadId, phase, step, details),
                timing == null ? "" : timing.formatBlock(),
                "",
                formatUserTail(userLog));
    }

    public static void error(
            Logger log,
            String prefix,
            String uploadId,
            String phase,
            String step,
            String details,
            String userLog,
            Throwable cause) {
        if (cause == null) {
            log.error("{}{}{}", formatHead(prefix, uploadId, phase, step, details), "", formatUserTail(userLog));
        } else {
            log.error(
                    "{}{}{}",
                    formatHead(prefix, uploadId, phase, step, details),
                    "",
                    formatUserTail(userLog),
                    cause);
        }
    }

    public static void debug(
            Logger log,
            String prefix,
            String uploadId,
            String phase,
            String step,
            String details,
            String userLog) {
        log.debug("{}{}{}", formatHead(prefix, uploadId, phase, step, details), "", formatUserTail(userLog));
    }

    public static String chunkProgress(int received, int total) {
        return received + "_of_" + total;
    }

    private static String formatHead(
            String prefix, String uploadId, String phase, String step, String details) {
        StringBuilder sb = new StringBuilder(prefix);
        if (StringUtils.hasText(uploadId)) {
            sb.append(" upload_id=").append(uploadId);
        }
        if (StringUtils.hasText(phase)) {
            sb.append(" phase=").append(phase);
        }
        if (StringUtils.hasText(step)) {
            sb.append(" step=").append(step);
        }
        if (StringUtils.hasText(details)) {
            if (!details.startsWith(" ")) {
                sb.append(' ');
            }
            sb.append(details);
        }
        return sb.toString();
    }

    private static String formatUserTail(String userLog) {
        return " | user=" + FileUploadConstants.jwtUsernameForLog(userLog);
    }
}
