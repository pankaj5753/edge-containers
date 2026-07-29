package com.snnsportmed.edgeapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.response.FileUploadStatusResponse;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class FileUploadStatusQueryServiceImplTest {

    @Mock
    private EdgeProperties edgeProperties;

    @Mock
    private FileUploadRepository fileUploadRepository;

    @InjectMocks
    private FileUploadStatusQueryServiceImpl service;

    @Test
    void getStatus_responseUploadId_comesFromDbRowNotPathParam() {
        String pathUploadId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
        String dbUploadId = "8e4b0c3f-2d5e-4f6a-9b7c-0d1e2f3a4b5c";
        FileUpload row = singleRow(dbUploadId);
        row.setStatus(FileUploadStatus.INITIATED.asDb());

        when(fileUploadRepository.findByUploadid(pathUploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(pathUploadId, req);

        assertThat(resp.getUploadId()).isEqualTo(dbUploadId);
        assertThat(resp.getUploadId()).isNotEqualTo(pathUploadId);
    }

    @Test
    void getStatus_unknownUpload_throwsNotFound() {
        String uploadId = UUID.randomUUID().toString();
        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.empty());

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        assertThatThrownBy(() -> service.getStatus(uploadId, req))
                .isInstanceOf(BaseException.class)
                .satisfies(
                        ex -> {
                            BaseException be = (BaseException) ex;
                            assertThat(be.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                            assertThat(be.getErrorCode())
                                    .isEqualTo(FileUploadConstants.ERROR_CODE_UPLOAD_NOT_FOUND);
                            assertThat(be.getMessage()).isEqualTo(FileUploadConstants.messageUploadNotFound());
                        });
    }

    @Test
    void getStatus_chunkedInitiated_omitsChunkFields() {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, "/procedures/" + uploadId + "/path/");
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setProcedureid("234234");
        row.setReceivedchunks(0);
        row.setTotalchunks(65);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.INITIATED.asDb());
        assertThat(resp.getFileName()).isEqualTo("part.bin");
        assertThat(resp.getProcedureId()).isEqualTo("234234");
        assertThat(resp.getStrategy()).isEqualTo("chunked");
        assertThat(resp.getChunksReceived()).isNull();
        assertThat(resp.getTotalChunks()).isNull();
        assertThat(resp.getChunkListReceived()).isNull();
    }

    @Test
    void getStatus_chunkedReceived_includesChunkCountsOnly() {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, "/procedures/" + uploadId + "/path/");
        row.setStatus(FileUploadStatus.RECEIVED.asDb());
        row.setReceivedchunks(2);
        row.setTotalchunks(10);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getUploadId()).isEqualTo(uploadId);
        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.RECEIVED.asDb());
        assertThat(resp.getFileName()).isEqualTo("part.bin");
        assertThat(resp.getProcedureId()).isEqualTo("");
        assertThat(resp.getStrategy()).isEqualTo("chunked");
        assertThat(resp.getChunksReceived()).isEqualTo(2);
        assertThat(resp.getTotalChunks()).isEqualTo(10);
        assertThat(resp.getChunkListReceived()).isNull();
    }

    @Test
    void getStatus_chunkedReceiving_includesMetadataAndChunkList(@TempDir Path root) throws Exception {
        String uploadId = UUID.randomUUID().toString();
        String localPath = "/procedures/" + uploadId + "/public/100/key/chunk_test/";
        Path receiveDir =
                FileUploadStorageSupport.resolveReceiveDirectory(
                        root.toAbsolutePath().normalize(), "tablet", localPath);
        Files.createDirectories(receiveDir);
        for (int i = 1; i <= 3; i++) {
            Files.writeString(receiveDir.resolve("chunk_" + i), "x");
        }

        stubEdge(root);

        FileUpload row = chunkedRow(uploadId, localPath);
        row.setStatus(FileUploadStatus.RECEIVING.asDb());
        row.setProcedureid("100");
        row.setReceivedchunks(3);
        row.setTotalchunks(50);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.RECEIVING.asDb());
        assertThat(resp.getFileName()).isEqualTo("part.bin");
        assertThat(resp.getProcedureId()).isEqualTo("100");
        assertThat(resp.getStrategy()).isEqualTo("chunked");
        assertThat(resp.getChunksReceived()).isEqualTo(3);
        assertThat(resp.getTotalChunks()).isEqualTo(50);
        assertThat(resp.getChunkListReceived()).containsExactly(1, 2, 3);
    }

    @Test
    void getStatus_singleInitiated_omitsChunkFields() {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = singleRow(uploadId);
        row.setStatus(FileUploadStatus.INITIATED.asDb());
        row.setProcedureid("100");

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.INITIATED.asDb());
        assertThat(resp.getFileName()).isEqualTo("clip.mp4");
        assertThat(resp.getProcedureId()).isEqualTo("100");
        assertThat(resp.getStrategy()).isEqualTo("single");
        assertThat(resp.getChunksReceived()).isNull();
        assertThat(resp.getTotalChunks()).isNull();
        assertThat(resp.getChunkListReceived()).isNull();
    }

    @Test
    void getStatus_localOnly_returnsBaseFieldsOnly() {
        String uploadId = UUID.randomUUID().toString();
        Instant receivedAt = Instant.parse("2026-06-10T14:32:00Z");
        FileUpload row = singleRow(uploadId);
        row.setStatus(FileUploadStatus.LOCAL_ONLY.asDb());
        row.setProcedureid("234234");
        row.setReceivedat(receivedAt);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.LOCAL_ONLY.asDb());
        assertThat(resp.getUploadId()).isEqualTo(uploadId);
        assertThat(resp.getFileName()).isEqualTo("clip.mp4");
        assertThat(resp.getProcedureId()).isEqualTo("234234");
        assertThat(resp.getStrategy()).isNull();
        assertThat(resp.getReceivedAt()).isNull();
        assertThat(resp.getChunksReceived()).isNull();
        assertThat(resp.getTotalChunks()).isNull();
    }

    @Test
    void getStatus_transferPending_returnsBaseFieldsOnly() {
        String uploadId = UUID.randomUUID().toString();
        Instant receivedAt = Instant.parse("2026-06-10T14:32:00Z");
        FileUpload row = chunkedRow(uploadId, "/procedures/" + uploadId + "/path/");
        row.setStatus(FileUploadStatus.TRANSFER_PENDING.asDb());
        row.setProcedureid("234234");
        row.setReceivedchunks(50);
        row.setTotalchunks(50);
        row.setReceivedat(receivedAt);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.TRANSFER_PENDING.asDb());
        assertThat(resp.getUploadId()).isEqualTo(uploadId);
        assertThat(resp.getFileName()).isEqualTo("part.bin");
        assertThat(resp.getProcedureId()).isEqualTo("234234");
        assertThat(resp.getStrategy()).isNull();
        assertThat(resp.getReceivedAt()).isNull();
        assertThat(resp.getChunksReceived()).isNull();
        assertThat(resp.getTotalChunks()).isNull();
        assertThat(resp.getChunkListReceived()).isNull();
    }

    @Test
    void getStatus_completed_omitsStrategyAndChunkFields() {
        String uploadId = UUID.randomUUID().toString();
        Instant completedAt = Instant.parse("2026-06-10T15:00:00Z");
        FileUpload row = singleRow(uploadId);
        row.setStatus(FileUploadStatus.COMPLETED.asDb());
        row.setS3key("procedures/100/clip.mp4");
        row.setCompletedat(completedAt);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.COMPLETED.asDb());
        assertThat(resp.getFileName()).isEqualTo("clip.mp4");
        assertThat(resp.getCloudS3Key()).isEqualTo("procedures/100/clip.mp4");
        assertThat(resp.getCompletedAt()).isEqualTo(completedAt.toString());
        assertThat(resp.getStrategy()).isNull();
        assertThat(resp.getChunksReceived()).isNull();
        assertThat(resp.getTotalChunks()).isNull();
    }

    @Test
    void getStatus_completed_nullS3KeyAndCompletedAt_returnsEmptyStrings() {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = singleRow(uploadId);
        row.setStatus(FileUploadStatus.COMPLETED.asDb());

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getCloudS3Key()).isEqualTo("");
        assertThat(resp.getCompletedAt()).isEqualTo("");
    }

    @Test
    void getStatus_transferInProgress_single_includesTransferStartedAtWithoutStrategyOrChunks() {
        String uploadId = UUID.randomUUID().toString();
        Instant updatedAt = Instant.parse("2026-06-10T14:32:00Z");
        FileUpload row = singleRow(uploadId);
        row.setStatus(FileUploadStatus.TRANSFER_INPROGRESS.asDb());
        row.setProcedureid("100");
        ReflectionTestUtils.setField(row, "updatedAt", updatedAt);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.TRANSFER_INPROGRESS.asDb());
        assertThat(resp.getFileName()).isEqualTo("clip.mp4");
        assertThat(resp.getProcedureId()).isEqualTo("100");
        assertThat(resp.getTransferStartedAt()).isEqualTo(updatedAt.toString());
        assertThat(resp.getStrategy()).isNull();
        assertThat(resp.getChunksReceived()).isNull();
        assertThat(resp.getTotalChunks()).isNull();
    }

    @Test
    void getStatus_transferInProgress_chunked_sameShapeAsSingle() {
        String uploadId = UUID.randomUUID().toString();
        Instant updatedAt = Instant.parse("2026-06-10T14:32:00Z");
        FileUpload row = chunkedRow(uploadId, "/procedures/" + uploadId + "/path/");
        row.setStatus(FileUploadStatus.TRANSFER_INPROGRESS.asDb());
        row.setProcedureid("100");
        ReflectionTestUtils.setField(row, "updatedAt", updatedAt);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.TRANSFER_INPROGRESS.asDb());
        assertThat(resp.getFileName()).isEqualTo("part.bin");
        assertThat(resp.getProcedureId()).isEqualTo("100");
        assertThat(resp.getTransferStartedAt()).isEqualTo(updatedAt.toString());
        assertThat(resp.getStrategy()).isNull();
        assertThat(resp.getChunkListReceived()).isNull();
    }

    @Test
    void getStatus_transferInProgress_nullUpdatedAt_returnsEmptyTransferStartedAt() {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = singleRow(uploadId);
        row.setStatus(FileUploadStatus.TRANSFER_INPROGRESS.asDb());

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getTransferStartedAt()).isEqualTo("");
    }

    @Test
    void getStatus_singleStrategyReceived_returnsStrategyWithoutChunkFields() {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = singleRow(uploadId);
        row.setStatus(FileUploadStatus.RECEIVED.asDb());

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getUploadId()).isEqualTo(uploadId);
        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.RECEIVED.asDb());
        assertThat(resp.getStrategy()).isEqualTo("single");
        assertThat(resp.getChunkListReceived()).isNull();
        assertThat(resp.getChunksReceived()).isNull();
        assertThat(resp.getTotalChunks()).isNull();
    }

    @Test
    void getStatus_failed_single_returnsRetryCountWithoutStrategyOrChunks() {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = singleRow(uploadId);
        row.setStatus(FileUploadStatus.FAILED.asDb());
        row.setProcedureid("234234");
        row.setRetrycount(1);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
        assertThat(resp.getUploadId()).isEqualTo(uploadId);
        assertThat(resp.getFileName()).isEqualTo("clip.mp4");
        assertThat(resp.getProcedureId()).isEqualTo("234234");
        assertThat(resp.getRetryCount()).isEqualTo(1);
        assertThat(resp.getStrategy()).isNull();
        assertThat(resp.getChunksReceived()).isNull();
        assertThat(resp.getTotalChunks()).isNull();
        assertThat(resp.getChunkListReceived()).isNull();
    }

    @Test
    void getStatus_failed_chunked_returnsRetryCountWithoutStrategyOrChunks() {
        String uploadId = UUID.randomUUID().toString();
        FileUpload row = chunkedRow(uploadId, "/procedures/" + uploadId + "/path/");
        row.setStatus(FileUploadStatus.FAILED.asDb());
        row.setProcedureid("234234");
        row.setReceivedchunks(10);
        row.setTotalchunks(65);
        row.setRetrycount(2);

        when(fileUploadRepository.findByUploadid(uploadId)).thenReturn(Optional.of(row));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(FileUploadConstants.AUTHORIZATION_HEADER, "Bearer test-token");

        FileUploadStatusResponse resp = service.getStatus(uploadId, req);

        assertThat(resp.getStatus()).isEqualTo(FileUploadStatus.FAILED.asDb());
        assertThat(resp.getRetryCount()).isEqualTo(2);
        assertThat(resp.getStrategy()).isNull();
        assertThat(resp.getChunksReceived()).isNull();
        assertThat(resp.getTotalChunks()).isNull();
        assertThat(resp.getChunkListReceived()).isNull();
    }

    private void stubEdge(Path uploadsRoot) {
        EdgeProperties.App app = new EdgeProperties.App();
        app.setBasePath(uploadsRoot.resolve("base").toString());
        app.setUploadsPath(uploadsRoot.toAbsolutePath().normalize().toString());
        when(edgeProperties.getApp()).thenReturn(app);
    }

    private static FileUpload chunkedRow(String uploadId, String localPath) {
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("part.bin");
        row.setFiletype("log");
        row.setFilesizebytes(1000L);
        row.setContentHash("");
        row.setUploadstrategy(FileUploadStrategy.CHUNKED.name().toLowerCase());
        row.setExternaluploadrequired(0);
        row.setRetrycount(0);
        row.setUploadedbydevice("tablet");
        row.setLocalpath(localPath);
        return row;
    }

    private static FileUpload singleRow(String uploadId) {
        FileUpload row = new FileUpload();
        row.setUploadid(uploadId);
        row.setFilename("clip.mp4");
        row.setUploadstrategy(FileUploadStrategy.SINGLE.name().toLowerCase());
        return row;
    }
}
