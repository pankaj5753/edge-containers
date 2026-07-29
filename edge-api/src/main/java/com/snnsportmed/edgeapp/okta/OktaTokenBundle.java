package com.snnsportmed.edgeapp.okta;

public record OktaTokenBundle(String accessToken, String idToken, String tokenType, long expiresIn) {}
