package com.snnsportmed.edgeapp.okta;

import com.snnsportmed.edgeapp.dto.response.MfaOptionResponse;

import java.util.Map;

public record MfaOptionBinding(
        String type,
        String label,
        String hint,
        Map<String, Object> challengeAuthenticatorBody
) {

    public MfaOptionResponse toMfaOptionResponse() {
        return MfaOptionResponse.builder()
                .type(type)
                .label(label)
                .hint(hint)
                .build();
    }
}
