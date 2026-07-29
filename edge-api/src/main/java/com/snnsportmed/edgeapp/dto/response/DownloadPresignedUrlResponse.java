package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Presigned S3 download URL and object metadata")
public class DownloadPresignedUrlResponse {

    @JsonProperty("download_url")
    @Schema(description = "HTTPS presigned GET URL consumable by /api/downloads/stream")
    private String downloadUrl;

    @JsonProperty("file_size")
    @Schema(description = "Object size in bytes", example = "2457600")
    private long fileSize;

    @JsonProperty("content_type")
    @Schema(description = "S3 Content-Type for the object", example = "application/pdf")
    private String contentType;

    @JsonProperty("expires_in")
    @Schema(description = "Presigned URL lifetime in seconds", example = "300")
    private int expiresIn;
}
