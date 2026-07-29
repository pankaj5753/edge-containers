package com.snnsportmed.edgeapp.exception;

import java.util.List;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class FileUploadChunksMissingException extends RuntimeException {

    private final String uploadId;
    private final List<Integer> missingChunks;
    private final int chunksReceived;
    private final int totalChunks;
    private final HttpStatus httpStatus;

    public FileUploadChunksMissingException(
            String uploadId,
            String message,
            List<Integer> missingChunks,
            int chunksReceived,
            int totalChunks,
            HttpStatus httpStatus) {
        super(message);
        this.uploadId = uploadId == null ? "" : uploadId;
        this.missingChunks = List.copyOf(missingChunks);
        this.chunksReceived = chunksReceived;
        this.totalChunks = totalChunks;
        this.httpStatus = httpStatus;
    }

    public HttpStatus getStatus() {
        return httpStatus;
    }
}
