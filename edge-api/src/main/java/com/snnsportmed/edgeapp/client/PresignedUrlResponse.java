package com.snnsportmed.edgeapp.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Response from POST /v1/upload/presigned-url for single PUT or multipart init/complete. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PresignedUrlResponse(
        @JsonProperty("upload_type") String uploadType,
        @JsonProperty("presigned_url") String presignedUrl,
        @JsonProperty("s3_key") String s3Key,
        @JsonProperty("expires_in") Integer expiresIn,
        @JsonProperty("upload_id") String uploadId,
        @JsonProperty("file_size_bytes") Long fileSizeBytes,
        @JsonProperty("chunk_size_bytes") Long chunkSizeBytes,
        @JsonProperty("part_count") Integer partCount,
        @JsonProperty("parts") List<PresignedUrlPart> parts,
        @JsonProperty("message") String message) {}
