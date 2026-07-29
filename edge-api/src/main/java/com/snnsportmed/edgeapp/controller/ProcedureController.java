package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.constants.ProcedureConstants;
import com.snnsportmed.edgeapp.dto.response.ApiErrorResponse;
import com.snnsportmed.edgeapp.dto.response.ProcedureDetailResponse;
import com.snnsportmed.edgeapp.dto.response.ProceduresListResponse;
import com.snnsportmed.edgeapp.openapi.ProcedureOpenApiExamples;
import com.snnsportmed.edgeapp.service.ProcedureService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/procedures")
@RequiredArgsConstructor
@Tag(
        name = ProcedureConstants.OpenApi.TAG_NAME,
        description = ProcedureConstants.OpenApi.TAG_DESCRIPTION)
public class ProcedureController {

    private final ProcedureService procedureService;

    @Operation(
            summary = ProcedureConstants.OpenApi.LIST_SUMMARY,
            description = ProcedureConstants.OpenApi.LIST_DESCRIPTION)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = ProcedureConstants.OpenApi.RESPONSE_200_LIST_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ProceduresListResponse.class),
                            examples = @ExampleObject(value = ProcedureOpenApiExamples.LIST_200))),
            @ApiResponse(
                    responseCode = "500",
                    description = ProcedureConstants.OpenApi.RESPONSE_500_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = ProcedureOpenApiExamples.INTERNAL_SERVER_ERROR)))
    })
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ProceduresListResponse> listProcedures(
            @RequestParam(required = false) String status) {
        log.debug("List procedures requested, status={}", status);
        return ResponseEntity.ok(procedureService.listProcedures(status));
    }

    @Operation(
            summary = ProcedureConstants.OpenApi.GET_SUMMARY,
            description = ProcedureConstants.OpenApi.GET_DESCRIPTION)
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = ProcedureConstants.OpenApi.RESPONSE_200_DETAIL_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ProcedureDetailResponse.class),
                            examples = @ExampleObject(value = ProcedureOpenApiExamples.DETAIL_200))),
            @ApiResponse(
                    responseCode = "404",
                    description = ProcedureConstants.OpenApi.RESPONSE_404_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = ProcedureOpenApiExamples.NOT_FOUND))),
            @ApiResponse(
                    responseCode = "500",
                    description = ProcedureConstants.OpenApi.RESPONSE_500_DESCRIPTION,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = ProcedureOpenApiExamples.INTERNAL_SERVER_ERROR)))
    })
    @GetMapping(value = "/{procedureId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ProcedureDetailResponse> getProcedure(@PathVariable String procedureId) {
        log.debug("Get procedure requested, procedureId={}", procedureId);
        return ResponseEntity.ok(procedureService.getProcedure(procedureId));
    }
}
