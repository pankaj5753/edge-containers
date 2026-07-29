package com.snnsportmed.edgeapp.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.snnsportmed.edgeapp.constants.FileUploadConstants;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("GlobalExceptionHandler (HTTP)")
class GlobalExceptionHandlerMvcTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ExceptionProbeController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("ProxyRouteException -> 403 and PROXY_ROUTE_NOT_ALLOWED")
    void proxyRoute() throws Exception {
        mockMvc.perform(get("/probe/proxy-route"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error_code").value("PROXY_ROUTE_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("Route or method not allowed"));
    }

    @Test
    @DisplayName("ProxyServiceNotFoundException -> 404 and PROXY_SERVICE_NOT_FOUND")
    void proxyServiceNotFound() throws Exception {
        mockMvc.perform(get("/probe/proxy-service-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error_code").value("PROXY_SERVICE_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Unknown service: missing-svc"));
    }

    @Test
    @DisplayName("ProxyHttpMethodNotAllowedException -> 405 and PROXY_HTTP_METHOD_NOT_ALLOWED")
    void proxyHttpMethodNotAllowed() throws Exception {
        mockMvc.perform(get("/probe/proxy-method"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.error_code").value("PROXY_HTTP_METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("HTTP method not allowed: PATCH"));
    }

    @Test
    @DisplayName("S3DownloadException client error -> 400 and stable error_code")
    void s3ClientError() throws Exception {
        mockMvc.perform(get("/probe/s3-client"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error_code").value("S3_MISSING_URL"))
                .andExpect(jsonPath("$.message").value("Missing url"));
    }

    @Test
    @DisplayName("S3DownloadException server error -> 502")
    void s3ServerError() throws Exception {
        mockMvc.perform(get("/probe/s3-server"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.error_code").value("S3_FETCH_FAILED"));
    }

    @Test
    @DisplayName("S3DownloadValidationException -> 403 and S3_DOMAIN_NOT_ALLOWED")
    void s3ValidationDomain() throws Exception {
        mockMvc.perform(get("/probe/s3-validation-domain"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error_code").value("S3_DOMAIN_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("Presigned URL domain is not allowed"));
    }

    @Test
    @DisplayName("S3DownloadValidationException with Accept application/octet-stream still returns JSON body")
    void s3ValidationWithBinaryAcceptHeader() throws Exception {
        mockMvc.perform(get("/probe/s3-validation-extension").accept(MediaType.APPLICATION_OCTET_STREAM))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error_code").value("S3_UNSUPPORTED_EXTENSION"))
                .andExpect(jsonPath("$.message").value("Unsupported file extension"));
    }

    @Test
    @DisplayName("Wrong Content-Type on octet-stream endpoint -> 415 UNSUPPORTED_MEDIA_TYPE JSON")
    void unsupportedMediaType() throws Exception {
        mockMvc.perform(
                        put("/probe/octet-stream-only")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.error_code").value(FileUploadConstants.ERROR_CODE_UNSUPPORTED_MEDIA_TYPE))
                .andExpect(jsonPath("$.message").value(FileUploadConstants.messageUnsupportedMediaType()));
    }

    @Test
    @DisplayName("415 error body is JSON when client Accept is application/octet-stream")
    void unsupportedMediaType_withBinaryAccept_returnsJsonBody() throws Exception {
        mockMvc.perform(
                        put("/probe/octet-stream-only")
                                .accept(MediaType.APPLICATION_OCTET_STREAM)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.error_code").value(FileUploadConstants.ERROR_CODE_UNSUPPORTED_MEDIA_TYPE))
                .andExpect(jsonPath("$.message").value(FileUploadConstants.messageUnsupportedMediaType()));
    }

    @Test
    @DisplayName("S3DownloadValidationException bucket -> 403 BUCKET_NOT_ALLOWED")
    void s3ValidationBucket() throws Exception {
        mockMvc.perform(get("/probe/s3-validation-bucket"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error_code").value("BUCKET_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("S3DownloadException not found -> 404 OBJECT_NOT_FOUND")
    void s3NotFound() throws Exception {
        mockMvc.perform(get("/probe/s3-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error_code").value("OBJECT_NOT_FOUND"));
    }

    @Test
    @DisplayName("ResponseStatusException is not mapped to 500 by catch-all")
    void responseStatusException() throws Exception {
        mockMvc.perform(get("/probe/response-status"))
                .andExpect(status().is(418))
                .andExpect(jsonPath("$.status").value(418))
                .andExpect(jsonPath("$.error_code").value("I_AM_A_TEAPOT"))
                .andExpect(jsonPath("$.message").value("short and stout"));
    }

    @RestController
    @RequestMapping("/probe")
    static class ExceptionProbeController {

        @GetMapping("/proxy-route")
        void proxyRoute() {
            throw new ProxyRouteException("Route or method not allowed");
        }

        @GetMapping("/proxy-service-not-found")
        void proxyServiceNotFound() {
            throw new ProxyServiceNotFoundException("missing-svc");
        }

        @GetMapping("/proxy-method")
        void proxyMethod() {
            throw new ProxyHttpMethodNotAllowedException(HttpMethod.PATCH);
        }

        @GetMapping("/s3-client")
        void s3Client() {
            throw new S3DownloadException("Missing url", HttpStatus.BAD_REQUEST, "S3_MISSING_URL");
        }

        @GetMapping("/s3-validation-domain")
        void s3ValidationDomain() {
            throw S3DownloadValidationException.domainNotAllowed();
        }

        @GetMapping("/s3-validation-extension")
        void s3ValidationExtension() {
            throw S3DownloadValidationException.extensionNotAllowed();
        }

        @GetMapping("/s3-validation-bucket")
        void s3ValidationBucket() {
            throw S3DownloadValidationException.bucketNotAllowed("other-bucket", "eu-west-2");
        }

        @GetMapping("/s3-not-found")
        void s3NotFound() {
            throw S3DownloadException.objectNotFound("reports/2026/SR-999.pdf");
        }

        @GetMapping("/s3-server")
        void s3Server() {
            throw new S3DownloadException("Upstream failed", HttpStatus.BAD_GATEWAY, "S3_FETCH_FAILED");
        }

        @GetMapping("/response-status")
        void responseStatus() {
            throw new ResponseStatusException(HttpStatus.I_AM_A_TEAPOT, "short and stout");
        }

        @PutMapping(value = "/octet-stream-only", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
        void octetStreamOnly() {}
    }
}
