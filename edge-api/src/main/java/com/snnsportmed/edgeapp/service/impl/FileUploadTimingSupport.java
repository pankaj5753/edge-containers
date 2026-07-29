package com.snnsportmed.edgeapp.service.impl;

/** Nanosecond timers for structured upload lifecycle logs. */
public final class FileUploadTimingSupport {

    private FileUploadTimingSupport() {}

    public static long startNanos() {
        return System.nanoTime();
    }

    public static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }
}
