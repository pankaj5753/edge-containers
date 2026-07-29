package com.snnsportmed.edgeapp.service.proxy;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import com.snnsportmed.edgeapp.enums.AuthStrategy;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

/**
 * Applies per-route {@link AuthStrategy} to outbound proxy headers after the tablet headers
 * (and any static route headers) have been assembled.
 */
@Component
@RequiredArgsConstructor
public class ProxyAuthHeaderProcessor {

    private final ProxyPropertiesConfig proxyPropertiesConfig;

    public void apply(ProxyPropertiesConfig.ProxyRouteConfig route, HttpHeaders outbound) {
        AuthStrategy strategy = route.getAuthStrategy() != null ? route.getAuthStrategy() : AuthStrategy.NONE;
        switch (strategy) {
            case PASSTHROUGH -> {
                // Forward tablet Authorization. Nothing to apply
            }
            case NONE -> outbound.remove(HttpHeaders.AUTHORIZATION);
            case FACILITY -> applyFacility(outbound);
        }
    }

    private void applyFacility(HttpHeaders outbound) {
        outbound.remove(HttpHeaders.AUTHORIZATION);
        String token = proxyPropertiesConfig.getFacilityBearerToken();
        if (!StringUtils.hasText(token)) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Facility auth is not configured (proxy.facility-bearer-token)"
            );
        }
        String trimmed = token.trim();
        String bearer = trimmed.regionMatches(true, 0, "Bearer ", 0, 7) ? trimmed : "Bearer " + trimmed;
        outbound.set(HttpHeaders.AUTHORIZATION, bearer);
    }
}
