package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * OpenAPI schema for MFA challenge errors that may include alternate MFA options.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "MFA challenge error envelope")
public class MfaChallengeErrorResponse {

    @Schema(description = "Response status. Usually \"error\"; \"400\" for controller validation.", example = "error")
    private String status;

    @JsonProperty("error_code")
    @Schema(description = "Machine-readable error code", example = "TOO_MANY_REQUESTS")
    private String errorCode;

    @Schema(description = "Human-readable error message")
    private String message;

    @Schema(description = "Whether the client should retry the same request", example = "true")
    private boolean retry;

    @JsonProperty("mfa_options")
    @Schema(description = "Alternate MFA factors when delivery fails or resend is rate limited")
    private List<MfaOptionResponse> mfaOptions;
}
