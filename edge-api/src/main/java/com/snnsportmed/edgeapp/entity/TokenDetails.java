package com.snnsportmed.edgeapp.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TokenDetails {

    @JsonProperty("access_token")
    private String accesstoken;

    @JsonProperty("token_type")
    private String tokentype;

    @JsonProperty("expires_in")
    private String expiresin;

    @JsonProperty("refresh_token")
    private String refreshtoken;
}
