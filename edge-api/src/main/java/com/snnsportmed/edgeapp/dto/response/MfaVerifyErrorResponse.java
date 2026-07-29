package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * OpenAPI schema for MFA verify errors that may include remaining attempts.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "MFA verify error envelope")
public class MfaVerifyErrorResponse {

    @Schema(description = "Response status. Usually \"error\"; \"400\" for controller validation.", example = "error")
    private String status;

    @JsonProperty("error_code")
    @Schema(description = "Machine-readable error code", example = "INVALID_MFA_CODE")
    private String errorCode;

    @Schema(description = "Human-readable error message")
    private String message;

    @Schema(description = "Whether the client should retry the same request", example = "true")
    private boolean retry;

    @JsonProperty("attempts_remaining")
    @Schema(description = "Remaining OTP attempts before MFA lockout (INVALID_MFA_CODE only)", example = "2")
    private Integer attemptsRemaining;
}
