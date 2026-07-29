package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.response.FileUploadStatusResponse;
import com.snnsportmed.edgeapp.entity.FileUpload;
import com.snnsportmed.edgeapp.enums.FileUploadStatus;
import com.snnsportmed.edgeapp.enums.FileUploadStrategy;
import com.snnsportmed.edgeapp.exception.BaseException;
import com.snnsportmed.edgeapp.repository.FileUploadRepository;
import com.snnsportmed.edgeapp.service.FileUploadStatusQueryService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class FileUploadStatusQueryServiceImpl implements FileUploadStatusQueryService {

    private static final Logger log = LoggerFactory.getLogger(FileUploadStatusQueryServiceImpl.class);

    private final EdgeProperties edgeProperties;
    private final FileUploadRepository fileUploadRepository;

    /**
     * Returns upload status for client polling.
     * <p>
     * 1. Validates {@code upload_id} and Bearer token.
     * 2. Loads the upload row; 404 when unknown.
     * 3. Maps DB status to the API shape (transfer, cloud upload, failed, etc.).
     * 4. For chunked {@code receiving}, scans disk for {@code chunk_N} files and adds {@code chunk_list_received}.
     */
    @Override
    @NonNull
    public FileUploadStatusResponse getStatus(String uploadId, HttpServletRequest request) {
        FileUploadValidationSupport.validateUploadIdParam(uploadId);
        FileUploadValidationSupport.validateBearerPresent(request);

        FileUpload row =
                fileUploadRepository
                        .findByUploadid(uploadId)
                        .orElseThrow(
                                () ->
                                        new BaseException(
                                                FileUploadConstants.messageUploadNotFound(),
                                                HttpStatus.NOT_FOUND,
                                                FileUploadConstants.ERROR_CODE_UPLOAD_NOT_FOUND,
                                                true,
                                                false));

        String st = row.getStatus();
        FileUploadStatusResponse response;

        if (FileUploadStatus.COMPLETED.asDb().equals(st)) {
            response = buildCompletedResponse(row);
        } else if (FileUploadStatus.TRANSFER_PENDING.asDb().equals(st)
                || FileUploadStatus.LOCAL_ONLY.asDb().equals(st)) {
            response = buildTransferPendingResponse(row, st);
        } else if (FileUploadStatus.TRANSFER_INPROGRESS.asDb().equals(st)) {
            response = buildTransferInProgressResponse(row);
        } else if (FileUploadStatus.FAILED.asDb().equals(st)) {
            response = buildFailedResponse(row);
        } else if (FileUploadStatus.INITIATED.asDb().equals(st)) {
            response = buildInitiatedResponse(row);
        } else if (FileUploadStatus.RECEIVING.asDb().equals(st) && isChunked(row)) {
            response = buildReceivingChunkedResponse(row);
        } else if (FileUploadStatus.RECEIVED.asDb().equals(st) && isChunked(row)) {
            response = buildReceivedChunkedResponse(row);
        } else {
            response = buildSingleWithStrategy(row, st);
        }

        log.info(
                "{} status_mapped upload_id={} phase={} step={} status={} strategy={} chunks_received={} total_chunks={}",
                FileUploadConstants.LOG_UPLOAD_STATUS,
                response.getUploadId(),
                FileUploadConstants.PHASE_STATUS,
                FileUploadConstants.STEP_STATUS_RETURNED,
                response.getStatus(),
                response.getStrategy(),
                response.getChunksReceived(),
                response.getTotalChunks());

        return response;
    }

    private FileUploadStatusResponse buildCompletedResponse(FileUpload row) {
        return baseBuilder(row)
                .status(FileUploadStatus.COMPLETED.asDb())
                .cloudS3Key(stringOrEmpty(row.getS3key()))
                .completedAt(instantOrEmpty(row.getCompletedat()))
                .build();
    }

    private FileUploadStatusResponse buildTransferPendingResponse(FileUpload row, String status) {
        return baseBuilder(row).status(status).build();
    }

    private FileUploadStatusResponse buildFailedResponse(FileUpload row) {
        return baseBuilder(row)
                .status(FileUploadStatus.FAILED.asDb())
                .retryCount(row.getRetrycount())
                .build();
    }

    private FileUploadStatusResponse buildInitiatedResponse(FileUpload row) {
        return withStrategy(
                        baseBuilder(row).status(FileUploadStatus.INITIATED.asDb()), row)
                .build();
    }

    private FileUploadStatusResponse buildReceivingChunkedResponse(FileUpload row) {
        int dbChunksReceived = chunksFromRow(row);
        List<Integer> chunkList = listChunksOnDisk(row);
        warnIfChunkCountMismatch(uploadIdFromRow(row), dbChunksReceived, chunkList);

        return withStrategy(baseBuilder(row), row)
                .status(FileUploadStatus.RECEIVING.asDb())
                .chunksReceived(dbChunksReceived)
                .totalChunks(totalChunksFromRow(row))
                .chunkListReceived(chunkList)
                .build();
    }

    private FileUploadStatusResponse buildReceivedChunkedResponse(FileUpload row) {
        return withStrategy(baseBuilder(row), row)
                .status(FileUploadStatus.RECEIVED.asDb())
                .chunksReceived(chunksFromRow(row))
                .totalChunks(totalChunksFromRow(row))
                .build();
    }

    private FileUploadStatusResponse buildSingleWithStrategy(FileUpload row, String status) {
        return withStrategy(baseBuilder(row).status(status), row).build();
    }

    private FileUploadStatusResponse buildTransferInProgressResponse(FileUpload row) {
        return baseBuilder(row)
                .status(FileUploadStatus.TRANSFER_INPROGRESS.asDb())
                .transferStartedAt(instantOrEmpty(row.getUpdatedAt()))
                .build();
    }

    private List<Integer> listChunksOnDisk(FileUpload row) {
        String uploadId = uploadIdFromRow(row);
        Path uploadsBase = Path.of(edgeProperties.getApp().getUploadsPath()).toAbsolutePath().normalize();
        Path dir;
        try {
            dir = FileUploadStorageSupport.resolveReceiveDirectory(
                    uploadsBase, row.getUploadedbydevice(), row.getLocalpath());
        } catch (BaseException e) {
            log.warn(
                    "{} resolve_receive_dir_failed upload_id={} detail={}",
                    FileUploadConstants.LOG_UPLOAD_STATUS,
                    uploadId,
                    e.getMessage());
            return Collections.emptyList();
        }
        try {
            return FileUploadStorageSupport.listChunkNumbers(dir);
        } catch (IOException e) {
            log.warn(
                    "{} list_chunks_failed upload_id={} detail={}",
                    FileUploadConstants.LOG_UPLOAD_STATUS,
                    uploadId,
                    e.getMessage());
            return Collections.emptyList();
        }
    }

    private static void warnIfChunkCountMismatch(String uploadId, int dbChunksReceived, List<Integer> chunkList) {
        int diskCount = chunkList.size();
        if (diskCount != dbChunksReceived) {
            log.warn(
                    "{} chunk_count_mismatch upload_id={} db_chunks_received={} disk_chunk_count={}",
                    FileUploadConstants.LOG_UPLOAD_STATUS,
                    uploadId,
                    dbChunksReceived,
                    diskCount);
        }
    }

    private static FileUploadStatusResponse.FileUploadStatusResponseBuilder baseBuilder(FileUpload row) {
        return FileUploadStatusResponse.builder()
                .uploadId(uploadIdFromRow(row))
                .fileName(stringOrEmpty(row.getFilename()))
                .procedureId(stringOrEmpty(row.getProcedureid()));
    }

    private static String uploadIdFromRow(FileUpload row) {
        return stringOrEmpty(row.getUploadid());
    }

    private static FileUploadStatusResponse.FileUploadStatusResponseBuilder withStrategy(
            FileUploadStatusResponse.FileUploadStatusResponseBuilder builder, FileUpload row) {
        return builder.strategy(strategyForResponse(row));
    }

    private static String stringOrEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String instantOrEmpty(Instant instant) {
        return instant == null ? "" : instant.toString();
    }

    private static String strategyForResponse(FileUpload row) {
        String strategy = row.getUploadstrategy();
        if (strategy == null) {
            return "";
        }
        return strategy.toLowerCase(Locale.ROOT);
    }

    private static int chunksFromRow(FileUpload row) {
        return row.getReceivedchunks() == null ? 0 : row.getReceivedchunks();
    }

    private static int totalChunksFromRow(FileUpload row) {
        return row.getTotalchunks() == null ? 0 : row.getTotalchunks();
    }

    private static boolean isChunked(FileUpload row) {
        return FileUploadStrategy.CHUNKED.name().equalsIgnoreCase(row.getUploadstrategy());
    }
}
