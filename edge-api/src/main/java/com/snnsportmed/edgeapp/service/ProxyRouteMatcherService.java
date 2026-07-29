package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import org.springframework.http.HttpMethod;

import java.util.Optional;

public interface ProxyRouteMatcherService {

    Optional<ProxyPropertiesConfig.ProxyRouteConfig> findMatchingRoute(
            ProxyPropertiesConfig.ProxyServiceConfig serviceConfig,
            String requestPath,
            HttpMethod method
    );
}
