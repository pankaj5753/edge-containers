package com.snnsportmed.edgeapp.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Data
@Validated
@ConfigurationProperties(prefix = "okta")
public class OktaProperties {

    private String domain;

    private String clientId;

    private String clientSecret;

    private String redirectUri;

    private String authorizationServerId = "default";

    private String scopes = "openid profile email offline_access";

    private Duration requestTimeout = Duration.ofSeconds(30);
}
