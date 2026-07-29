package com.snnsportmed.edgeapp.config;

import com.snnsportmed.edgeapp.enums.AuthStrategy;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Data
@Component
@ConfigurationProperties(prefix = "proxy")
public class ProxyPropertiesConfig {

    /**
     * Bearer token (with or without "Bearer " prefix) used when a route declares {@code auth-strategy: facility}.
     */
    private String facilityBearerToken = "";

    private Map<String, ProxyServiceConfig> services = new HashMap<>();
    private DownloadsConfig downloads = new DownloadsConfig();

    @Data
    public static class ProxyServiceConfig {
        private String baseUrl;
        private int timeoutSeconds = 30;
        private List<ProxyRouteConfig> routes = new ArrayList<>();
    }

    @Data
    public static class ProxyRouteConfig {
        private String path;
        private List<HttpMethod> methods = new ArrayList<>();
        private AuthStrategy authStrategy = AuthStrategy.NONE;
        private Map<String, String> headers = new HashMap<>();
    }

    @Data
    public static class DownloadsConfig {
        private int timeoutSeconds = 120;
        private List<String> allowedDomains = new ArrayList<>();
        private List<String> allowedExtensions = new ArrayList<>();
        /** Entries formatted as {@code bucket:region}, e.g. {@code mic-dev1-bucket-lens-media:us-east-1}. */
        private List<String> allowedBuckets = new ArrayList<>();
    }
}