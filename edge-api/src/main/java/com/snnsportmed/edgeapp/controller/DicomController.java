package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.client.SmartLinkDicomStoreClient;
import com.snnsportmed.edgeapp.constants.DicomConstants;
import com.snnsportmed.edgeapp.dto.request.DicomStoreStatusRequest;
import com.snnsportmed.edgeapp.dto.request.SmartLinkDicomStoreRequest;
import com.snnsportmed.edgeapp.dto.response.ApiErrorResponse;
import com.snnsportmed.edgeapp.dto.response.DicomStoreStatusResponse;
import com.snnsportmed.edgeapp.dto.response.SmartLinkDicomStoreResponse;
import com.snnsportmed.edgeapp.dto.response.StructuredAuthErrorResponse;
import com.snnsportmed.edgeapp.openapi.DicomOpenApiExamples;
import com.snnsportmed.edgeapp.service.DicomStoreStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/dicom")
@RequiredArgsConstructor
@Tag(
        name = DicomConstants.OpenApi.TAG_NAME,
        description = DicomConstants.OpenApi.TAG_DESCRIPTION)
public class DicomController {

    private final DicomStoreStatusService dicomStoreStatusService;
    private final SmartLinkDicomStoreClient smartLinkDicomStoreClient;

    @Operation(
            summary = DicomConstants.OpenApi.STORE_SUMMARY,
            description = DicomConstants.OpenApi.STORE_DESCRIPTION)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "202",
                    description = DicomConstants.OpenApi.RESPONSE_202_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = SmartLinkDicomStoreResponse.class),
                            examples = @ExampleObject(value = DicomOpenApiExamples.STORE_202))),
            @ApiResponse(
                    responseCode = "400",
                    description = DicomConstants.OpenApi.RESPONSE_400_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {StructuredAuthErrorResponse.class, ApiErrorResponse.class}),
                            examples = {
                                    @ExampleObject(
                                            name = "VALIDATION_ERROR",
                                            value = DicomOpenApiExamples.VALIDATION_ERROR),
                                    @ExampleObject(
                                            name = "BAD_REQUEST_BODY",
                                            value = DicomOpenApiExamples.BAD_REQUEST_BODY)
                            })),
            @ApiResponse(
                    responseCode = "415",
                    description = DicomConstants.OpenApi.RESPONSE_415_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = DicomOpenApiExamples.UNSUPPORTED_MEDIA_TYPE))),
            @ApiResponse(
                    responseCode = "500",
                    description = DicomConstants.OpenApi.RESPONSE_500_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = DicomOpenApiExamples.INTERNAL_SERVER_ERROR)))
    })
    @PostMapping(
            value = "/store",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SmartLinkDicomStoreResponse> store(@Valid @RequestBody SmartLinkDicomStoreRequest request) {
        log.debug("DICOM store forward to Smart Link for procedureId={}", request.getProcedureId());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(smartLinkDicomStoreClient.store(request));
    }

    @Operation(
            summary = DicomConstants.OpenApi.STORE_STATUS_SUMMARY,
            description = DicomConstants.OpenApi.STORE_STATUS_DESCRIPTION)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = DicomConstants.OpenApi.RESPONSE_200_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = DicomStoreStatusResponse.class),
                            examples = @ExampleObject(value = DicomOpenApiExamples.STORE_STATUS_200))),
            @ApiResponse(
                    responseCode = "400",
                    description = DicomConstants.OpenApi.RESPONSE_400_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {StructuredAuthErrorResponse.class, ApiErrorResponse.class}),
                            examples = {
                                    @ExampleObject(
                                            name = "VALIDATION_ERROR",
                                            value = DicomOpenApiExamples.VALIDATION_ERROR),
                                    @ExampleObject(
                                            name = "BAD_REQUEST_BODY",
                                            value = DicomOpenApiExamples.BAD_REQUEST_BODY)
                            })),
            @ApiResponse(
                    responseCode = "415",
                    description = DicomConstants.OpenApi.RESPONSE_415_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = DicomOpenApiExamples.UNSUPPORTED_MEDIA_TYPE))),
            @ApiResponse(
                    responseCode = "500",
                    description = DicomConstants.OpenApi.RESPONSE_500_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = DicomOpenApiExamples.INTERNAL_SERVER_ERROR)))
    })
    @PostMapping(
            value = "/store-status",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<DicomStoreStatusResponse> storeStatus(@Valid @RequestBody DicomStoreStatusRequest request) {
        log.debug("Store status callback received for procedureId={}", request.getProcedureId());
        return ResponseEntity.ok(dicomStoreStatusService.receiveStoreStatus(request));
    }
}
