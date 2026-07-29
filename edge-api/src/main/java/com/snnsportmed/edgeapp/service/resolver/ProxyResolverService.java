package com.snnsportmed.edgeapp.service.resolver;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;

import java.util.Optional;

public interface ProxyResolverService {

    Optional<ProxyPropertiesConfig.ProxyServiceConfig> resolveService(String serviceName);
}
