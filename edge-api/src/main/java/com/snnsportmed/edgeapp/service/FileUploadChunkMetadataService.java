package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.entity.FileUpload;
import java.nio.file.Path;

/** Locked row updates for chunked receive (ChunkFullRedo reset, progress, disk verify). */
public interface FileUploadChunkMetadataService {

    /**
     * Prepares the upload row before storing a chunk.
     * 1. Locks the upload row for update.
     * 2. When status is {@code received}, runs ChunkFullRedo reset:
     *    deletes existing chunk files and resets progress to {@code initiated}.
     * 3. Resets row when ChunkFullRedo is re-enabled (currently unreachable; chunk PUT blocked at {@code received}).
     */
    void prepareForChunkReceive(String uploadId, Path receiveDir);

    /**
     * Updates DB progress after chunk bytes are on disk.
     * 1. Locks the upload row; atomically increments {@code received_chunks} when this chunk was new.
     * 2. Scans disk for {@code chunk_1..chunk_N}; reconciles count to disk and sets {@code received} only when complete.
     */
    FileUpload afterChunkStored(String uploadId, Path receiveDir, boolean chunkExistedBefore);
}
