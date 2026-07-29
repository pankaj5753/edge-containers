package com.snnsportmed.edgeapp.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MfaVerifyRequest {

    @JsonProperty("session_id")
    private String sessionId;

    @JsonProperty("mfa_code")
    private String mfaCode;
}
