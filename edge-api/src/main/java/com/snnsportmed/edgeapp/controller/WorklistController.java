package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.constants.WorklistConstants;
import com.snnsportmed.edgeapp.dto.request.ReconWorklistRequest;
import com.snnsportmed.edgeapp.dto.response.ApiErrorResponse;
import com.snnsportmed.edgeapp.dto.response.ReconWorklistResponse;
import com.snnsportmed.edgeapp.dto.response.StructuredAuthErrorResponse;
import com.snnsportmed.edgeapp.openapi.WorklistOpenApiExamples;
import com.snnsportmed.edgeapp.service.WorklistService;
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
@RequestMapping("/api/worklist")
@RequiredArgsConstructor
@Tag(
        name = WorklistConstants.OpenApi.TAG_NAME,
        description = WorklistConstants.OpenApi.TAG_DESCRIPTION)
public class WorklistController {

    private final WorklistService worklistService;

    @Operation(
            summary = WorklistConstants.OpenApi.SUBMIT_RECON_SUMMARY,
            description = WorklistConstants.OpenApi.SUBMIT_RECON_DESCRIPTION)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "201",
                    description = WorklistConstants.OpenApi.RESPONSE_201_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ReconWorklistResponse.class),
                            examples = @ExampleObject(value = WorklistOpenApiExamples.RECON_201))),
            @ApiResponse(
                    responseCode = "400",
                    description = WorklistConstants.OpenApi.RESPONSE_400_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(oneOf = {StructuredAuthErrorResponse.class, ApiErrorResponse.class}),
                            examples = {
                                    @ExampleObject(
                                            name = "VALIDATION_ERROR",
                                            value = WorklistOpenApiExamples.VALIDATION_ERROR),
                                    @ExampleObject(
                                            name = "BAD_REQUEST_BODY",
                                            value = WorklistOpenApiExamples.BAD_REQUEST_BODY)
                            })),
            @ApiResponse(
                    responseCode = "415",
                    description = WorklistConstants.OpenApi.RESPONSE_415_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = WorklistOpenApiExamples.UNSUPPORTED_MEDIA_TYPE))),
            @ApiResponse(
                    responseCode = "500",
                    description = WorklistConstants.OpenApi.RESPONSE_500_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = WorklistOpenApiExamples.INTERNAL_SERVER_ERROR)))
    })
    @PostMapping(
            value = "/recon",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReconWorklistResponse> submitRecon(@Valid @RequestBody ReconWorklistRequest request) {
        log.debug("Recon worklist submit, entries={}", request.getReconEntries().size());
        ReconWorklistResponse response = worklistService.submitRecon(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
