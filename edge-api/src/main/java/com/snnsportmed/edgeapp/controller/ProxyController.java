package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.dto.response.ApiErrorResponse;
import com.snnsportmed.edgeapp.dto.response.JwtUnauthorizedErrorResponse;
import com.snnsportmed.edgeapp.service.ProxyService;
import com.snnsportmed.edgeapp.util.ProxyRequestPathUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/proxy")
@RequiredArgsConstructor
@Tag(name = "Proxy", description = "Forward allowed Edge API requests to configured upstream services")
public class ProxyController {

    private final ProxyService proxyService;

    @Operation(
            summary = "Forward proxy request",
            description =
                    "Forwards an authenticated GET, POST, or PUT request to a configured upstream service and route.")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Successful upstream response. Body and content type are returned from the upstream service.",
                    content = @Content(
                            schema = @Schema(type = "string", format = "binary"))),
            @ApiResponse(
                    responseCode = "401",
                    description = "Missing, invalid, or expired JWT bearer token",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = JwtUnauthorizedErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "error": "unauthorized",
                                      "error_code": "AUTH_TOKEN_INVALID"
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "403",
                    description = "Configured route or HTTP method is not allowed for the service (PROXY_ROUTE_NOT_ALLOWED)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "status": 403,
                                      "error_code": "PROXY_ROUTE_NOT_ALLOWED",
                                      "message": "Route or http-method not allowed"
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Proxy service name is not configured (PROXY_SERVICE_NOT_FOUND)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "status": 404,
                                      "error_code": "PROXY_SERVICE_NOT_FOUND",
                                      "message": "Unknown service: bridgee"
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "502",
                    description = "Downstream request failed before a response was received (BAD_GATEWAY)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "status": 502,
                                      "error_code": "BAD_GATEWAY",
                                      "message": "Downstream request failed"
                                    }
                                    """))),
            @ApiResponse(
                    responseCode = "503",
                    description = "Route requires facility authentication but facility bearer token is not configured",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(
                    responseCode = "500",
                    description = "Unexpected server error",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    @RequestMapping(
            value = "/{service}/**",
            method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT}
    )
    public ResponseEntity<?> proxy(
            @PathVariable String service,
            HttpMethod method,
            HttpServletRequest request,
            @RequestBody(required = false) byte[] body
    ) {
        String remainingPath = ProxyRequestPathUtil.extractRemainingPathAfterServiceName(request, service);

        return proxyService.forward(
                service,
                remainingPath,
                method,
                request,
                body
        );
    }

}