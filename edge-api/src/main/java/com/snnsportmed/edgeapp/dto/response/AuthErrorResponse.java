package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * OpenAPI schema for auth errors that do not include MFA-specific fields.
 * Runtime responses use {@link StructuredAuthErrorResponse} with the same core fields.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Auth error envelope for login and token refresh")
public class AuthErrorResponse {

    @Schema(
            description = "Response status. Usually \"error\" from exception handlers; \"400\" for controller validation.",
            example = "error")
    private String status;

    @JsonProperty("error_code")
    @Schema(description = "Machine-readable error code", example = "TOKEN_EXPIRED")
    private String errorCode;

    @Schema(description = "Human-readable error message")
    private String message;

    @Schema(description = "Whether the client should retry the same request", example = "false")
    private boolean retry;
}
