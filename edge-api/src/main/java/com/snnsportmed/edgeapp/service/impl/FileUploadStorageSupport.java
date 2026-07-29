package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.upload.FileUploadPurgeDirectoryResult;
import com.snnsportmed.edgeapp.upload.FileUploadPurgeRunIssues;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.HexFormat;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.StringUtils;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.upload.FileUploadExtensionSupport;
import org.springframework.http.HttpStatus;

/** Filesystem helpers for upload receive (no validation, no DB). See disk-cleanup section for Phase A/B. */
final class FileUploadStorageSupport {

    private static final Logger log = LoggerFactory.getLogger(FileUploadStorageSupport.class);

    /**
     * I/O buffer size, NOT chunk size. Chunk size (e.g. 10 MB) is how much the client sends per HTTP PUT;
     * {@code STREAM_BUFFER} is how much the JVM copies per read/write syscall while draining the body.
     * 64 KB is a deliberate sweet spot above JDK defaults (8 KB) but small enough to keep memory bounded under
     * parallel uploads and avoid oversized TLAB allocations. Do not raise to chunk size: parallel chunks × large
     * buffers wastes heap without proportional throughput gains.
     */
    private static final int STREAM_BUFFER = 64 * 1024;

    /** {@link IOException} message when {@link #copyStreamCounting(InputStream, OutputStream, long)} exceeds max. */
    static final String IO_MSG_CHUNK_TOO_LARGE = "CHUNK_TOO_LARGE";

    private FileUploadStorageSupport() {}

    /** Last path segment only; no directory traversal. */
    static String safeFileNameComponent(String name) {
        if (!StringUtils.hasText(name)) {
            return "upload.dat";
        }
        String n = name.replace('\\', '/');
        int i = n.lastIndexOf('/');
        n = i >= 0 ? n.substring(i + 1) : n;
        n = n.trim();
        if (n.isEmpty() || "..".equals(n) || n.contains("..")) {
            return "upload.dat";
        }
        return n;
    }

    /**
     * Verifies DB {@code file_name} matches the sanitized target basename (with extension) before hash or status promotion.
     */
    static void verifyDbFileNameMatchesTarget(String dbFileName, String safeTargetFileName) {
        String trimmed = dbFileName == null ? "" : dbFileName.trim();
        if (!trimmed.equals(safeTargetFileName)) {
            throw new BaseException(
                    FileUploadConstants.messageFileNameMismatch(trimmed, safeTargetFileName),
                    HttpStatus.CONFLICT,
                    FileUploadConstants.ERROR_CODE_FILE_NAME_MISMATCH,
                    true,
                    false);
        }
        if (FileUploadExtensionSupport.extractExtension(trimmed).isEmpty()) {
            throw new BaseException(
                    FileUploadConstants.messageFileNameMissingExtension(),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_FILE_NAME_MISMATCH,
                    true,
                    false);
        }
    }

    /**
     * Streams request body to disk while updating a SHA-256 digest.
     * <p>
     * 1. Reads in fixed-size buffers (not chunk size — see {@link #STREAM_BUFFER}).
     * 2. Writes each buffer to the output stream and feeds the digest.
     * 3. Returns total bytes written.
     */
    static long copyStreamCountingAndDigesting(InputStream in, OutputStream out, MessageDigest md)
            throws IOException {
        byte[] buf = new byte[STREAM_BUFFER];
        long written = 0L;
        int n;
        while ((n = in.read(buf)) != -1) {
            if (n > 0) {
                md.update(buf, 0, n);
                out.write(buf, 0, n);
                written += n;
            }
        }
        return written;
    }

    /**
     * Copies up to {@code maxBytesInclusive} bytes from input to output.
     * <p>
     * 1. Reads in fixed-size buffers and counts bytes written.
     * 2. Throws {@link IOException} with {@link #IO_MSG_CHUNK_TOO_LARGE} when the stream exceeds the max.
     * 3. Used by chunked receive to enforce exact chunk size.
     */
    static long copyStreamCounting(InputStream in, OutputStream out, long maxBytesInclusive) throws IOException {
        byte[] buf = new byte[STREAM_BUFFER];
        long written = 0L;
        int n;
        while ((n = in.read(buf)) != -1) {
            if (n > 0) {
                if (written + n > maxBytesInclusive) {
                    throw new IOException(IO_MSG_CHUNK_TOO_LARGE);
                }
                out.write(buf, 0, n);
                written += n;
            }
        }
        return written;
    }

    /**
     * Moves a temp file into place, preferring atomic replace when the filesystem supports it.
     */
    static void moveReplacingWithAtomicBestEffort(Path src, Path dest) throws IOException {
        try {
            Files.move(src, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(src, dest, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Resolves the on-disk receive directory from {@code uploaded_by_device} and {@code file_uploads.local_path}.
     * <p>
     * Physical layout: {@code uploadsBase}/{initiatedByDevice}/{local_path} (e.g. {@code uploads/tablet/procedures/...}).
     * The {@code local_path} DB column is unchanged; only on-disk storage adds the device segment.
     * 1. Joins {@code uploadsBase}, device segment, and stored relative path.
     * 2. Rejects blank, traversal, or paths that escape the upload base.
     * 3. Returns the normalized directory where chunk or single-PUT files are stored.
     */
    static Path resolveReceiveDirectory(Path uploadsBase, String initiatedByDevice, String dbLocalPath) {
        Path base = uploadsBase.toAbsolutePath().normalize();
        String device = normalizeDeviceSegment(initiatedByDevice);
        String rel = normalizeRelativeLocalPath(dbLocalPath);
        Path deviceRoot = base.resolve(device).normalize();
        if (!deviceRoot.startsWith(base) || deviceRoot.equals(base)) {
            throw invalidUploadPath();
        }
        Path receiveDir = rel.isEmpty() ? deviceRoot : deviceRoot.resolve(rel).normalize();
        if (!receiveDir.startsWith(base) || receiveDir.equals(base) || receiveDir.equals(deviceRoot)) {
            throw invalidUploadPath();
        }
        return receiveDir;
    }

    private static String normalizeDeviceSegment(String initiatedByDevice) {
        if (!StringUtils.hasText(initiatedByDevice)) {
            throw invalidUploadPath();
        }
        String device = initiatedByDevice.trim().toLowerCase(Locale.ROOT);
        if (device.contains("..")
                || device.contains("/")
                || device.contains("\\")
                || device.indexOf('\0') >= 0) {
            throw invalidUploadPath();
        }
        return device;
    }

    private static String normalizeRelativeLocalPath(String dbLocalPath) {
        if (!StringUtils.hasText(dbLocalPath)) {
            throw new BaseException(
                    FileUploadConstants.messageLocalPathMissing(),
                    HttpStatus.BAD_REQUEST,
                    FileUploadConstants.ERROR_CODE_LOCAL_PATH_MISSING,
                    true,
                    false);
        }
        String rel = dbLocalPath.trim().replace('\\', '/');
        if (rel.contains("..") || rel.indexOf('\0') >= 0) {
            throw invalidUploadPath();
        }
        while (rel.startsWith("/")) {
            rel = rel.substring(1);
        }
        return rel;
    }

    private static BaseException invalidUploadPath() {
        return new BaseException(
                "Invalid upload path",
                HttpStatus.INTERNAL_SERVER_ERROR,
                "UPLOAD_PATH_INVALID",
                false,
                false);
    }

    /**
     * Creates the receive directory tree when missing.
     * <p>
     * 1. Calls {@code Files.createDirectories} on the resolved receive path.
     * 2. Propagates {@link IOException} when the directory cannot be created.
     */
    static void ensureDirectoryHierarchy(Path receiveDir) throws IOException {
        Files.createDirectories(receiveDir);
    }

    static void deleteIfExists(Path p) {
        try {
            Files.deleteIfExists(p);
        } catch (Exception e) {
            log.debug("{} receive_redo_localpath_delete_failed path={}", FileUploadConstants.LOG_RECEIVE_UPLOAD, p, e);
        }
    }

    static OutputStream newOutputStreamTruncating(Path temp) throws IOException {
        return Files.newOutputStream(temp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    /**
     * Lists 1-based chunk indices present as {@code chunk_N} files (ignores {@code .part} temps).
     * Used by status polling and terminal disk verification when all chunks should be in.
     */
    static List<Integer> listChunkNumbers(Path uploadDir) throws IOException {
        if (!Files.isDirectory(uploadDir)) {
            return List.of();
        }
        List<Integer> out = new ArrayList<>();
        try (Stream<Path> stream = Files.list(uploadDir)) {
            stream.map(p -> p.getFileName().toString())
                    .filter(name -> name.startsWith("chunk_") && !name.endsWith(".part"))
                    .forEach(
                            name -> {
                                Integer n = parseChunkSuffix(name);
                                if (n != null) {
                                    out.add(n);
                                }
                            });
        }
        Collections.sort(out);
        return out;
    }

    /**
     * Returns sorted 1-based chunk indices absent from {@code uploadDir} for {@code 1..totalChunks}.
     * <p>
     * 1. Lists chunk numbers present on disk via {@link #listChunkNumbers(Path)}.
     * 2. Compares against the expected range {@code 1..totalChunks}.
     * 3. Returns the missing indices in ascending order (empty when complete).
     */
    static List<Integer> findMissingChunkNumbers(Path uploadDir, int totalChunks) throws IOException {
        Set<Integer> present = new HashSet<>(listChunkNumbers(uploadDir));
        List<Integer> missing = new ArrayList<>();
        for (int n = 1; n <= totalChunks; n++) {
            if (!present.contains(n)) {
                missing.add(n);
            }
        }
        return missing;
    }

    /**
     * Concatenates {@code chunk_1} through {@code chunk_N} into {@code destTemp}.
     * <p>
     * 1. Truncates or creates {@code destTemp} as the assembly output file.
     * 2. Streams each {@code chunk_n} in order; fails when any chunk file is missing.
     * 3. Returns total bytes written to {@code destTemp}.
     */
    static long assembleChunksSequentially(Path uploadDir, Path destTemp, int totalChunks) throws IOException {
        FileUploadStorageSupport.deleteIfExists(destTemp);
        long totalWritten = 0L;
        try (OutputStream out = newOutputStreamTruncating(destTemp)) {
            for (int n = 1; n <= totalChunks; n++) {
                Path chunk = uploadDir.resolve("chunk_" + n);
                if (!Files.isRegularFile(chunk)) {
                    throw new IOException("Missing chunk file: chunk_" + n);
                }
                try (InputStream in = Files.newInputStream(chunk)) {
                    byte[] buf = new byte[STREAM_BUFFER];
                    int read;
                    while ((read = in.read(buf)) != -1) {
                        if (read > 0) {
                            out.write(buf, 0, read);
                            totalWritten += read;
                        }
                    }
                }
            }
        }
        return totalWritten;
    }

    static String digestSha256Hex(Path file) throws IOException, NoSuchAlgorithmException {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            copyStreamCountingAndDigesting(in, OutputStream.nullOutputStream(), md);
        }
        return HexFormat.of().formatHex(md.digest());
    }

    // -------------------------------------------------------------------------
    // Upload folder disk cleanup (single-PUT, chunked receive, chunked complete)
    //
    // Chunked /complete uses two phases because disk and DB are not one transaction:
    //   Phase A — inside DB tx: assemble chunks → final file, save status, audit. Chunks stay.
    //   Phase B — after commit: delete all chunk_* and *.part; only the final file remains.
    //
    // If Phase A rolls back after the final file was moved: delete that stale final/temp file
    // but keep every chunk_* so /complete can be retried (cleanupPhaseACompleteFailure).
    //
    // ChunkFullRedo: tablet sends a new chunk when status was already "received" — wipe all
    // chunks on disk and reset DB progress before accepting the new upload (sweepChunkArtifactsForRedo).
    // -------------------------------------------------------------------------

    /**
     * Start of Phase A for chunked complete: clear any stale final file or assembly temp from a
     * previous failed attempt. Does <em>not</em> touch {@code chunk_*} files — they are needed
     * until Phase B runs after a successful commit.
     */
    static void prepareChunkAssembly(Path receiveDir, String safeFileName) {
        deleteIfExists(receiveDir.resolve(safeFileName + ".part"));
        deleteIfExists(receiveDir.resolve(safeFileName));
    }

    /**
     * Phase B for chunked complete: one pass over the receive folder deleting every {@code chunk_*}
     * and every {@code *.part}. The final assembled file is left in place.
     * <p>
     * Must run only after the DB transaction commits. Returns the number of paths that could not
     * be deleted (0 means the folder is clean).
     */
    static int finalizeChunkedSuccess(Path receiveDir, String uploadId) {
        return sweepUploadPipelineArtifacts(receiveDir, uploadId, FileUploadConstants.LOG_COMPLETE_UPLOAD);
    }

    /**
     * ChunkFullRedo: tablet restarted chunk upload after all chunks were already received.
     * Deletes every {@code chunk_*} and {@code *.part} in the folder so the new upload starts
     * from an empty chunk set. Does not delete the final assembled file if one exists (complete
     * has not run yet in the normal flow).
     */
    static void sweepChunkArtifactsForRedo(Path receiveDir, String uploadId) {
        sweepUploadPipelineArtifacts(receiveDir, uploadId, FileUploadConstants.LOG_RECEIVE_CHUNK);
    }

    /**
     * Single-PUT failure cleanup: remove partial upload files so the folder is not left with junk.
     * <ul>
     *   <li>{@code movedToFinal == false} — only the streaming temp ({@code name.part}) is removed.</li>
     *   <li>{@code movedToFinal == true} — move succeeded but DB/audit failed; remove both final
     *       file and any leftover {@code .part}.</li>
     * </ul>
     */
    static void cleanupFailedSingleReceive(Path receiveDir, String safeFileName, boolean movedToFinal, String uploadId) {
        if (movedToFinal) {
            deletePathBestEffort(
                    receiveDir.resolve(safeFileName),
                    FileUploadConstants.LOG_RECEIVE_UPLOAD,
                    uploadId);
        }
        deletePathBestEffort(
                receiveDir.resolve(safeFileName + ".part"),
                FileUploadConstants.LOG_RECEIVE_UPLOAD,
                uploadId);
    }

    /**
     * Chunked complete rollback cleanup: Phase A moved the assembled file to its final path but the
     * DB transaction then rolled back (save or audit failed). Remove that orphan final file and
     * assembly temp; <em>do not</em> delete {@code chunk_*} — the tablet must be able to retry
     * {@code /complete} with the same chunks.
     */
    static void cleanupPhaseACompleteFailure(Path receiveDir, String safeFileName, String uploadId) {
        deletePathBestEffort(
                receiveDir.resolve(safeFileName),
                FileUploadConstants.LOG_COMPLETE_UPLOAD,
                uploadId);
        deletePathBestEffort(
                receiveDir.resolve(safeFileName + ".part"),
                FileUploadConstants.LOG_COMPLETE_UPLOAD,
                uploadId);
    }

    /** Removes the in-progress assembly temp ({@code finalName.part}) when verify/assemble fails before move. */
    static void cleanupAssemblyTemp(Path assemblyTemp) {
        deleteIfExists(assemblyTemp);
    }

    /**
     * Lists a receive folder and deletes pipeline leftovers: names starting with {@code chunk_} or
     * ending in {@code .part}. Used by Phase B (complete success), ChunkFullRedo, and related sweeps.
     * Final assembled files (no {@code chunk_} prefix, no {@code .part} suffix) are never touched.
     *
     * @return count of paths that could not be deleted (0 when fully clean)
     */
    private static int sweepUploadPipelineArtifacts(Path uploadDir, String uploadId, String logPrefix) {
        if (!Files.isDirectory(uploadDir)) {
            return 0;
        }
        int failures = 0;
        try (Stream<Path> stream = Files.list(uploadDir)) {
            for (Path p : stream.toList()) {
                String name = p.getFileName().toString();
                if (!name.startsWith("chunk_") && !name.endsWith(".part")) {
                    continue;
                }
                if (!deletePathBestEffort(p, logPrefix, uploadId) && Files.exists(p)) {
                    failures++;
                }
            }
        } catch (IOException e) {
            log.warn(
                    "{} artifact_sweep_list_failed path={} upload_id={} detail={}",
                    logPrefix,
                    uploadDir,
                    uploadId == null ? "-" : uploadId,
                    e.getMessage());
            return failures + 1;
        }
        return failures;
    }

    /** @return true when deleted or already absent */
    private static boolean deletePathBestEffort(Path path, String logPrefix, String uploadId) {
        try {
            if (!Files.exists(path)) {
                return true;
            }
            Files.delete(path);
            return true;
        } catch (IOException e) {
            log.warn(
                    "{} artifact_delete_failed path={} upload_id={} detail={}",
                    logPrefix,
                    path,
                    uploadId == null ? "-" : uploadId,
                    e.getMessage());
            return false;
        }
    }

    private static Integer parseChunkSuffix(String filename) {
        String suffix = filename.substring("chunk_".length());
        try {
            return Integer.parseInt(suffix);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Deletes the isolated {@code upload_id} subtree containing {@code receiveDir}.
     *
     * <p>Rows are purge-eligible only after the retention cutoff, so the upload-owned folder is safer to delete as a
     * unit than trying to enumerate expected artifact names. This removes final files, chunks, temps, and unexpected
     * leftovers while preserving shared parents such as {@code tablet/}, {@code procedures/}, {@code logs/}, etc.
     *
     * @param uploadId upload folder segment and error logging key
     * @param dryRun when true, sizes are counted but files and directories are not removed
     */
    static FileUploadPurgeDirectoryResult purgeReceiveDirectoryArtifacts(
            String uploadId,
            Path uploadsBase,
            Path receiveDir,
            boolean dryRun,
            FileUploadPurgeRunIssues issues) {
        Path uploadDir = findUploadDirectory(receiveDir, uploadId);
        if (!isSafeUploadDirectory(uploadsBase, uploadDir, uploadId)) {
            if (issues != null) {
                issues.recordDeleteFailed(uploadId, "unsafe upload directory");
            }
            return new FileUploadPurgeDirectoryResult(0, 0, 0L, 1, false);
        }
        if (!Files.isDirectory(uploadDir)) {
            if (issues != null) {
                issues.recordMissingDirectory(uploadId);
            }
            return FileUploadPurgeDirectoryResult.receiveDirectoryAbsent();
        }

        return purgeUploadDirectoryTree(uploadId, uploadDir, dryRun, issues);
    }

    private static FileUploadPurgeDirectoryResult purgeUploadDirectoryTree(
            String uploadId, Path uploadDir, boolean dryRun, FileUploadPurgeRunIssues issues) {
        FileUploadPurgeDirectoryResult total = FileUploadPurgeDirectoryResult.empty();
        List<Path> paths;
        try {
            try (Stream<Path> stream = Files.walk(uploadDir)) {
                paths = stream.sorted(Comparator.reverseOrder()).toList();
            }
        } catch (IOException e) {
            if (issues != null) {
                issues.recordDeleteFailed(uploadId, e);
            }
            return new FileUploadPurgeDirectoryResult(0, 0, 0L, 1, false);
        }

        for (Path path : paths) {
            if (Files.isDirectory(path)) {
                if (!dryRun) {
                    try {
                        Files.delete(path);
                    } catch (IOException e) {
                        if (issues != null) {
                            issues.recordDeleteFailed(uploadId, e);
                        }
                        return new FileUploadPurgeDirectoryResult(
                                total.filesDeleted(),
                                total.chunksDeleted(),
                                total.bytesReclaimed(),
                                total.errors() + 1,
                                false);
                    }
                }
                continue;
            }

            FileUploadPurgeDirectoryResult fileResult = summarizePurgeFile(uploadId, path, issues);
            if (dryRun) {
                total = total.add(fileResult);
                continue;
            }
            try {
                Files.delete(path);
                total = total.add(fileResult);
            } catch (IOException e) {
                if (issues != null) {
                    issues.recordDeleteFailed(uploadId, e);
                }
                return new FileUploadPurgeDirectoryResult(
                        total.filesDeleted(),
                        total.chunksDeleted(),
                        total.bytesReclaimed(),
                        total.errors() + 1,
                        false);
            }
        }
        return total;
    }

    /** {@code receiveDir} is under {@code uploadsBase}/{device}/{uploadId}/...}; returns the {@code uploadId} segment. */
    private static Path findUploadDirectory(Path receiveDir, String uploadId) {
        Path current = receiveDir.toAbsolutePath().normalize();
        while (current != null) {
            if (uploadId.equals(current.getFileName().toString())) {
                return current;
            }
            current = current.getParent();
        }
        return null;
    }

    private static boolean isSafeUploadDirectory(Path uploadsBase, Path uploadDir, String uploadId) {
        if (uploadDir == null || !uploadId.equals(uploadDir.getFileName().toString())) {
            return false;
        }
        Path base = uploadsBase.toAbsolutePath().normalize();
        Path normalizedUploadDir = uploadDir.toAbsolutePath().normalize();
        Path parent = normalizedUploadDir.getParent();
        return normalizedUploadDir.startsWith(base)
                && parent != null
                && parent.startsWith(base)
                && !normalizedUploadDir.equals(base)
                && !parent.equals(base);
    }

    private static FileUploadPurgeDirectoryResult summarizePurgeFile(
            String uploadId, Path path, FileUploadPurgeRunIssues issues) {
        long bytes = 0L;
        try {
            bytes = Files.size(path);
        } catch (IOException e) {
            if (issues != null) {
                issues.recordSizeFailed(uploadId, e);
            }
        }
        String name = path.getFileName().toString();
        boolean isChunk = name.startsWith("chunk_");
        return new FileUploadPurgeDirectoryResult(isChunk ? 0 : 1, isChunk ? 1 : 0, bytes, 0, false);
    }
}
