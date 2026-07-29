package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Shared cloud transfer configuration and retry scheduling helpers. */
public final class FileUploadCloudTransferSupport {

    private FileUploadCloudTransferSupport() {}

    public static int minimumStaleClaimMinutes(int timeoutSeconds) {
        return (int) Math.ceil(2.0 * timeoutSeconds / 60.0);
    }

    public static void validateTransferProperties(EdgeProperties.FileUploadTransferProperties transfer) {
        int minimumMinutes = minimumStaleClaimMinutes(transfer.getTimeoutSeconds());
        if (transfer.getStaleClaimMinutes() < minimumMinutes) {
            throw new IllegalStateException(
                    "FILE_UPLOAD_CLOUD_TRANSFER_STALE_CLAIM_MINUTES ("
                            + transfer.getStaleClaimMinutes()
                            + ") must be at least "
                            + minimumMinutes
                            + " (twice FILE_UPLOAD_CLOUD_TRANSFER_TIMEOUT_SECONDS)");
        }
    }

    public static int totalMaxFailures(int maxFastRetries, int maxDeferredRetries) {
        return maxFastRetries + maxDeferredRetries;
    }

    public static boolean isTerminalFailure(int nextRetryCount, int maxFastRetries, int maxDeferredRetries) {
        return nextRetryCount >= totalMaxFailures(maxFastRetries, maxDeferredRetries);
    }

    public static boolean isFastPhaseRetry(int nextRetryCount, int maxFastRetries) {
        return nextRetryCount < maxFastRetries;
    }

    public static boolean isDeferredPhaseRetry(int nextRetryCount, int maxFastRetries, int maxDeferredRetries) {
        return nextRetryCount >= maxFastRetries
                && nextRetryCount < totalMaxFailures(maxFastRetries, maxDeferredRetries);
    }

    public static Instant computeDeferredNextRunTime(
            Instant now,
            Instant currentNextRunTime,
            int nextRetryCount,
            int maxFastRetries,
            int intervalHours) {
        if (nextRetryCount == maxFastRetries) {
            return now.plus(intervalHours, ChronoUnit.HOURS);
        }
        if (currentNextRunTime != null) {
            return currentNextRunTime.plus(intervalHours, ChronoUnit.HOURS);
        }
        return now.plus(intervalHours, ChronoUnit.HOURS);
    }
}
