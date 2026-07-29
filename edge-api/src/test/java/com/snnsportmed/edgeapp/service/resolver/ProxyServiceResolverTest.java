package com.snnsportmed.edgeapp.service.resolver;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProxyServiceResolver")
class ProxyServiceResolverTest {

    @Mock
    private ProxyPropertiesConfig proxyPropertiesConfig;

    private ProxyServiceResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new ProxyServiceResolver(proxyPropertiesConfig);
    }

    @Test
    @DisplayName("returns empty when services map is null")
    void resolveService_nullMap() {
        when(proxyPropertiesConfig.getServices()).thenReturn(null);
        assertThat(resolver.resolveService("bridge")).isEmpty();
    }

    @Test
    @DisplayName("returns empty for unknown service name")
    void resolveService_unknown() {
        when(proxyPropertiesConfig.getServices()).thenReturn(new HashMap<>());
        assertThat(resolver.resolveService("unknown")).isEmpty();
    }

    @Test
    @DisplayName("returns config for known service")
    void resolveService_found() {
        ProxyPropertiesConfig.ProxyServiceConfig bridge = new ProxyPropertiesConfig.ProxyServiceConfig();
        bridge.setBaseUrl("http://localhost:1");
        Map<String, ProxyPropertiesConfig.ProxyServiceConfig> services = new HashMap<>();
        services.put("bridge", bridge);
        when(proxyPropertiesConfig.getServices()).thenReturn(services);

        assertThat(resolver.resolveService("bridge"))
                .isPresent()
                .get()
                .isSameAs(bridge);
    }

    @Test
    @DisplayName("returns empty when service key exists but value is null")
    void resolveService_nullEntry() {
        Map<String, ProxyPropertiesConfig.ProxyServiceConfig> services = new HashMap<>();
        services.put("bridge", null);
        when(proxyPropertiesConfig.getServices()).thenReturn(services);

        assertThat(resolver.resolveService("bridge")).isEmpty();
    }

    @Test
    @DisplayName("treats service names as case-sensitive keys")
    void resolveService_caseSensitive() {
        ProxyPropertiesConfig.ProxyServiceConfig cfg = new ProxyPropertiesConfig.ProxyServiceConfig();
        Map<String, ProxyPropertiesConfig.ProxyServiceConfig> services = Map.of("mic", cfg);
        when(proxyPropertiesConfig.getServices()).thenReturn(services);

        assertThat(resolver.resolveService("mic")).isPresent();
        assertThat(resolver.resolveService("MIC")).isEmpty();
    }
}
