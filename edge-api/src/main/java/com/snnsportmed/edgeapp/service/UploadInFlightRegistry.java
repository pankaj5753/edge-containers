package com.snnsportmed.edgeapp.service;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * In-memory per-{@code upload_id} guard for in-flight {@code POST /complete} assembly.
 * <p>
 * Not a cluster-wide lock — same per-JVM scope as the former {@code activeCompletes} map in
 * {@link com.snnsportmed.edgeapp.service.impl.FileUploadCompleteServiceImpl}. Chunk PUT consults
 * {@link #isCompleteInProgress(String)} before disk I/O.
 */
@Component
public class UploadInFlightRegistry {

    private final ConcurrentHashMap<String, Object> completeInProgress = new ConcurrentHashMap<>();

    /**
     * Marks {@code upload_id} as having an active complete when absent.
     *
     * @return the in-flight token when acquired; empty when another complete is already running
     */
    public Optional<Object> tryAcquireComplete(String uploadId) {
        Object lock = new Object();
        Object existing = completeInProgress.putIfAbsent(uploadId, lock);
        return existing == null ? Optional.of(lock) : Optional.empty();
    }

    /** Releases the complete guard acquired via {@link #tryAcquireComplete}. */
    public void releaseComplete(String uploadId, Object inFlightLock) {
        completeInProgress.remove(uploadId, inFlightLock);
    }

    /** True while {@code POST /complete} is assembling for this {@code upload_id} on this JVM. */
    public boolean isCompleteInProgress(String uploadId) {
        return completeInProgress.containsKey(uploadId);
    }
}
