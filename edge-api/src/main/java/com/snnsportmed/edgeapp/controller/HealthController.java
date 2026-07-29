package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.constants.HealthConstants;
import com.snnsportmed.edgeapp.dto.response.ApiErrorResponse;
import com.snnsportmed.edgeapp.dto.response.HealthResponse;
import com.snnsportmed.edgeapp.openapi.HealthOpenApiExamples;
import com.snnsportmed.edgeapp.service.HealthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(
        name = HealthConstants.OpenApi.TAG_NAME,
        description = HealthConstants.OpenApi.TAG_DESCRIPTION)
public class HealthController {

    private final HealthService healthService;

    @Operation(
            summary = HealthConstants.OpenApi.CHECK_HEALTH_SUMMARY,
            description = HealthConstants.OpenApi.CHECK_HEALTH_DESCRIPTION)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = HealthConstants.OpenApi.RESPONSE_200_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = HealthResponse.class),
                            examples = @ExampleObject(value = HealthOpenApiExamples.HEALTH_200))),
            @ApiResponse(
                    responseCode = "503",
                    description = HealthConstants.OpenApi.RESPONSE_503_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = HealthResponse.class),
                            examples = @ExampleObject(value = HealthOpenApiExamples.HEALTH_503))),
            @ApiResponse(
                    responseCode = "500",
                    description = HealthConstants.OpenApi.RESPONSE_500_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = HealthOpenApiExamples.INTERNAL_SERVER_ERROR)))
    })
    @GetMapping(value = "/health", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<HealthResponse> checkHealth() {
        log.trace(HealthConstants.Log.HEALTH_ENDPOINT_CALLED);
        HealthResponse response = healthService.getHealthStatus();
        log.trace(HealthConstants.Log.HEALTH_CHECK_COMPLETED, response.getStatus());

        HttpStatus httpStatus = HealthConstants.STATUS_UP.equals(response.getStatus())
                ? HttpStatus.OK
                : HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(httpStatus).body(response);
    }

}
