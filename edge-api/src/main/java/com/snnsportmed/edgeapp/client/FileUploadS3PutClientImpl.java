package com.snnsportmed.edgeapp.client;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.FileUploadTransferConstants;
import com.snnsportmed.edgeapp.exception.CloudTransferException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FileUploadS3PutClientImpl implements FileUploadS3PutClient {

    private static final Logger log = LoggerFactory.getLogger(FileUploadS3PutClientImpl.class);

    private final HttpClient outboundHttpClient;
    private final EdgeProperties edgeProperties;

    @Override
    public String putObject(String presignedUrl, Path localFile, String contentType, long contentLengthBytes)
            throws CloudTransferException {
        HttpRequest request;
        try {
            request =
                    buildPutRequest(presignedUrl, contentType, HttpRequest.BodyPublishers.ofFile(localFile));
        } catch (IOException e) {
            throw CloudTransferException.localFile("cannot read " + localFile + ": " + e.getMessage());
        }

        return sendPut(request, localFile.getFileName().toString(), 0);
    }

    @Override
    public String putPart(
            String presignedUrl,
            Path localFile,
            long offset,
            long partLength,
            String contentType,
            int partNumber)
            throws CloudTransferException {
        if (partLength <= 0) {
            throw CloudTransferException.localFile("part length must be positive");
        }
        if (partLength > Integer.MAX_VALUE) {
            throw CloudTransferException.localFile("part length exceeds max supported size");
        }

        byte[] partBytes;
        try {
            partBytes = readRange(localFile, offset, (int) partLength);
        } catch (IOException e) {
            throw CloudTransferException.localFile(
                    "cannot read part " + partNumber + " at offset " + offset + " from " + localFile + ": "
                            + e.getMessage());
        }

        HttpRequest request = buildPutRequest(presignedUrl, contentType, HttpRequest.BodyPublishers.ofByteArray(partBytes));
        return sendPut(request, localFile.getFileName() + " part=" + partNumber, partNumber);
    }

    private HttpRequest buildPutRequest(
            String presignedUrl, String contentType, HttpRequest.BodyPublisher bodyPublisher) {
        int timeoutSeconds = edgeProperties.getFileUploadProperties().getTransfer().getTimeoutSeconds();
        return HttpRequest.newBuilder(URI.create(presignedUrl))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header(HttpHeaders.CONTENT_TYPE, contentType)
                .PUT(bodyPublisher)
                .build();
    }

    private String sendPut(HttpRequest request, String fileLabel, int partNumber) throws CloudTransferException {
        try {
            HttpResponse<Void> response = outboundHttpClient.send(request, HttpResponse.BodyHandlers.discarding());
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                log.warn(
                        "{} s3_put_failed status={} file={} part={}",
                        FileUploadTransferConstants.LOG_UPLOAD_TRANSFER,
                        status,
                        fileLabel,
                        partNumber > 0 ? partNumber : "-");
                if (partNumber > 0) {
                    throw CloudTransferException.s3MultipartPartFailed(partNumber, status, "PUT to presigned URL failed");
                }
                throw CloudTransferException.s3PutFailed(status, "PUT to presigned URL failed");
            }
            return normalizeEtag(response.headers().firstValue("ETag").orElse(""));
        } catch (CloudTransferException e) {
            throw e;
        } catch (Exception e) {
            throw new CloudTransferException("S3 PUT failed", e);
        }
    }

    private static byte[] readRange(Path localFile, long offset, int length) throws IOException {
        try (FileChannel channel = FileChannel.open(localFile, StandardOpenOption.READ)) {
            ByteBuffer buffer = ByteBuffer.allocate(length);
            int read = 0;
            while (read < length) {
                int n = channel.read(buffer, offset + read);
                if (n < 0) {
                    throw new IOException("unexpected EOF at offset " + (offset + read));
                }
                read += n;
            }
            return buffer.array();
        }
    }

    static String normalizeEtag(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }
}
