package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
@Schema(description = "Response after a successful chunked upload complete")
public class FileUploadCompleteResponse {

    @JsonProperty("upload_id")
    @Schema(description = "Upload identifier", example = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee")
    private String uploadId;

    @JsonProperty("status")
    @Schema(
            description = "Upload row status after assembly",
            example = "transfer_pending",
            allowableValues = {"transfer_pending", "local_only"})
    private String status;

    @JsonProperty("file_name")
    @Schema(description = "Sanitized file name stored on disk", example = "procedure_video.mp4")
    private String fileName;

    @JsonProperty("file_size_bytes")
    @Schema(description = "Assembled file size in bytes", example = "52428800")
    private long fileSizeBytes;

    @JsonProperty("hash_verified")
    @Schema(description = "True when content_hash from initiate was verified against assembled file")
    private boolean hashVerified;

    @JsonProperty("total_chunks_assembled")
    @Schema(description = "Number of chunk files concatenated", example = "10")
    private int totalChunksAssembled;

    @JsonProperty("message")
    @Schema(description = "Human-readable outcome (cloud/PACS transfer vs local-only)")
    private String message;
}
