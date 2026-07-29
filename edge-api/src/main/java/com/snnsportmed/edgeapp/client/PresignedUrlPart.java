package com.snnsportmed.edgeapp.client;

import com.fasterxml.jackson.annotation.JsonProperty;

/** One presigned URL for an S3 multipart upload part. */
public record PresignedUrlPart(
        @JsonProperty("part_number") int partNumber,
        @JsonProperty("part_size_bytes") long partSizeBytes,
        @JsonProperty("presigned_url") String presignedUrl) {}
