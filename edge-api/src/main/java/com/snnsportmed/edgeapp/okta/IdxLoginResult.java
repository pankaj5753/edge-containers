package com.snnsportmed.edgeapp.okta;

import java.util.List;

public sealed interface IdxLoginResult {

    record MfaRequired(String stateHandle, String codeVerifier, List<MfaOptionBinding> mfaOptions) implements IdxLoginResult {}

    enum FailureKind {
        INVALID_CREDENTIALS,
        AUTH_SERVICE_ERROR
    }

    record Failure(FailureKind kind) implements IdxLoginResult {}
}
