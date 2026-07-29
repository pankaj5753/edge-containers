package com.snnsportmed.edgeapp.service.proxy;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import com.snnsportmed.edgeapp.enums.AuthStrategy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProxyAuthHeaderProcessor")
class ProxyAuthHeaderProcessorTest {

    @Mock
    private ProxyPropertiesConfig proxyPropertiesConfig;

    @InjectMocks
    private ProxyAuthHeaderProcessor processor;

    @Test
    @DisplayName("PASSTHROUGH leaves Authorization unchanged")
    void passthrough_leavesAuthorization() {
        HttpHeaders outbound = new HttpHeaders();
        outbound.setBearerAuth("tablet-token");
        ProxyPropertiesConfig.ProxyRouteConfig route = route(AuthStrategy.PASSTHROUGH);

        processor.apply(route, outbound);

        assertThat(outbound.getFirst(HttpHeaders.AUTHORIZATION)).contains("tablet-token");
    }

    @Test
    @DisplayName("NONE removes Authorization")
    void none_removesAuthorization() {
        HttpHeaders outbound = new HttpHeaders();
        outbound.setBearerAuth("tablet-token");
        ProxyPropertiesConfig.ProxyRouteConfig route = route(AuthStrategy.NONE);

        processor.apply(route, outbound);

        assertThat(outbound.get(HttpHeaders.AUTHORIZATION)).isNull();
    }

    @Test
    @DisplayName("null auth strategy defaults to NONE and strips Authorization")
    void nullStrategy_defaultsToNone() {
        HttpHeaders outbound = new HttpHeaders();
        outbound.setBearerAuth("x");
        ProxyPropertiesConfig.ProxyRouteConfig route = new ProxyPropertiesConfig.ProxyRouteConfig();
        route.setAuthStrategy(null);

        processor.apply(route, outbound);

        assertThat(outbound.get(HttpHeaders.AUTHORIZATION)).isNull();
    }

    @Test
    @DisplayName("FACILITY sets Bearer from raw token when prefix missing")
    void facility_addsBearerPrefix() {
        when(proxyPropertiesConfig.getFacilityBearerToken()).thenReturn("secret");
        HttpHeaders outbound = new HttpHeaders();
        outbound.setBearerAuth("tablet");
        ProxyPropertiesConfig.ProxyRouteConfig route = route(AuthStrategy.FACILITY);

        processor.apply(route, outbound);

        assertThat(outbound.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer secret");
    }

    @Test
    @DisplayName("FACILITY preserves existing Bearer prefix on configured token")
    void facility_preservesBearerPrefix() {
        when(proxyPropertiesConfig.getFacilityBearerToken()).thenReturn("Bearer already");
        HttpHeaders outbound = new HttpHeaders();
        ProxyPropertiesConfig.ProxyRouteConfig route = route(AuthStrategy.FACILITY);

        processor.apply(route, outbound);

        assertThat(outbound.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer already");
    }

    @Test
    @DisplayName("FACILITY is case-insensitive for Bearer prefix")
    void facility_bearerPrefixCaseInsensitive() {
        when(proxyPropertiesConfig.getFacilityBearerToken()).thenReturn("bearer lower");
        HttpHeaders outbound = new HttpHeaders();
        ProxyPropertiesConfig.ProxyRouteConfig route = route(AuthStrategy.FACILITY);

        processor.apply(route, outbound);

        assertThat(outbound.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("bearer lower");
    }

    @Test
    @DisplayName("FACILITY with blank token throws SERVICE_UNAVAILABLE")
    void facility_blankToken_throws() {
        when(proxyPropertiesConfig.getFacilityBearerToken()).thenReturn("   ");
        HttpHeaders outbound = new HttpHeaders();
        ProxyPropertiesConfig.ProxyRouteConfig route = route(AuthStrategy.FACILITY);

        assertThatThrownBy(() -> processor.apply(route, outbound))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("FACILITY with null token throws SERVICE_UNAVAILABLE")
    void facility_nullToken_throws() {
        when(proxyPropertiesConfig.getFacilityBearerToken()).thenReturn(null);
        HttpHeaders outbound = new HttpHeaders();
        ProxyPropertiesConfig.ProxyRouteConfig route = route(AuthStrategy.FACILITY);

        assertThatThrownBy(() -> processor.apply(route, outbound))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    private static ProxyPropertiesConfig.ProxyRouteConfig route(AuthStrategy strategy) {
        ProxyPropertiesConfig.ProxyRouteConfig r = new ProxyPropertiesConfig.ProxyRouteConfig();
        r.setAuthStrategy(strategy);
        return r;
    }
}
