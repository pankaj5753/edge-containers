package com.snnsportmed.edgeapp.config;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Data
@Validated
@ConfigurationProperties(prefix = "smart-link")
public class SmartLinkProperties {

    @NotBlank
    private String baseUrl = "http://localhost:8080";

    private Duration requestTimeout = Duration.ofSeconds(60);

    private String defaultCallingAeTitle = "EDGE_SVC";

    private String defaultCalledAeTitle = "SMARTLINK_DCM";
}
