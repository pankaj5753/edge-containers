package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.dto.request.DownloadPresignedUrlRequest;
import com.snnsportmed.edgeapp.dto.response.ApiErrorResponse;
import com.snnsportmed.edgeapp.dto.response.DownloadPresignedUrlResponse;
import com.snnsportmed.edgeapp.dto.response.JwtUnauthorizedErrorResponse;
import com.snnsportmed.edgeapp.service.DownloadPresignedUrlService;
import com.snnsportmed.edgeapp.service.S3DownloadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/downloads")
@RequiredArgsConstructor
@Tag(name = "Downloads", description = "Stream files from validated S3 presigned URLs")
public class S3DownloadController {

    private final S3DownloadService s3DownloadService;
    private final DownloadPresignedUrlService downloadPresignedUrlService;

    @Operation(
            summary = "Request presigned S3 download URL",
            description =
                    "Validates bucket, region, and file path against configured allowlists, obtains a presigned GET URL from Cloud, and returns object metadata.")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Presigned download URL and object metadata",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DownloadPresignedUrlResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "download_url": "https://mic-dev1-bucket-lens-media.s3.us-east-1.amazonaws.com/reports/2026/SR-001.pdf?X-Amz-Algorithm=AWS4-HMAC-SHA256",
                                      "file_size": 2457600,
                                      "content_type": "application/pdf",
                                      "expires_in": 300
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Invalid request body or unsupported file extension",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "status": 400,
                                      "error_code": "UNSUPPORTED_FILE_TYPE",
                                      "message": "Extension '.exe' is not in the allowed download list."
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "401",
                    description = "Missing, invalid, or expired JWT bearer token",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = JwtUnauthorizedErrorResponse.class))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Bucket or region is not on the allowlist",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "status": 403,
                                      "error_code": "BUCKET_NOT_ALLOWED",
                                      "message": "Bucket 'clp-clinical-reports' or region 'eu-west-2' is not on the allowlist."
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Object does not exist in bucket",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "status": 404,
                                      "error_code": "OBJECT_NOT_FOUND",
                                      "message": "Object 'reports/2026/SR-999.pdf' does not exist in bucket."
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "502",
                    description = "Failed to obtain presigned URL or read object metadata from S3",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @PostMapping("/presigned-url")
    public DownloadPresignedUrlResponse requestPresignedUrl(
            @Valid @RequestBody DownloadPresignedUrlRequest request, HttpServletRequest httpRequest) {
        return downloadPresignedUrlService.requestPresignedUrl(request, httpRequest);
    }

    @Operation(
            summary = "Stream S3 presigned URL",
            description =
                    "Validates a presigned S3 URL against configured allowlists, fetches it with HTTP GET, and streams the file to the client.")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "File stream returned from S3",
                    content = @Content(
                            schema = @Schema(type = "string", format = "binary"))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Missing/invalid presigned URL, non-HTTPS URL, invalid host, or unsupported extension",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "status": 400,
                                      "error_code": "S3_UNSUPPORTED_EXTENSION",
                                      "message": "Unsupported file extension"
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "401",
                    description = "Missing, invalid, or expired JWT bearer token",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = JwtUnauthorizedErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "error": "unauthorized",
                                      "error_code": "AUTH_TOKEN_EXPIRED"
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Presigned URL domain is not allowlisted",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "status": 403,
                                      "error_code": "S3_DOMAIN_NOT_ALLOWED",
                                      "message": "Presigned URL domain is not allowed"
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "410",
                    description = "S3 presigned URL is expired",
                    content = @Content),
            @ApiResponse(
                    responseCode = "502",
                    description = "Failed to fetch file from S3",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "status": 502,
                                      "error_code": "S3_FETCH_FAILED",
                                      "message": "Failed to fetch file from S3"
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected server error",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @GetMapping("/stream")
    public ResponseEntity<?> stream(
            @Parameter(description = "HTTPS S3 presigned URL to stream. URL-encode this value when sending it as a query parameter.")
            @RequestParam("url") String presignedUrl,
            HttpServletRequest request
    ) {
        return s3DownloadService.downloadAndStream(presignedUrl, request);
    }
}