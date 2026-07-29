package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.snnsportmed.edgeapp.client.FileUploadPresignedUrlClient;
import com.snnsportmed.edgeapp.client.FileUploadS3PutClient;
import com.snnsportmed.edgeapp.client.PresignedUrlCompleteRequest;
import com.snnsportmed.edgeapp.client.PresignedUrlPart;
import com.snnsportmed.edgeapp.client.PresignedUrlRequest;
import com.snnsportmed.edgeapp.client.PresignedUrlResponse;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.exception.CloudTransferException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.FileUploadCloudTransferAuditService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class FileUploadMultipartCloudTransferServiceImplTest {

    private static final long THRESHOLD_BYTES = 100L;

    @TempDir
    Path uploadsRoot;

    @Mock
    private FileUploadRepository fileUploadRepository;

    @Mock
    private FileUploadPresignedUrlClient presignedUrlClient;

    @Mock
    private FileUploadS3PutClient s3PutClient;

    @Mock
    private FileUploadCloudTransferAuditService cloudTransferAuditService;

    @Mock
    private FileUploadCloudTransferPersistence cloudTransferPersistence;

    private EdgeProperties edgeProperties;
    private FileUploadMultipartCloudTransferServiceImpl service;

    @BeforeEach
    void setUp() {
        edgeProperties = new EdgeProperties();
        EdgeProperties.App app = new EdgeProperties.App();
        app.setBasePath(uploadsRoot.toString());
        app.setUploadsPath(uploadsRoot.toString());
        edgeProperties.setApp(app);

        EdgeProperties.FileUploadProperties fp = new EdgeProperties.FileUploadProperties();
        fp.setSingleThresholdBytes(THRESHOLD_BYTES);
        fp.setFileTypeLog("log");
        fp.setS3BucketCloudMedia("media-bucket");
        fp.setS3BucketCloudLogs("logs-bucket");
        EdgeProperties.FileUploadTransferProperties transfer = new EdgeProperties.FileUploadTransferProperties();
        transfer.setEnabled(true);
        transfer.setMaxRetries(3);
        transfer.setDeferredRetryAttempts(4);
        transfer.setDeferredRetryIntervalHours(12);
        transfer.setMaxConcurrent(2);
        transfer.setTimeoutSeconds(120);
        transfer.setStaleClaimMinutes(15);
        fp.setTransfer(transfer);
        edgeProperties.setFileUploadProperties(fp);
        edgeProperties.setFacilityId("FAC-TEST");
        EdgeProperties.Cloud cloud = new EdgeProperties.Cloud();
        cloud.setBaseUrl("https://example.test");
        cloud.setS3Region("us-east-2");
        edgeProperties.setCloud(cloud);

        FileUploadCloudTransferRowSupport rowSupport = new FileUploadCloudTransferRowSupport(edgeProperties);
        FileUploadCloudTransferFailureHandler failureHandler =
                new FileUploadCloudTransferFailureHandler(
                        cloudTransferPersistence, cloudTransferAuditService, rowSupport);

        service =
                new FileUploadMultipartCloudTransferServiceImpl(
                        edgeProperties,
                        fileUploadRepository,
                        presignedUrlClient,
                        s3PutClient,
                        cloudTransferAuditService,
                        cloudTransferPersistence,
                        rowSupport,
                        failureHandler);
    }

    @Test
    void processOne_completesMultipartHappyPath() throws Exception {
        String uploadId = "large-upload";
        Path receiveDir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve("procedures")
                        .resolve(uploadId)
                        .resolve("public")
                        .resolve("99")
                        .resolve("key")
                        .resolve("videos")
                        .resolve("original");
        Files.createDirectories(receiveDir);
        Path localFile = receiveDir.resolve("clip.mp4");
        byte[] bytes = new byte[250];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) i;
        }
        Files.write(localFile, bytes);

        FileUpload row = buildRow(uploadId, bytes.length, "clip.mp4", "video");
        row.setLocalpath("/procedures/" + uploadId + "/public/99/key/videos/original/");
        row.setId(21L);

        when(cloudTransferPersistence.claimRow(21L)).thenReturn(true);
        when(fileUploadRepository.findById(21L)).thenReturn(Optional.of(row));
        when(presignedUrlClient.requestPresignedUrl(any()))
                .thenReturn(
                        new PresignedUrlResponse(
                                "multipart",
                                null,
                                "public/99/key/videos/original/clip.mp4",
                                3600,
                                "s3-multipart-id",
                                (long) bytes.length,
                                128L,
                                2,
                                List.of(
                                        new PresignedUrlPart(1, 128L, "https://s3.example/part-1"),
                                        new PresignedUrlPart(2, 122L, "https://s3.example/part-2")),
                                null));
        when(s3PutClient.putPart(
                        eq("https://s3.example/part-1"),
                        eq(localFile),
                        eq(0L),
                        eq(128L),
                        eq("video/mp4"),
                        eq(1)))
                .thenReturn("etag-part-1");
        when(s3PutClient.putPart(
                        eq("https://s3.example/part-2"),
                        eq(localFile),
                        eq(128L),
                        eq(122L),
                        eq("video/mp4"),
                        eq(2)))
                .thenReturn("etag-part-2");
        when(presignedUrlClient.completeMultipartUpload(any()))
                .thenReturn(
                        new PresignedUrlResponse(
                                "multipart",
                                null,
                                "public/99/key/videos/original/clip.mp4",
                                null,
                                "s3-multipart-id",
                                null,
                                null,
                                null,
                                null,
                                null));

        service.processOne(21L, edgeProperties.getFileUploadProperties().getTransfer(), THRESHOLD_BYTES);

        ArgumentCaptor<PresignedUrlRequest> presignCaptor = ArgumentCaptor.forClass(PresignedUrlRequest.class);
        verify(presignedUrlClient).requestPresignedUrl(presignCaptor.capture());
        assertThat(presignCaptor.getValue().region()).isEqualTo("us-east-2");
        assertThat(presignCaptor.getValue().fileSizeBytes()).isEqualTo(bytes.length);

        ArgumentCaptor<PresignedUrlCompleteRequest> completeCaptor =
                ArgumentCaptor.forClass(PresignedUrlCompleteRequest.class);
        verify(presignedUrlClient).completeMultipartUpload(completeCaptor.capture());
        assertThat(completeCaptor.getValue().multipartComplete()).isTrue();
        assertThat(completeCaptor.getValue().uploadId()).isEqualTo("s3-multipart-id");
        assertThat(completeCaptor.getValue().parts()).hasSize(2);

        verify(cloudTransferPersistence).completeRow(21L, "public/99/key/videos/original/clip.mp4");
        verify(cloudTransferAuditService)
                .recordTransferCompleted(
                        uploadId, "clip.mp4", "public/99/key/videos/original/clip.mp4", "etag-part-2");
    }

    @Test
    void processOne_retriesOnMultipartPartFailure() throws Exception {
        String uploadId = "part-fail-upload";
        Path receiveDir =
                uploadsRoot.resolve("tablet").resolve("procedures").resolve(uploadId);
        Files.createDirectories(receiveDir);
        Path localFile = receiveDir.resolve("clip.mp4");
        byte[] bytes = new byte[250];
        Files.write(localFile, bytes);

        FileUpload row = buildRow(uploadId, bytes.length, "clip.mp4", "video");
        row.setId(22L);
        row.setRetrycount(0);

        when(cloudTransferPersistence.claimRow(22L)).thenReturn(true);
        when(fileUploadRepository.findById(22L)).thenReturn(Optional.of(row));
        when(presignedUrlClient.requestPresignedUrl(any()))
                .thenReturn(
                        new PresignedUrlResponse(
                                "multipart",
                                null,
                                "clip.mp4",
                                3600,
                                "s3-multipart-id",
                                (long) bytes.length,
                                128L,
                                2,
                                List.of(
                                        new PresignedUrlPart(1, 128L, "https://s3.example/part-1"),
                                        new PresignedUrlPart(2, 122L, "https://s3.example/part-2")),
                                null));
        when(s3PutClient.putPart(any(), any(), anyLong(), anyLong(), any(), anyInt()))
                .thenThrow(CloudTransferException.s3MultipartPartFailed(2, 408, "connection timeout"));

        service.processOne(22L, edgeProperties.getFileUploadProperties().getTransfer(), THRESHOLD_BYTES);

        verify(cloudTransferPersistence).revertForRetry(22L, null);
        verify(cloudTransferAuditService).recordTransferRetry(eq(uploadId), eq("clip.mp4"), eq(1), any());
        verify(presignedUrlClient, never()).completeMultipartUpload(any());
        verify(cloudTransferPersistence, never()).markFailed(any());
    }

    @Test
    void runTransferPass_loadsMultipartCandidates() {
        when(cloudTransferPersistence.revertStaleClaims(any(Instant.class))).thenReturn(0);
        when(fileUploadRepository.findEligibleForMultipartCloudTransfer(
                        any(), anyInt(), anyLong(), any(Instant.class), anyLong(), any(Pageable.class)))
                .thenReturn(List.of());

        service.runTransferPass();

        verify(fileUploadRepository)
                .findEligibleForMultipartCloudTransfer(
                        eq(FileUploadStatus.TRANSFER_PENDING.asDb()),
                        eq(FileUploadStatus.EXTERNAL_UPLOAD_CLOUD),
                        eq(THRESHOLD_BYTES),
                        any(Instant.class),
                        eq(0L),
                        any(Pageable.class));
    }

    private static FileUpload buildRow(String uploadId, int size, String filename, String fileType) {
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename(filename);
        row.setFiletype(fileType);
        row.setFilesizebytes((long) size);
        row.setUploadedbydevice("tablet");
        row.setLocalpath("/procedures/" + uploadId + "/");
        row.setS3bucket("media-bucket");
        row.setStatus(FileUploadStatus.TRANSFER_PENDING.asDb());
        row.setExternaluploadrequired(FileUploadStatus.EXTERNAL_UPLOAD_CLOUD);
        row.setRetrycount(0);
        return row;
    }
}
