package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Current upload status for polling")
public class FileUploadStatusResponse {

    @JsonProperty("upload_id")
    private String uploadId;

    @JsonProperty("status")
    @Schema(
            description = "Current upload row status",
            example = "receiving",
            allowableValues = {
                "initiated",
                "receiving",
                "received",
                "transfer_pending",
                "local_only",
                "transfer_inprogress",
                "completed",
                "failed"
            })
    private String status;

    @JsonProperty("file_name")
    private String fileName;

    @JsonProperty("procedure_id")
    private String procedureId;

    @JsonProperty("strategy")
    private String strategy;

    @JsonProperty("chunks_received")
    private Integer chunksReceived;

    @JsonProperty("total_chunks")
    private Integer totalChunks;

    @JsonProperty("chunk_list_received")
    private List<Integer> chunkListReceived;

    @JsonProperty("received_at")
    private String receivedAt;

    @JsonProperty("cloud_s3_key")
    private String cloudS3Key;

    @JsonProperty("completed_at")
    private String completedAt;

    @JsonProperty("transfer_started_at")
    private String transferStartedAt;

    @JsonProperty("retry_count")
    @Schema(description = "Present when status is failed; number of transfer retries attempted", example = "0")
    private Integer retryCount;
}
