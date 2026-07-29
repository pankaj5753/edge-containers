package com.snnsportmed.edgeapp.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Request body for POST /v1/download/presigned-url (Lambda S3 download path). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class S3DownloadPresignedUrlRequest {

    @JsonProperty("s3-bucket-name")
    private String s3BucketName;

    @JsonProperty("facility_id")
    private String facilityId;

    @JsonProperty("file_key")
    private String fileKey;

    @JsonProperty("region")
    private String region;

    @JsonProperty("is_download")
    private boolean isDownload;

    public static S3DownloadPresignedUrlRequest forDownload(
            String s3BucketName, String region, String facilityId, String fileKey) {
        return S3DownloadPresignedUrlRequest.builder()
                .s3BucketName(s3BucketName)
                .region(region)
                .facilityId(facilityId)
                .fileKey(fileKey)
                .isDownload(true)
                .build();
    }
}
