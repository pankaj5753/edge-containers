package com.snnsportmed.edgeapp.exception;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;
import com.snnsportmed.edgeapp.dto.response.ApiErrorResponse;
import com.snnsportmed.edgeapp.dto.response.FileUploadChunksMissingErrorResponse;
import com.snnsportmed.edgeapp.dto.response.StandardErrorResponse;
import com.snnsportmed.edgeapp.dto.response.StructuredAuthErrorResponse;
import jakarta.servlet.http.HttpServletRequest;

import java.util.Locale;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(UserCredentialsMissingException.class)
    public ResponseEntity<StructuredAuthErrorResponse> handleUserCredentialsMissing(
            UserCredentialsMissingException ex) {
        log.error("User credentials missing: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(UserCredentialsMissingException.structuredResponse());
    }

    @ExceptionHandler(InvalidMetadataException.class)
    public ResponseEntity<StandardErrorResponse> handleInvalidMetadata(InvalidMetadataException ex) {
        log.warn("Invalid file metadata: {}", ex.getMessage());
        StandardErrorResponse body = StandardErrorResponse.builder()
                .status("error")
                .errorCode(ex.getErrorCode())
                .message(ex.getMessage())
                .build();
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    @ExceptionHandler(ProxyRouteException.class)
    public ResponseEntity<ApiErrorResponse> handleProxyRouteException(ProxyRouteException ex) {
        log.warn("Proxy route rejected: {}", ex.getMessage());
        ApiErrorResponse body =
                ApiErrorResponse.builder()
                        .status(ex.getStatus().value())
                        .errorcode(ex.getErrorCode())
                        .message(ex.getMessage())
                        .build();
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    @ExceptionHandler(ProxyHttpMethodNotAllowedException.class)
    public ResponseEntity<ApiErrorResponse> handleProxyHttpMethodNotAllowed(
            ProxyHttpMethodNotAllowedException ex) {
        log.warn("Proxy HTTP method rejected: {}", ex.getMessage());
        ApiErrorResponse body =
                ApiErrorResponse.builder()
                        .status(ex.getStatus().value())
                        .errorcode(ex.getErrorCode())
                        .message(ex.getMessage())
                        .build();
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    @ExceptionHandler(ProxyServiceNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleProxyServiceNotFound(ProxyServiceNotFoundException ex) {
        log.warn("Proxy service not found: {}", ex.getMessage());
        ApiErrorResponse body =
                ApiErrorResponse.builder()
                        .status(ex.getStatus().value())
                        .errorcode(ex.getErrorCode())
                        .message(ex.getMessage())
                        .build();
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    @ExceptionHandler(S3DownloadException.class)
    public ResponseEntity<ApiErrorResponse> handleS3Download(S3DownloadException ex) {
        int status = ex.getStatus().value();
        if (status >= 500) {
            log.error("S3 download failed: {}", ex.getMessage(), ex);
        } else {
            log.warn("S3 download rejected: {}", ex.getMessage());
        }
        ApiErrorResponse body =
                ApiErrorResponse.builder()
                        .status(status)
                        .errorcode(ex.getErrorCode())
                        .message(ex.getMessage())
                        .build();
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    @ExceptionHandler(S3DownloadValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleS3DownloadValidation(S3DownloadValidationException ex) {
        log.warn("S3 download allowlist rejected: {}", ex.getMessage());
        return toJsonApiError(ex);
    }

    @ExceptionHandler(InvalidMfaCodeException.class)
    public ResponseEntity<StructuredAuthErrorResponse> handleInvalidMfaCode(InvalidMfaCodeException ex) {
        log.warn("MFA verification rejected: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(StructuredAuthErrorResponse.builder()
                        .status("error")
                        .errorCode("INVALID_MFA_CODE")
                        .message(ex.getMessage())
                        .retry(true)
                        .attemptsRemaining(ex.getAttemptsRemaining())
                        .build());
    }

    @ExceptionHandler(FileUploadChunksMissingException.class)
    public ResponseEntity<FileUploadChunksMissingErrorResponse> handleFileUploadChunksMissing(
            FileUploadChunksMissingException ex) {
        log.warn(
                "{} upload_id={} phase={} step=http_response error_code={} http_status={} missing_count={}"
                        + " chunks_received={} total_chunks={} missing_sample={} message={}",
                FileUploadConstants.LOG_COMPLETE_UPLOAD,
                ex.getUploadId(),
                FileUploadConstants.PHASE_COMPLETE,
                FileUploadConstants.ERROR_CODE_CHUNKS_MISSING,
                ex.getStatus().value(),
                ex.getMissingChunks().size(),
                ex.getChunksReceived(),
                ex.getTotalChunks(),
                summarizeMissingChunksForLog(ex.getMissingChunks()),
                ex.getMessage());
        FileUploadChunksMissingErrorResponse body =
                FileUploadChunksMissingErrorResponse.builder()
                        .status("error")
                        .errorCode(FileUploadConstants.ERROR_CODE_CHUNKS_MISSING)
                        .message(ex.getMessage())
                        .missingChunks(ex.getMissingChunks())
                        .chunksReceived(ex.getChunksReceived())
                        .totalChunks(ex.getTotalChunks())
                        .retryMissingChunks(true)
                        .build();
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    @ExceptionHandler(BaseException.class)
    public ResponseEntity<?> handleBaseException(BaseException ex, HttpServletRequest request) {

        if (isUploadEndpoint(request)) {
            log.warn(
                    "upload_error http_status={} error_code={} retry={} upload_status={} message={}",
                    ex.getStatus().value(),
                    ex.getErrorCode(),
                    ex.isRetry(),
                    ex.getUploadStatus(),
                    ex.getMessage());
        } else {
            log.error("Business exception occurred: {}", ex.getMessage());
        }

        if (ex.isAuthErrorBody()) {
            StructuredAuthErrorResponse body = StructuredAuthErrorResponse.builder()
                    .status("error")
                    .errorCode(ex.getErrorCode())
                    .message(ex.getMessage())
                    .retry(ex.isRetry())
                    .build();
            return ResponseEntity.status(ex.getStatus()).body(body);
        }

        ApiErrorResponse errorResponse =
                ApiErrorResponse.builder()
                        .status(ex.getStatus().value())
                        .errorcode(ex.getErrorCode())
                        .message(ex.getMessage())
                        .uploadStatus(ex.getUploadStatus())
                        .build();

        if (isUploadEndpoint(request)) {
            return ResponseEntity.status(ex.getStatus())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(errorResponse);
        }
        return ResponseEntity.status(ex.getStatus()).body(errorResponse);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleHttpMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException ex) {
        log.warn("Unsupported media type: {}", ex.getContentType());
        ApiErrorResponse body =
                ApiErrorResponse.builder()
                        .status(HttpStatus.UNSUPPORTED_MEDIA_TYPE.value())
                        .errorcode(FileUploadConstants.ERROR_CODE_UNSUPPORTED_MEDIA_TYPE)
                        .message(FileUploadConstants.messageUnsupportedMediaType())
                        .build();
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }

    @ExceptionHandler(MfaDeliveryFailedException.class)
    public ResponseEntity<StructuredAuthErrorResponse> handleMfaDeliveryFailed(MfaDeliveryFailedException ex) {
        log.error("MFA delivery failed: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(StructuredAuthErrorResponse.builder()
                        .status("error")
                        .errorCode("MFA_DELIVERY_FAILED")
                        .message(ex.getMessage())
                        .retry(true)
                        .mfaOptions(ex.getMfaOptions())
                        .build());
    }

    @ExceptionHandler(MfaResendRateLimitedException.class)
    public ResponseEntity<StructuredAuthErrorResponse> handleMfaResendRateLimited(MfaResendRateLimitedException ex) {
        log.warn("MFA resend rate limited: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(StructuredAuthErrorResponse.builder()
                        .status("error")
                        .errorCode("TOO_MANY_REQUESTS")
                        .message(ex.getMessage())
                        .retry(true)
                        .mfaOptions(ex.getMfaOptions())
                        .build());
    }

    @ExceptionHandler(InvalidMfaMethodException.class)
    public ResponseEntity<StructuredAuthErrorResponse> handleInvalidMfaMethod(InvalidMfaMethodException ex) {
        log.error("Invalid MFA method: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(StructuredAuthErrorResponse.builder()
                        .status("error")
                        .errorCode("INVALID_MFA_METHOD")
                        .message(ex.getMessage())
                        .retry(true)
                        .mfaOptions(ex.getMfaOptions())
                        .build());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<StructuredAuthErrorResponse> handleValidationException(
            MethodArgumentNotValidException ex) {

        log.error("Validation exception occurred: {}", ex.getMessage());

        String msg = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .orElse("Validation failed");

        StructuredAuthErrorResponse body = StructuredAuthErrorResponse.builder()
                .status("error")
                .errorCode("VALIDATION_ERROR")
                .message(msg)
                .retry(false)
                .build();

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    /**
     * Jackson cannot bind JSON integers to Java {@code long} (overflow). Runs before controller validation / service.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {
        if (isJacksonLongNumericOverflow(ex)) {
            log.warn("JSON numeric out of range for long: {}", ex.getMessage());
            ApiErrorResponse body =
                    ApiErrorResponse.builder()
                            .status(HttpStatus.BAD_REQUEST.value())
                            .errorcode("FILE_SIZE_BYTES_NUMERIC_RANGE")
                            .message(FileUploadConstants.MSG_FILE_SIZE_BYTES_NUMERIC_RANGE)
                            .build();
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
        }
        log.warn("Unreadable HTTP message body: {}", ex.getMessage());
        ApiErrorResponse body =
                ApiErrorResponse.builder()
                        .status(HttpStatus.BAD_REQUEST.value())
                        .errorcode("BAD_REQUEST_BODY")
                        .message("Request body could not be parsed")
                        .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    /** Transient DB issues: clients may retry after a backoff. */
    @ExceptionHandler(TransientDataAccessException.class)
    public ResponseEntity<ApiErrorResponse> handleTransientDataAccess(TransientDataAccessException ex) {
        log.error("Transient database error: {}", ex.getMessage(), ex);
        ApiErrorResponse body =
                ApiErrorResponse.builder()
                        .status(HttpStatus.SERVICE_UNAVAILABLE.value())
                        .errorcode("DATABASE_TRANSIENT_ERROR")
                        .message("Database is temporarily unavailable. Please retry later.")
                        .build();
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiErrorResponse> handleDataAccess(DataAccessException ex) {
        log.error("Database access error: {}", ex.getMessage(), ex);
        ApiErrorResponse body =
                ApiErrorResponse.builder()
                        .status(HttpStatus.INTERNAL_SERVER_ERROR.value())
                        .errorcode("DATABASE_ERROR")
                        .message("A database error occurred")
                        .build();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiErrorResponse> handleResponseStatusException(ResponseStatusException ex) {
        HttpStatusCode statusCode = ex.getStatusCode();
        int status = statusCode.value();
        HttpStatus resolved = HttpStatus.resolve(status);
        String errorCode = resolved != null ? resolved.name() : "HTTP_" + status;
        String message = ex.getReason() != null ? ex.getReason() : "Request failed";

        if (status >= 500) {
            log.error("HTTP {}: {}", status, message, ex);
        } else {
            log.warn("HTTP {}: {}", status, message);
        }

        ApiErrorResponse body =
                ApiErrorResponse.builder()
                        .status(status)
                        .errorcode(errorCode)
                        .message(message)
                        .build();
        return ResponseEntity.status(statusCode).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleAllExceptions(Exception ex) {

        log.error("Unexpected error occurred: {}", ex.getMessage(), ex);

        ApiErrorResponse errorResponse = ApiErrorResponse.builder()
                .status(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .errorcode("INTERNAL_SERVER_ERROR")
                .message("An unexpected error occurred")
                .build();

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
    }

    private ResponseEntity<ApiErrorResponse> toJsonApiError(BaseException ex) {
        int status = ex.getStatus().value();
        ApiErrorResponse body =
                ApiErrorResponse.builder()
                        .status(status)
                        .errorcode(ex.getErrorCode())
                        .message(ex.getMessage())
                        .build();
        // clients often send Accept: application/octet-stream, which would otherwise block JSON encoding.
        return ResponseEntity.status(ex.getStatus()).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    private static boolean isUploadEndpoint(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String uri = request.getRequestURI();
        return uri != null && uri.contains("/uploads/");
    }

    private static String summarizeMissingChunksForLog(List<Integer> missing) {
        if (missing.isEmpty()) {
            return "[]";
        }
        int cap = 20;
        if (missing.size() <= cap) {
            return missing.toString();
        }
        return missing.subList(0, cap) + "...+" + (missing.size() - cap) + " more";
    }

    private static boolean isJacksonLongNumericOverflow(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String m = t.getMessage();
            if (m == null) {
                continue;
            }
            String lower = m.toLowerCase(Locale.ROOT);
            if (lower.contains("out of range of long")
                    || lower.contains("out of range of java.lang.long")) {
                return true;
            }
        }
        return false;
    }
}
