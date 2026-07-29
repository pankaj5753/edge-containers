package com.snnsportmed.edgeapp.okta;

/** Result of submitting an MFA OTP to {@code /idp/idx/challenge/answer}. */
public sealed interface IdxMfaAnswerResult {

    record Success(String interactionCode, String newStateHandle, String tokenEndpointUrl) implements IdxMfaAnswerResult {}

    /** Wrong OTP; optional updated IDX state handle for subsequent attempts. */
    record WrongPasscode(String newStateHandle) implements IdxMfaAnswerResult {}

    record MfaLockedOut() implements IdxMfaAnswerResult {}

    record SessionExpired() implements IdxMfaAnswerResult {}

    record AuthServiceFailure() implements IdxMfaAnswerResult {}
}
