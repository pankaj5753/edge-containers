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
import com.snnsportmed.edgeapp.client.PresignedUrlRequest;
import com.snnsportmed.edgeapp.client.PresignedUrlResponse;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.FileUploadCloudTransferAuditService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
class FileUploadCloudTransferServiceImplTest {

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
    private FileUploadCloudTransferServiceImpl service;

    @BeforeEach
    void setUp() {
        edgeProperties = new EdgeProperties();
        EdgeProperties.App app = new EdgeProperties.App();
        app.setBasePath(uploadsRoot.toString());
        app.setUploadsPath(uploadsRoot.toString());
        edgeProperties.setApp(app);

        EdgeProperties.FileUploadProperties fp = new EdgeProperties.FileUploadProperties();
        fp.setSingleThresholdBytes(10_485_760L);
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
                new FileUploadCloudTransferServiceImpl(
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
    void processOne_completesHappyPath() throws Exception {
        String uploadId = "abc-upload";
        Path receiveDir =
                uploadsRoot
                        .resolve("tablet")
                        .resolve("procedures")
                        .resolve(uploadId)
                        .resolve("public")
                        .resolve("99")
                        .resolve("key")
                        .resolve("images")
                        .resolve("original");
        Files.createDirectories(receiveDir);
        Path localFile = receiveDir.resolve("photo.jpg");
        byte[] bytes = "jpeg-bytes".getBytes();
        Files.write(localFile, bytes);

        FileUpload row = buildRow(uploadId, bytes.length);
        row.setLocalpath("/procedures/" + uploadId + "/public/99/key/images/original/");
        row.setId(7L);

        when(cloudTransferPersistence.claimRow(7L)).thenReturn(true);
        when(fileUploadRepository.findById(7L)).thenReturn(Optional.of(row));
        when(presignedUrlClient.requestPresignedUrl(any()))
                .thenReturn(
                        new PresignedUrlResponse(
                                "single",
                                "https://s3.example/presigned",
                                "public/99/key/images/original/photo.jpg",
                                3600,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null));
        when(s3PutClient.putObject(
                        eq("https://s3.example/presigned"),
                        eq(localFile),
                        eq("image/jpeg"),
                        eq((long) bytes.length)))
                .thenReturn("etag-1");

        service.processOne(7L, edgeProperties.getFileUploadProperties().getTransfer(), 10_485_760L);

        ArgumentCaptor<PresignedUrlRequest> presignCaptor = ArgumentCaptor.forClass(PresignedUrlRequest.class);
        verify(presignedUrlClient).requestPresignedUrl(presignCaptor.capture());
        assertThat(presignCaptor.getValue().fileKey())
                .isEqualTo("public/99/key/images/original/photo.jpg");
        assertThat(presignCaptor.getValue().facilityId()).isEqualTo("FAC-TEST");
        assertThat(presignCaptor.getValue().region()).isEqualTo("us-east-2");
        assertThat(presignCaptor.getValue().s3BucketName()).isEqualTo("media-bucket");

        verify(cloudTransferPersistence)
                .completeRow(7L, "public/99/key/images/original/photo.jpg");
        verify(cloudTransferAuditService)
                .recordTransferCompleted(uploadId, "photo.jpg", "public/99/key/images/original/photo.jpg", "etag-1");
    }

    @Test
    void processOne_retriesOnPresignFailure() {
        FileUpload row = buildRow("retry-upload", 100);
        row.setId(9L);
        row.setRetrycount(0);

        when(cloudTransferPersistence.claimRow(9L)).thenReturn(true);
        when(fileUploadRepository.findById(9L)).thenReturn(Optional.of(row));

        service.processOne(9L, edgeProperties.getFileUploadProperties().getTransfer(), 10_485_760L);

        verify(cloudTransferPersistence).revertForRetry(9L, null);
        verify(cloudTransferAuditService).recordTransferRetry(eq("retry-upload"), eq("photo.jpg"), eq(1), any());
        verify(cloudTransferPersistence, never()).markFailed(any());
    }

    @Test
    void processOne_entersDeferredPhaseAfterFastRetriesExhausted() {
        FileUpload row = buildRow("deferred-upload", 100);
        row.setId(10L);
        row.setRetrycount(2);

        when(cloudTransferPersistence.claimRow(10L)).thenReturn(true);
        when(fileUploadRepository.findById(10L)).thenReturn(Optional.of(row));

        Instant before = Instant.now();
        service.processOne(10L, edgeProperties.getFileUploadProperties().getTransfer(), 10_485_760L);
        Instant after = Instant.now();

        ArgumentCaptor<Instant> nextRunCaptor = ArgumentCaptor.forClass(Instant.class);
        verify(cloudTransferPersistence).revertForRetry(eq(10L), nextRunCaptor.capture());
        Instant nextRunTime = nextRunCaptor.getValue();
        assertThat(nextRunTime).isAfterOrEqualTo(before.plus(12, ChronoUnit.HOURS));
        assertThat(nextRunTime).isBeforeOrEqualTo(after.plus(12, ChronoUnit.HOURS));
        verify(cloudTransferAuditService).recordTransferRetry(eq("deferred-upload"), eq("photo.jpg"), eq(3), any());
        verify(cloudTransferPersistence, never()).markFailed(any());
    }

    @Test
    void processOne_continuesDeferredPhaseOnFourthFailure() {
        FileUpload row = buildRow("deferred-upload-4", 100);
        row.setId(12L);
        row.setRetrycount(3);
        row.setNextruntime(Instant.now().minus(1, ChronoUnit.HOURS));

        when(cloudTransferPersistence.claimRow(12L)).thenReturn(true);
        when(fileUploadRepository.findById(12L)).thenReturn(Optional.of(row));

        service.processOne(12L, edgeProperties.getFileUploadProperties().getTransfer(), 10_485_760L);

        verify(cloudTransferPersistence).revertForRetry(eq(12L), any(Instant.class));
        verify(cloudTransferAuditService).recordTransferRetry(eq("deferred-upload-4"), eq("photo.jpg"), eq(4), any());
        verify(cloudTransferPersistence, never()).markFailed(any());
    }

    @Test
    void processOne_marksFailedOnTerminalRetryWithEnrichedAudit() {
        FileUpload row = buildRow("terminal-upload", 100);
        row.setId(11L);
        row.setRetrycount(6);
        row.setNextruntime(Instant.now().minus(1, ChronoUnit.HOURS));

        when(cloudTransferPersistence.claimRow(11L)).thenReturn(true);
        when(fileUploadRepository.findById(11L)).thenReturn(Optional.of(row));

        service.processOne(11L, edgeProperties.getFileUploadProperties().getTransfer(), 10_485_760L);

        String expectedLocalPath =
                uploadsRoot
                        .resolve("tablet")
                        .resolve("procedures")
                        .resolve("terminal-upload")
                        .resolve("photo.jpg")
                        .toString()
                        .replace('\\', '/');

        verify(cloudTransferPersistence).markFailed(11L);
        verify(cloudTransferAuditService)
                .recordTransferFailed(
                        eq("terminal-upload"), eq("photo.jpg"), eq(7), any(), eq(expectedLocalPath));
        verify(cloudTransferPersistence, never()).revertForRetry(anyLong(), any());
    }

    @Test
    void runTransferPass_revertsStaleClaimsBeforeLoadingCandidates() {
        when(cloudTransferPersistence.revertStaleClaims(any(Instant.class))).thenReturn(0);
        when(fileUploadRepository.findEligibleForSinglePutCloudTransfer(
                        any(), anyInt(), anyLong(), any(Instant.class), anyLong(), any(Pageable.class)))
                .thenReturn(List.of());

        service.runTransferPass();

        verify(cloudTransferPersistence).revertStaleClaims(any(Instant.class));
    }

    @Test
    void runTransferPass_skipsWhenDisabled() {
        edgeProperties.getFileUploadProperties().getTransfer().setEnabled(false);
        service.runTransferPass();
        verify(cloudTransferPersistence, never()).revertStaleClaims(any(Instant.class));
        verify(fileUploadRepository, never())
                .findEligibleForSinglePutCloudTransfer(
                        any(), anyInt(), anyLong(), any(Instant.class), anyLong(), any(Pageable.class));
    }

    private static FileUpload buildRow(String uploadId, int size) {
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("photo.jpg");
        row.setFiletype("image");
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
