package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import com.snnsportmed.edgeapp.enums.AuthStrategy;
import com.snnsportmed.edgeapp.service.ProxyRouteMatcherService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ProxyRouteMatcherService")
class ProxyRouteMatcherServiceImplTest {

    private ProxyRouteMatcherService matcher;

    @BeforeEach
    void setUp() {
        matcher = new ProxyRouteMatcherServiceImpl();
    }

    @Test
    @DisplayName("returns empty when service config is null")
    void findMatchingRoute_nullServiceConfig() {
        assertThat(matcher.findMatchingRoute(null, "/any", HttpMethod.GET)).isEmpty();
    }

    @Test
    @DisplayName("returns empty when routes list is null")
    void findMatchingRoute_nullRoutes() {
        ProxyPropertiesConfig.ProxyServiceConfig cfg = new ProxyPropertiesConfig.ProxyServiceConfig();
        cfg.setRoutes(null);
        assertThat(matcher.findMatchingRoute(cfg, "/any", HttpMethod.GET)).isEmpty();
    }

    @Test
    @DisplayName("returns empty when no path matches")
    void findMatchingRoute_noPathMatch() {
        ProxyPropertiesConfig.ProxyServiceConfig cfg = serviceWithRoute("/api/**", HttpMethod.GET);
        assertThat(matcher.findMatchingRoute(cfg, "/other", HttpMethod.GET)).isEmpty();
    }

    @Test
    @DisplayName("returns empty when path matches but HTTP method does not")
    void findMatchingRoute_methodMismatch() {
        ProxyPropertiesConfig.ProxyServiceConfig cfg = serviceWithRoute("/clp/**", HttpMethod.GET);
        assertThat(matcher.findMatchingRoute(cfg, "/clp/x", HttpMethod.POST)).isEmpty();
    }

    @Test
    @DisplayName("matches ant pattern with single path segment")
    void findMatchingRoute_singleSegmentWildcard() {
        ProxyPropertiesConfig.ProxyServiceConfig cfg = serviceWithRoute("/clp/**", HttpMethod.GET);
        assertThat(matcher.findMatchingRoute(cfg, "/clp/doc", HttpMethod.GET))
                .isPresent()
                .get()
                .satisfies(r -> assertThat(r.getPath()).isEqualTo("/clp/**"));
    }

    @Test
    @DisplayName("matches exact path pattern")
    void findMatchingRoute_exactPath() {
        ProxyPropertiesConfig.ProxyServiceConfig cfg = serviceWithRoute("/subscription-validation", HttpMethod.PUT);
        assertThat(matcher.findMatchingRoute(cfg, "/subscription-validation", HttpMethod.PUT)).isPresent();
    }

    @Test
    @DisplayName("ignores routes with null path pattern")
    void findMatchingRoute_skipsNullPath() {
        ProxyPropertiesConfig.ProxyRouteConfig withNullPath = new ProxyPropertiesConfig.ProxyRouteConfig();
        withNullPath.setPath(null);
        withNullPath.setMethods(List.of(HttpMethod.GET));
        withNullPath.setAuthStrategy(AuthStrategy.PASSTHROUGH);

        ProxyPropertiesConfig.ProxyRouteConfig good = new ProxyPropertiesConfig.ProxyRouteConfig();
        good.setPath("/ok/**");
        good.setMethods(List.of(HttpMethod.GET));
        good.setAuthStrategy(AuthStrategy.PASSTHROUGH);

        ProxyPropertiesConfig.ProxyServiceConfig cfg = new ProxyPropertiesConfig.ProxyServiceConfig();
        cfg.setRoutes(List.of(withNullPath, good));

        assertThat(matcher.findMatchingRoute(cfg, "/ok/x", HttpMethod.GET)).isPresent();
    }

    @Test
    @DisplayName("returns first matching route when multiple patterns match")
    void findMatchingRoute_firstWins() {
        ProxyPropertiesConfig.ProxyRouteConfig first = route("/overlap/**", HttpMethod.GET, AuthStrategy.NONE);
        ProxyPropertiesConfig.ProxyRouteConfig second = route("/overlap/**", HttpMethod.GET, AuthStrategy.PASSTHROUGH);
        ProxyPropertiesConfig.ProxyServiceConfig cfg = new ProxyPropertiesConfig.ProxyServiceConfig();
        cfg.setRoutes(List.of(first, second));

        assertThat(matcher.findMatchingRoute(cfg, "/overlap/a", HttpMethod.GET))
                .get()
                .extracting(ProxyPropertiesConfig.ProxyRouteConfig::getAuthStrategy)
                .isEqualTo(AuthStrategy.NONE);
    }

    @Test
    @DisplayName("returns empty when route methods list is null")
    void findMatchingRoute_nullMethodsOnRoute() {
        ProxyPropertiesConfig.ProxyRouteConfig r = new ProxyPropertiesConfig.ProxyRouteConfig();
        r.setPath("/x/**");
        r.setMethods(null);
        ProxyPropertiesConfig.ProxyServiceConfig cfg = new ProxyPropertiesConfig.ProxyServiceConfig();
        cfg.setRoutes(List.of(r));
        assertThat(matcher.findMatchingRoute(cfg, "/x/y", HttpMethod.GET)).isEmpty();
    }

    private static ProxyPropertiesConfig.ProxyServiceConfig serviceWithRoute(String path, HttpMethod method) {
        ProxyPropertiesConfig.ProxyServiceConfig cfg = new ProxyPropertiesConfig.ProxyServiceConfig();
        cfg.setRoutes(List.of(route(path, method, AuthStrategy.PASSTHROUGH)));
        return cfg;
    }

    private static ProxyPropertiesConfig.ProxyRouteConfig route(String path, HttpMethod method, AuthStrategy strategy) {
        ProxyPropertiesConfig.ProxyRouteConfig r = new ProxyPropertiesConfig.ProxyRouteConfig();
        r.setPath(path);
        r.setMethods(List.of(method));
        r.setAuthStrategy(strategy);
        return r;
    }
}
