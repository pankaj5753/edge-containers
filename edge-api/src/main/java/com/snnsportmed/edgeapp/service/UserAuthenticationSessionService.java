package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.okta.MfaOptionBinding;

import java.util.List;
import java.util.Optional;

public interface UserAuthenticationSessionService {

    String createSession(String stateHandle, String codeVerifier, String username, List<MfaOptionBinding> mfaOptions);

    Optional<UserAuthenticationSessionState> get(String sessionId);

    void remove(String sessionId);

    void updateStateAfterChallenge(String sessionId, String newStateHandle, String mfaMethod);

    /** Increments failed MFA OTP counter for the session; empty if session no longer exists. */
    Optional<Integer> incrementFailedMfaAttempts(String sessionId);

    /** Updates IDX state handle after an MFA answer attempt (wrong code may rotate handle). */
    void updateStateAfterMfaAnswer(String sessionId, String newStateHandle);
}
