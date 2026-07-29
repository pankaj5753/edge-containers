package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.okta.MfaOptionBinding;

import java.time.Instant;
import java.util.List;

public record UserAuthenticationSessionState(
        String stateHandle,
        String codeVerifier,
        String username,
        Instant createdAt,
        List<MfaOptionBinding> mfaOptions,
        int failedMfaAttempts,
        boolean mfaChallengeInitiated,
        String activeMfaMethod) {

    public UserAuthenticationSessionState withStateHandle(String newHandle) {
        return new UserAuthenticationSessionState(
                newHandle,
                codeVerifier,
                username,
                createdAt,
                mfaOptions,
                failedMfaAttempts,
                mfaChallengeInitiated,
                activeMfaMethod);
    }

    public UserAuthenticationSessionState withFailedMfaAttempts(int attempts) {
        return new UserAuthenticationSessionState(
                stateHandle,
                codeVerifier,
                username,
                createdAt,
                mfaOptions,
                attempts,
                mfaChallengeInitiated,
                activeMfaMethod);
    }

    public UserAuthenticationSessionState withStateAfterChallenge(String newHandle, String mfaMethod) {
        return new UserAuthenticationSessionState(
                newHandle,
                codeVerifier,
                username,
                createdAt,
                mfaOptions,
                failedMfaAttempts,
                true,
                mfaMethod);
    }
}
