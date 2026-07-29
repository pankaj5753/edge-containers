package com.snnsportmed.edgeapp.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.snnsportmed.edgeapp.entity.TokenDetails;
import com.snnsportmed.edgeapp.entity.UserDetails;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserAuthenticationResponse {

    private String status;

    @JsonProperty("session_id")
    private String sessionid;

    @JsonProperty("user")
    private UserDetails user;

    @JsonProperty("token")
    private TokenDetails tokendetails;

}
