package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadPurgeConstants;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.FileUploadLocalPurgeAuditService;
import com.snnsportmed.edgeapp.upload.FileUploadPurgeRunSummary;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class FileUploadLocalPurgeServiceImplTest {

    @TempDir
    Path uploadsRoot;

    @Mock
    private FileUploadRepository fileUploadRepository;

    @Mock
    private FileUploadLocalPurgeAuditService fileUploadLocalPurgeAuditService;

    private EdgeProperties edgeProperties;
    private FileUploadLocalPurgeServiceImpl service;

    @BeforeEach
    void setUp() {
        edgeProperties = new EdgeProperties();
        EdgeProperties.App app = new EdgeProperties.App();
        app.setBasePath(uploadsRoot.toString());
        app.setUploadsPath(uploadsRoot.toString());
        edgeProperties.setApp(app);
        EdgeProperties.FileUploadProperties fp = new EdgeProperties.FileUploadProperties();
        fp.setSingleThresholdBytes(1024);
        fp.setDefaultChunkSizeBytes(256);
        fp.setDiskSafetyBufferBytes(512);
        fp.setImageExtensions(List.of("jpg"));
        fp.setVideoExtensions(List.of("mp4"));
        fp.setLogExtensions(List.of("txt"));
        fp.setDicomExtensions(List.of("dcm"));
        fp.setAudioExtensions(List.of("mp3"));
        fp.setDocumentExtensions(List.of("pdf"));
        fp.setOtherExtensions(List.of("zip"));
        fp.setPathImages("/procedures/{uploadid}/images/");
        fp.setPathVideos("/procedures/{uploadid}/videos/");
        fp.setPathAudio("/procedures/{uploadid}/audio/");
        fp.setPathPdfs("/procedures/{uploadid}/pdfs/");
        fp.setPathTextAnnotations("/procedures/{uploadid}/text/");
        fp.setPathDocuments("/procedures/{uploadid}/docs/");
        fp.setPathDicom("/procedures/{uploadid}/dicom/{procedureid}/others/original/");
        fp.setPathServiceLog("/logs/service/{uploadid}/");
        fp.setPathAuditLog("/logs/audit/{uploadid}/");
        fp.setAllPaths(List.of(fp.getPathImages()));
        EdgeProperties.FileUploadPurgeProperties purge = new EdgeProperties.FileUploadPurgeProperties();
        purge.setCron("0 0 2 * * *");
        purge.setCronZone("UTC");
        purge.setRetentionDays(7);
        purge.setBatchSize(10);
        purge.setDryRun(false);
        fp.setPurge(purge);
        edgeProperties.setFileUploadProperties(fp);
        service =
                new FileUploadLocalPurgeServiceImpl(
                        edgeProperties, fileUploadRepository, fileUploadLocalPurgeAuditService);
    }

    @Test
    void runPurge_deletesChunkedArtifactsForEligibleRow() throws Exception {
        String uploadId = "purge-test-upload-id";
        String localPath = "/procedures/" + uploadId + "/videos/";
        Path receiveDir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve(localPath.substring(1))
                        .normalize();
        Files.createDirectories(receiveDir);
        Path chunk1 = receiveDir.resolve("chunk_1");
        Files.writeString(chunk1, "aaa");
        Path chunk2 = receiveDir.resolve("chunk_2");
        Files.writeString(chunk2, "bbbbbb");

        FileUpload row = eligibleRow(uploadId, localPath, FileUploadStrategy.CHUNKED.name().toLowerCase());
        stubEligibleBatch(row);
        stubEligibleBatchEmpty();

        FileUploadPurgeRunSummary summary = service.runPurge();

        assertThat(summary.scanned()).isEqualTo(1);
        assertThat(summary.chunksDeleted()).isEqualTo(2);
        assertThat(summary.errors()).isZero();
        assertThat(Files.exists(chunk1)).isFalse();
        assertThat(Files.exists(chunk2)).isFalse();
        assertThat(Files.exists(receiveDir)).isFalse();
        assertThat(Files.exists(receiveDir.getParent())).isFalse();
        verify(fileUploadRepository).markLocalDiskPurged(eq(1L), any(Instant.class));
        verify(fileUploadLocalPurgeAuditService)
                .recordPurgeRunCompleted(any(FileUploadPurgeRunSummary.class), any(Instant.class), eq(7));
    }

    @Test
    void runPurge_deletesAssembledFinalFileForCompletedChunkedRow() throws Exception {
        String uploadId = "purge-completed-chunked-id";
        String localPath = "/procedures/" + uploadId + "/videos/";
        Path receiveDir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve(localPath.substring(1))
                        .normalize();
        Files.createDirectories(receiveDir);
        // Completed chunked upload: /complete already assembled the final file and deleted all chunk_* files.
        Path finalFile = receiveDir.resolve("clip.mp4");
        Files.writeString(finalFile, "assembled-bytes");

        FileUpload row = eligibleRow(uploadId, localPath, FileUploadStrategy.CHUNKED.name().toLowerCase());
        stubEligibleBatch(row);
        stubEligibleBatchEmpty();

        FileUploadPurgeRunSummary summary = service.runPurge();

        assertThat(summary.scanned()).isEqualTo(1);
        assertThat(summary.filesDeleted()).isEqualTo(1);
        assertThat(summary.errors()).isZero();
        assertThat(Files.exists(finalFile)).isFalse();
        assertThat(Files.exists(receiveDir)).isFalse();
        verify(fileUploadRepository).markLocalDiskPurged(eq(1L), any(Instant.class));
    }

    @Test
    void runPurge_deletesEntireUploadIdFolderIncludingUnexpectedLeftovers() throws Exception {
        String uploadId = "purge-leftover-upload-id";
        String localPath = "/procedures/" + uploadId + "/videos/";
        Path uploadDir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve("procedures")
                        .resolve(uploadId)
                        .normalize();
        Path receiveDir = uploadDir.resolve("videos");
        Path strayDir = uploadDir.resolve("unexpected");
        Files.createDirectories(strayDir);
        Files.createDirectories(receiveDir);
        Files.writeString(receiveDir.resolve("clip.mp4"), "assembled-bytes");
        Files.writeString(receiveDir.resolve("chunk_5.part"), "orphan-temp");
        Files.writeString(strayDir.resolve("leftover.bin"), "leftover");

        FileUpload row = eligibleRow(uploadId, localPath, FileUploadStrategy.CHUNKED.name().toLowerCase());
        stubEligibleBatch(row);
        stubEligibleBatchEmpty();

        FileUploadPurgeRunSummary summary = service.runPurge();

        assertThat(summary.scanned()).isEqualTo(1);
        assertThat(summary.filesDeleted()).isEqualTo(2);
        assertThat(summary.chunksDeleted()).isEqualTo(1);
        assertThat(summary.errors()).isZero();
        assertThat(Files.exists(uploadDir)).isFalse();
        assertThat(Files.exists(uploadsRoot.resolve("tablet").resolve("procedures"))).isTrue();
        verify(fileUploadRepository).markLocalDiskPurged(eq(1L), any(Instant.class));
    }

    @Test
    void recordPurgeRunFailed_delegatesToAuditService() {
        service.recordPurgeRunFailed("disk full");

        verify(fileUploadLocalPurgeAuditService).recordPurgeRunFailed("disk full");
    }

    @Test
    void runPurge_dryRun_leavesFilesOnDisk() throws Exception {
        edgeProperties.getFileUploadProperties().getPurge().setDryRun(true);
        String uploadId = "dry-run-upload-id";
        String localPath = "/procedures/" + uploadId + "/videos/";
        Path receiveDir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve(localPath.substring(1));
        Files.createDirectories(receiveDir);
        Path chunk = receiveDir.resolve("chunk_1");
        Files.writeString(chunk, "x");

        FileUpload row = eligibleRow(uploadId, localPath, FileUploadStrategy.CHUNKED.name().toLowerCase());
        stubEligibleBatch(row);
        stubEligibleBatchEmpty();

        FileUploadPurgeRunSummary summary = service.runPurge();

        assertThat(summary.dryRun()).isTrue();
        assertThat(Files.exists(chunk)).isTrue();
        assertThat(Files.exists(receiveDir)).isTrue();
        assertThat(summary.chunksDeleted()).isEqualTo(1);
        verify(fileUploadRepository, never()).markLocalDiskPurged(any(), any());
    }

    @Test
    void runPurge_missingFileOnDisk_countsAsSuccessWithoutError() throws Exception {
        String uploadId = "missing-disk-upload-id";
        String localPath = "/procedures/" + uploadId + "/videos/";
        Path receiveDir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve(localPath.substring(1));
        Files.createDirectories(receiveDir);

        FileUpload row = eligibleRow(uploadId, localPath, FileUploadStrategy.CHUNKED.name().toLowerCase());
        stubEligibleBatch(row);
        stubEligibleBatchEmpty();

        FileUploadPurgeRunSummary summary = service.runPurge();

        assertThat(summary.scanned()).isEqualTo(1);
        assertThat(summary.errors()).isZero();
        assertThat(Files.exists(receiveDir)).isFalse();
        verify(fileUploadRepository).markLocalDiskPurged(eq(1L), any(Instant.class));
    }

    @Test
    void runPurge_deletesChunkedArtifactsForReceivedStatusRow() throws Exception {
        String uploadId = "purge-received-upload-id";
        String localPath = "/procedures/" + uploadId + "/videos/";
        Path receiveDir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve(localPath.substring(1))
                        .normalize();
        Files.createDirectories(receiveDir);
        Files.writeString(receiveDir.resolve("chunk_1"), "aaa");

        FileUpload row = eligibleRow(uploadId, localPath, FileUploadStrategy.CHUNKED.name().toLowerCase());
        row.setStatus(FileUploadStatus.RECEIVED.asDb());
        stubEligibleBatch(row);
        stubEligibleBatchEmpty();

        FileUploadPurgeRunSummary summary = service.runPurge();

        assertThat(summary.scanned()).isEqualTo(1);
        assertThat(summary.chunksDeleted()).isGreaterThan(0);
        assertThat(summary.errors()).isZero();
        verify(fileUploadRepository).markLocalDiskPurged(eq(1L), any(Instant.class));
    }

    @Test
    void runPurge_idempotent_secondRunDeletesNothing() throws Exception {
        String uploadId = "idempotent-upload-id";
        String localPath = "/procedures/" + uploadId + "/videos/";
        Path receiveDir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve(localPath.substring(1));
        Files.createDirectories(receiveDir);
        Files.writeString(receiveDir.resolve("chunk_1"), "a");

        FileUpload row = eligibleRow(uploadId, localPath, FileUploadStrategy.CHUNKED.name().toLowerCase());
        when(fileUploadRepository.findEligibleForLocalDiskPurge(
                        eq(FileUploadPurgeConstants.PURGE_ELIGIBLE_STATUSES),
                        any(Instant.class),
                        eq(0L),
                        any(Pageable.class)))
                .thenReturn(List.of(row))
                .thenReturn(List.of());
        stubEligibleBatchEmpty();

        service.runPurge();
        verify(fileUploadRepository).markLocalDiskPurged(eq(1L), any(Instant.class));

        FileUploadPurgeRunSummary second = service.runPurge();

        assertThat(second.scanned()).isZero();
        assertThat(second.chunksDeleted()).isZero();
        assertThat(second.errors()).isZero();
    }

    @Test
    void runPurge_missingReceiveDirectory_countsAsSkipped() {
        String uploadId = "already-purged-upload-id";
        String localPath = "/procedures/" + uploadId + "/videos/";
        Path receiveDir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve(localPath.substring(1));
        assertThat(Files.exists(receiveDir)).isFalse();

        FileUpload row = eligibleRow(uploadId, localPath, FileUploadStrategy.CHUNKED.name().toLowerCase());
        stubEligibleBatch(row);
        stubEligibleBatchEmpty();

        FileUploadPurgeRunSummary summary = service.runPurge();

        assertThat(summary.scanned()).isEqualTo(1);
        assertThat(summary.skipped()).isEqualTo(1);
        assertThat(summary.filesDeleted()).isZero();
        assertThat(summary.errors()).isZero();
        verify(fileUploadRepository).markLocalDiskPurged(eq(1L), any(Instant.class));
    }

    private void stubEligibleBatch(FileUpload row) {
        when(fileUploadRepository.findEligibleForLocalDiskPurge(
                        eq(FileUploadPurgeConstants.PURGE_ELIGIBLE_STATUSES),
                        any(Instant.class),
                        eq(0L),
                        any(Pageable.class)))
                .thenReturn(List.of(row));
    }

    private void stubEligibleBatchEmpty() {
        when(fileUploadRepository.findEligibleForLocalDiskPurge(
                        eq(FileUploadPurgeConstants.PURGE_ELIGIBLE_STATUSES),
                        any(Instant.class),
                        eq(1L),
                        any(Pageable.class)))
                .thenReturn(List.of());
    }

    private static FileUpload eligibleRow(String uploadId, String localPath, String strategy) {
        FileUpload row = new FileUpload();
        row.setId(1L);
        row.setUploadid(uploadId);
        row.setStatus(FileUploadStatus.COMPLETED.asDb());
        row.setUploadstrategy(strategy);
        row.setLocalpath(localPath);
        row.setUploadedbydevice("tablet");
        row.setFilename("clip.mp4");
        return row;
    }
}
