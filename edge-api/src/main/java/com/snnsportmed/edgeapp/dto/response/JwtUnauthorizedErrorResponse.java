package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "JWT bearer token validation error")
public class JwtUnauthorizedErrorResponse {

    @Schema(description = "Authentication error", example = "unauthorized")
    private String error;

    @JsonProperty("error_code")
    @Schema(description = "Machine-readable JWT validation error code", example = "AUTH_TOKEN_INVALID")
    private String errorCode;
}
