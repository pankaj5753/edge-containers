package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

/**
 * 200 body after a successful single-strategy {@code PUT /api/uploads/{upload_id}}.
 */
@Data
@Builder
@Schema(description = "Response after a successful single-strategy PUT receive")
public class FileUploadSinglePutResponse {

    @JsonProperty("upload_id")
    private String uploadId;

    @JsonProperty("status")
    @Schema(
            description = "Upload row status after store",
            example = "transfer_pending",
            allowableValues = {"transfer_pending", "local_only"})
    private String status;

    @JsonProperty("file_name")
    private String fileName;

    @JsonProperty("file_size_bytes")
    private long fileSizeBytes;

    @JsonProperty("hash_verified")
    private boolean hashVerified;

    @JsonProperty("message")
    private String message;
}
