package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class StructuredAuthErrorResponse {

    private String status;

    @JsonProperty("error_code")
    private String errorCode;

    private String message;

    private boolean retry;

    @JsonProperty("attempts_remaining")
    private Integer attemptsRemaining;

    private Boolean resend;

    @JsonProperty("mfa_options")
    private List<MfaOptionResponse> mfaOptions;
}
