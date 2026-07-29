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
public class TokenRefreshRequest {

    @JsonProperty("refresh_token")
    private String refreshToken;

    @JsonProperty("client_identifier")
    private String clientIdentifier;
}
