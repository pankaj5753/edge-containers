package com.snnsportmed.edgeapp.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Request body for completing an S3 multipart upload via POST /v1/upload/presigned-url. */
public record PresignedUrlCompleteRequest(
        @JsonProperty("facility_id") String facilityId,
        @JsonProperty("region") String region,
        @JsonProperty("s3-bucket-name") String s3BucketName,
        @JsonProperty("file_key") String fileKey,
        @JsonProperty("upload_id") String uploadId,
        @JsonProperty("multipart_complete") boolean multipartComplete,
        @JsonProperty("parts") List<PresignedUrlCompletePart> parts) {}
