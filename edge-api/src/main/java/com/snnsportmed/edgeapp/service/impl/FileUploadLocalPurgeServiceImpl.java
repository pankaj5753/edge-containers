package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadPurgeConstants;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.FileUploadLocalPurgeAuditService;
import com.snnsportmed.edgeapp.service.FileUploadLocalPurgeService;
import com.snnsportmed.edgeapp.upload.FileUploadPurgeDirectoryResult;
import com.snnsportmed.edgeapp.upload.FileUploadPurgeRunIssues;
import com.snnsportmed.edgeapp.upload.FileUploadPurgeRunSummary;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Local disk purge: reads eligible {@link FileUpload} rows, deletes files/chunks on disk only.
 * {@code skipped} counts rows where no deletes were attempted or needed (bad/missing path metadata, or receive
 * directory already absent e.g. purged on a prior run).
 */
@Service
@RequiredArgsConstructor
public class FileUploadLocalPurgeServiceImpl implements FileUploadLocalPurgeService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadLocalPurgeServiceImpl.class);
    private final EdgeProperties edgeProperties;
    private final FileUploadRepository fileUploadRepository;
    private final FileUploadLocalPurgeAuditService fileUploadLocalPurgeAuditService;

    @Override
    @Transactional
    public FileUploadPurgeRunSummary runPurge() {
        EdgeProperties.FileUploadPurgeProperties purge =
                edgeProperties.getFileUploadProperties().getPurge();
        boolean dryRun = purge.isDryRun();
        long started = System.currentTimeMillis();
        Instant cutoff = Instant.now().minus(purge.getRetentionDays(), ChronoUnit.DAYS);
        Path uploadsBase = Path.of(edgeProperties.getApp().getUploadsPath()).toAbsolutePath().normalize();

        int scanned = 0;
        int filesDeleted = 0;
        int chunksDeleted = 0;
        long bytesReclaimed = 0L;
        int skipped = 0;
        int errors = 0;
        long lastId = 0L;
        List<PurgeUploadConsoleDetail> uploadDetails = new ArrayList<>();
        FileUploadPurgeRunIssues runIssues = new FileUploadPurgeRunIssues();

        log.info(
                "{} run_started dry_run={} retention_days={} cutoff={} batch_size={}",
                FileUploadPurgeConstants.LOG_UPLOAD_PURGE,
                dryRun,
                purge.getRetentionDays(),
                cutoff,
                purge.getBatchSize());

        while (true) {
            List<FileUpload> batch =
                    fileUploadRepository.findEligibleForLocalDiskPurge(
                            FileUploadPurgeConstants.PURGE_ELIGIBLE_STATUSES,
                            cutoff,
                            lastId,
                            PageRequest.of(0, purge.getBatchSize()));
            if (batch.isEmpty()) {
                break;
            }
            for (FileUpload row : batch) {
                scanned++;
                lastId = row.getId();
                PurgeRowOutcome outcome = purgeOneRow(uploadsBase, row, dryRun, runIssues);
                filesDeleted += outcome.result().filesDeleted();
                chunksDeleted += outcome.result().chunksDeleted();
                bytesReclaimed += outcome.result().bytesReclaimed();
                errors += outcome.result().errors();
                if (outcome.skipped()) {
                    skipped++;
                }
                if (outcome.hadDiskDeletes()) {
                    uploadDetails.add(
                            new PurgeUploadConsoleDetail(
                                    row.getUploadid(),
                                    row.getId(),
                                    outcome.result().filesDeleted(),
                                    outcome.result().chunksDeleted(),
                                    outcome.result().bytesReclaimed()));
                }
                if (outcome.shouldMarkLocalDiskPurged(dryRun)) {
                    fileUploadRepository.markLocalDiskPurged(row.getId(), Instant.now());
                }
            }
            log.info(
                    "{} batch_complete scanned_so_far={} last_id={}",
                    FileUploadPurgeConstants.LOG_UPLOAD_PURGE,
                    scanned,
                    lastId);
        }

        long durationMs = System.currentTimeMillis() - started;
        FileUploadPurgeRunSummary summary =
                new FileUploadPurgeRunSummary(
                        dryRun, durationMs, scanned, filesDeleted, chunksDeleted, bytesReclaimed, skipped, errors);
        logRunFinishedSummary(summary, purge.getRetentionDays(), cutoff, uploadDetails, runIssues);
        fileUploadLocalPurgeAuditService.recordPurgeRunCompleted(summary, cutoff, purge.getRetentionDays());
        return summary;
    }

    @Override
    public void recordPurgeRunFailed(String detail) {
        fileUploadLocalPurgeAuditService.recordPurgeRunFailed(detail);
    }

    private PurgeRowOutcome purgeOneRow(
            Path uploadsBase, FileUpload row, boolean dryRun, FileUploadPurgeRunIssues runIssues) {
        String uploadId = row.getUploadid();
        if (!StringUtils.hasText(row.getLocalpath())) {
            runIssues.recordSkipNoLocalPath(uploadId);
            return new PurgeRowOutcome(FileUploadPurgeDirectoryResult.empty(), true, true);
        }
        try {
            Path receiveDir =
                    FileUploadStorageSupport.resolveReceiveDirectory(
                            uploadsBase, row.getUploadedbydevice(), row.getLocalpath());
            FileUploadPurgeDirectoryResult disk =
                    FileUploadStorageSupport.purgeReceiveDirectoryArtifacts(
                            uploadId,
                            uploadsBase,
                            receiveDir,
                            dryRun,
                            runIssues);
            return new PurgeRowOutcome(disk, disk.noDeletesNeeded(), false);
        } catch (BaseException e) {
            runIssues.recordSkipInvalidPath(uploadId, e.getMessage());
            return new PurgeRowOutcome(FileUploadPurgeDirectoryResult.empty(), true, true);
        }
    }

    private record PurgeRowOutcome(FileUploadPurgeDirectoryResult result, boolean skipped, boolean metadataSkip) {

        boolean hadDiskDeletes() {
            return result.filesDeleted() > 0 || result.chunksDeleted() > 0 || result.bytesReclaimed() > 0L;
        }

        /** Live run only; not for dry-run or rows we could not resolve to a receive directory. */
        boolean shouldMarkLocalDiskPurged(boolean dryRun) {
            return !dryRun && !metadataSkip && result.errors() == 0;
        }
    }

    /** Per-upload breakdown included only in {@code run_finished} console logs (not audit DB). */
    private record PurgeUploadConsoleDetail(
            String uploadId, long fileUploadRowId, int filesDeleted, int chunksDeleted, long bytesReclaimed) {}

    private static final String LOG_SECTION_SEP = " || ";

    /** Single-line INFO log for run summary (audit DB unchanged). Newlines split in CloudWatch/docker logs. */
    private void logRunFinishedSummary(
            FileUploadPurgeRunSummary summary,
            int retentionDays,
            Instant cutoff,
            List<PurgeUploadConsoleDetail> uploadDetails,
            FileUploadPurgeRunIssues runIssues) {
        String p = FileUploadPurgeConstants.LOG_UPLOAD_PURGE;
        String mode = summary.dryRun() ? "DRY_RUN (no files removed)" : "LIVE";
        String message =
                p
                        + " run_finished ("
                        + mode
                        + ")"
                        + LOG_SECTION_SEP
                        + "config: dry_run="
                        + summary.dryRun()
                        + " retention_days="
                        + retentionDays
                        + " cutoff="
                        + cutoff
                        + LOG_SECTION_SEP
                        + "timing: duration_ms="
                        + summary.durationMs()
                        + " scanned="
                        + summary.scanned()
                        + " skipped="
                        + summary.skipped()
                        + " errors="
                        + summary.errors()
                        + LOG_SECTION_SEP
                        + "disk: files_deleted="
                        + summary.filesDeleted()
                        + " chunks_deleted="
                        + summary.chunksDeleted()
                        + " bytes_reclaimed="
                        + summary.bytesReclaimed()
                        + " ("
                        + formatHumanBytes(summary.bytesReclaimed())
                        + ")"
                        + LOG_SECTION_SEP
                        + formatDeletedSummaryLine(uploadDetails, summary.dryRun());
        log.info("{}", message);
        logAggregatedRunIssues(p, runIssues);
    }

    private static String formatDeletedSummaryLine(List<PurgeUploadConsoleDetail> uploadDetails, boolean dryRun) {
        if (uploadDetails.isEmpty()) {
            return "deleted | none this run";
        }
        String label = dryRun ? "would_delete" : "deleted";
        return label
                + " | count="
                + uploadDetails.size()
                + " upload_ids="
                + formatUploadIds(uploadDetails)
                + " purge_by_upload="
                + formatPurgeByUpload(uploadDetails);
    }

    private static String formatUploadIds(List<PurgeUploadConsoleDetail> details) {
        return details.stream().map(PurgeUploadConsoleDetail::uploadId).collect(Collectors.joining(",", "[", "]"));
    }

    private static String formatPurgeByUpload(List<PurgeUploadConsoleDetail> details) {
        return details.stream()
                .map(
                        d ->
                                d.uploadId()
                                        + "{file_upload_id="
                                        + d.fileUploadRowId()
                                        + ",files="
                                        + d.filesDeleted()
                                        + ",chunks="
                                        + d.chunksDeleted()
                                        + ",bytes="
                                        + d.bytesReclaimed()
                                        + "}")
                .collect(Collectors.joining(";", "[", "]"));
    }

    /** Single-line WARN log when any issue type occurred (newlines split in CloudWatch/docker logs). */
    private void logAggregatedRunIssues(String p, FileUploadPurgeRunIssues runIssues) {
        if (!runIssues.hasAny()) {
            return;
        }
        StringBuilder message = new StringBuilder();
        message.append(p).append(" issues | warnings (non-fatal unless delete_failed)");
        appendIssueIdsLine(message, p, "missing_directory", runIssues.missingDirectory());
        appendIssueIdsLine(message, p, "file_already_missing", runIssues.filesAlreadyMissing());
        appendIssueIdsLine(message, p, "skip_no_local_path", runIssues.skipNoLocalPath());
        appendIssueReasonsLine(message, p, "skip_invalid_path", runIssues.skipInvalidPath());
        appendIssueIdsLine(message, p, "directory_not_empty", runIssues.directoryNotEmpty());
        appendIssueReasonsLine(message, p, "size_failed", runIssues.sizeFailed());
        appendIssueReasonsLine(message, p, "list_chunks_failed", runIssues.listChunksFailed());
        appendIssueReasonsLine(message, p, "delete_failed", runIssues.deleteFailed());
        log.warn("{}", message);
    }

    private void appendIssueIdsLine(StringBuilder message, String p, String issueType, Set<String> uploadIds) {
        if (uploadIds.isEmpty()) {
            return;
        }
        message
                .append(LOG_SECTION_SEP)
                .append(p)
                .append(" issues | ")
                .append(issueType)
                .append(" count=")
                .append(uploadIds.size())
                .append(" upload_ids=")
                .append(FileUploadPurgeRunIssues.formatUploadIds(uploadIds));
    }

    private void appendIssueReasonsLine(
            StringBuilder message, String p, String issueType, Map<String, String> uploadIdToReason) {
        if (uploadIdToReason.isEmpty()) {
            return;
        }
        message
                .append(LOG_SECTION_SEP)
                .append(p)
                .append(" issues | ")
                .append(issueType)
                .append(" count=")
                .append(uploadIdToReason.size())
                .append(" upload_ids=")
                .append(FileUploadPurgeRunIssues.formatUploadIdsWithReasons(uploadIdToReason));
    }

    private static String formatHumanBytes(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        double value = bytes;
        String[] units = {"B", "KiB", "MiB", "GiB", "TiB"};
        int unit = 0;
        while (value >= 1024d && unit < units.length - 1) {
            value /= 1024d;
            unit++;
        }
        return unit == 0 ? bytes + " B" : String.format("%.1f %s", value, units[unit]);
    }
}
