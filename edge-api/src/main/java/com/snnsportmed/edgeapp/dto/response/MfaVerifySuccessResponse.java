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
@Schema(
        name = "AuthTokenResponse",
        description = "Cognito session tokens returned by MFA verify and token refresh")
public class MfaVerifySuccessResponse {

    @Schema(description = "Outcome status", example = "success")
    private String status;

    @JsonProperty("access_token")
    @Schema(description = "Cognito access token")
    private String accessToken;

    @JsonProperty("id_token")
    @Schema(description = "Cognito ID token")
    private String idToken;

    @JsonProperty("token_type")
    @Schema(description = "Token type", example = "Bearer")
    private String tokenType;

    @JsonProperty("expires_in")
    @Schema(description = "Access token lifetime in seconds", example = "3600")
    private Long expiresIn;

    @JsonProperty("refresh_token")
    @Schema(description = "Cognito refresh token")
    private String refreshToken;
}
