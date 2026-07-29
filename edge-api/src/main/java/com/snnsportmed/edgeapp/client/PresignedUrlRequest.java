package com.snnsportmed.edgeapp.client;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Request body for POST /v1/upload/presigned-url (single PUT or multipart init). */
public record PresignedUrlRequest(
        @JsonProperty("facility_id") String facilityId,
        @JsonProperty("region") String region,
        @JsonProperty("s3-bucket-name") String s3BucketName,
        @JsonProperty("file_key") String fileKey,
        @JsonProperty("content_type") String contentType,
        @JsonProperty("file_size_bytes") long fileSizeBytes) {}
