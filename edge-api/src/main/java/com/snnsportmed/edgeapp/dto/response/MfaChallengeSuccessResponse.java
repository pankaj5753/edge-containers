package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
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
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "MFA challenge success (first send or resend)")
public class MfaChallengeSuccessResponse {

    @Schema(description = "mfa_sent on first challenge; mfa_resent when resend=true", example = "mfa_sent")
    private String status;

    @JsonProperty("session_id")
    @Schema(description = "Edge session id (unchanged)", example = "edge-sess-a1b2c3d4e5")
    private String sessionId;

    @JsonProperty("mfa_method")
    @Schema(description = "Factor that received the code", example = "sms")
    private String mfaMethod;

    @Schema(description = "Delivery confirmation with masked destination hint")
    private String message;
}
