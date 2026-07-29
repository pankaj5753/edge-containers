package com.snnsportmed.edgeapp.upload;

/** Aggregated counters for one purge cron execution. */
public record FileUploadPurgeRunSummary(
        boolean dryRun,
        long durationMs,
        int scanned,
        int filesDeleted,
        int chunksDeleted,
        long bytesReclaimed,
        int skipped,
        int errors) {}
