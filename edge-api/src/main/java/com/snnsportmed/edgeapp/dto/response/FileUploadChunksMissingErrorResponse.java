package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
@Schema(description = "Error when POST /complete finds missing chunk files. HTTP 409 when prior status was "
        + "receiving (early complete); HTTP 400 when prior status was received (repair downgrade). Same JSON body "
        + "in both cases — branch on error_code CHUNKS_MISSING.")
public class FileUploadChunksMissingErrorResponse {

    @Schema(description = "Error status", example = "error")
    private String status;

    @JsonProperty("error_code")
    @Schema(description = "Machine-readable error code", example = "CHUNKS_MISSING")
    private String errorCode;

    private String message;

    @JsonProperty("missing_chunks")
    private List<Integer> missingChunks;

    @JsonProperty("chunks_received")
    private int chunksReceived;

    @JsonProperty("total_chunks")
    private int totalChunks;

    @JsonProperty("retry_missing_chunks")
    @Schema(description = "When true, PUT missing_chunks then call POST /complete again", example = "true")
    private boolean retryMissingChunks;
}
