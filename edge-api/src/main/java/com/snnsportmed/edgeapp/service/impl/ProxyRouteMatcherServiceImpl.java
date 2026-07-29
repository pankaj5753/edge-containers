package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import com.snnsportmed.edgeapp.service.ProxyRouteMatcherService;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;
import org.springframework.util.AntPathMatcher;

import java.util.Optional;

@Service
public class ProxyRouteMatcherServiceImpl implements ProxyRouteMatcherService {

    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    @Override
    public Optional<ProxyPropertiesConfig.ProxyRouteConfig> findMatchingRoute(
            ProxyPropertiesConfig.ProxyServiceConfig serviceConfig,
            String requestPath,
            HttpMethod method
    ) {
        if (serviceConfig == null || serviceConfig.getRoutes() == null) {
            return Optional.empty();
        }

        return serviceConfig.getRoutes().stream()
                .filter(route -> route.getPath() != null)
                .filter(route -> pathMatcher.match(route.getPath(), requestPath))
                .filter(route -> route.getMethods() != null && route.getMethods().contains(method))
                .findFirst();
    }
}