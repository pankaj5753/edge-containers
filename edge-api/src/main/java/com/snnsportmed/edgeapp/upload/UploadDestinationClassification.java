package com.snnsportmed.edgeapp.upload;

/** Result of classifying an upload destination from {@code target_file_path} and {@code initiated_by}. */
public record UploadDestinationClassification(int externalUploadRequired, String s3Bucket) {}
