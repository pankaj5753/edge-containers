package com.snnsportmed.edgeapp.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request to obtain a presigned S3 download URL")
public class DownloadPresignedUrlRequest {

    @NotBlank(message = "bucket is required")
    @Schema(description = "S3 bucket name", example = "mic-dev1-bucket-lens-media")
    private String bucket;

    @NotBlank(message = "region is required")
    @Schema(description = "AWS region for the bucket", example = "us-east-1")
    private String region;

    @NotBlank(message = "filePath is required")
    @JsonProperty("filePath")
    @Schema(description = "Object key within the bucket", example = "reports/2026/SR-001.pdf")
    private String filePath;
}
