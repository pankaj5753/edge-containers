package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Response from POST /v1/download/presigned-url (Lambda S3 download path). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class S3DownloadPresignedUrlResponse {

    @JsonProperty("operation_type")
    private String operationType;

    @JsonProperty("presigned_url")
    private String presignedUrl;

    @JsonProperty("s3_key")
    private String s3Key;

    @JsonProperty("content_type")
    private String contentType;

    @JsonProperty("file_size_bytes")
    private Long fileSizeBytes;

    @JsonProperty("expires_in")
    private Integer expiresIn;
}
