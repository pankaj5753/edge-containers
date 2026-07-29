package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.dto.request.MfaChallengeRequest;
import com.snnsportmed.edgeapp.dto.request.MfaVerifyRequest;
import com.snnsportmed.edgeapp.dto.request.TokenRefreshRequest;
import com.snnsportmed.edgeapp.dto.request.UserLoginRequest;
import com.snnsportmed.edgeapp.dto.response.LoginMfaRequiredResponse;
import org.springframework.http.ResponseEntity;

public interface UserAuthenticationService {

    ResponseEntity<LoginMfaRequiredResponse> login(UserLoginRequest request, String clientIp);

    ResponseEntity<?> challenge(MfaChallengeRequest request, String clientIp);

    ResponseEntity<?> verify(MfaVerifyRequest request, String clientIp);

    /** Cognito token refresh; success-side audit user is derived from returned {@code id_token}. */
    ResponseEntity<?> refresh(TokenRefreshRequest request, String clientIp);
}
