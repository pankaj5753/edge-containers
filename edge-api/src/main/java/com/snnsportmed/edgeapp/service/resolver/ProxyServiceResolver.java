package com.snnsportmed.edgeapp.service.resolver;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class ProxyServiceResolver implements ProxyResolverService {

    private final ProxyPropertiesConfig proxyPropertiesConfig;

    @Override
    public Optional<ProxyPropertiesConfig.ProxyServiceConfig> resolveService(String serviceName) {
        if (proxyPropertiesConfig.getServices() == null) {
            return Optional.empty();
        }

        return Optional.ofNullable(proxyPropertiesConfig.getServices().get(serviceName));
    }
}