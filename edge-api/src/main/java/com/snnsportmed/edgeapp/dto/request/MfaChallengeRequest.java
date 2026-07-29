package com.snnsportmed.edgeapp.dto.request;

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
@Schema(description = "MFA challenge or resend request")
public class MfaChallengeRequest {

    @JsonProperty("session_id")
    @Schema(description = "Edge session id from login", example = "edge-sess-a1b2c3d4e5")
    private String sessionId;

    @JsonProperty("mfa_method")
    @Schema(description = "MFA factor to challenge or resend", example = "sms", allowableValues = {"sms", "email"})
    private String mfaMethod;

    @Schema(
            description = """
                    When true, re-delivers the OTP on the **active** factor via Okta /idp/idx/challenge/resend \
                    (invalidates the previous code). When absent or false, initiates a new challenge via Okta \
                    /idp/idx/challenge. Resend requires a prior challenge for the same mfa_method. The tablet may \
                    call resend repeatedly while the session is valid (idempotent), subject to Okta rate limits.""",
            example = "true")
    private Boolean resend;
}
