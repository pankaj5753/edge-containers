package com.snnsportmed.edgeapp.okta;

public sealed interface IdxChallengeResult {

    record Success(String newStateHandle, String message) implements IdxChallengeResult {}

    record SessionExpired() implements IdxChallengeResult {}

    record DeliveryFailed() implements IdxChallengeResult {}

    /** Okta IDX rate limit / too-many-requests on challenge or resend. */
    record DeliveryRateLimited(String message) implements IdxChallengeResult {}
}
