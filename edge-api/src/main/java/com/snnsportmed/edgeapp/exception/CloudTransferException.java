package com.snnsportmed.edgeapp.exception;

/** Non-terminal failure during cloud transfer worker execution. */
public class CloudTransferException extends RuntimeException {

    public CloudTransferException(String message) {
        super(message);
    }

    public CloudTransferException(String message, Throwable cause) {
        super(message, cause);
    }

    public static CloudTransferException presignFailed(int statusCode, String detail) {
        return new CloudTransferException("Presigned URL request failed: HTTP " + statusCode + " " + detail);
    }

    public static CloudTransferException s3PutFailed(int statusCode, String detail) {
        return new CloudTransferException("S3 PUT failed: HTTP " + statusCode + " " + detail);
    }

    public static CloudTransferException s3MultipartPartFailed(int partNumber, int statusCode, String detail) {
        return new CloudTransferException(
                "S3 multipart part " + partNumber + " PUT failed: HTTP " + statusCode + " " + detail);
    }

    public static CloudTransferException s3MultipartCompleteFailed(int statusCode, String detail) {
        return new CloudTransferException("S3 multipart complete failed: HTTP " + statusCode + " " + detail);
    }

    public static CloudTransferException configuration(String detail) {
        return new CloudTransferException("Cloud transfer configuration error: " + detail);
    }

    public static CloudTransferException localFile(String detail) {
        return new CloudTransferException("Local file not ready for transfer: " + detail);
    }

    public static CloudTransferException unexpectedUploadType(String uploadType) {
        return new CloudTransferException(
                "Presigned URL response upload_type=" + uploadType + " is not supported by this transfer worker");
    }

    public static CloudTransferException unexpectedUploadTypeForSingle(String uploadType) {
        return new CloudTransferException(
                "Presigned URL response upload_type=" + uploadType + " is not supported by single PUT worker");
    }
}
