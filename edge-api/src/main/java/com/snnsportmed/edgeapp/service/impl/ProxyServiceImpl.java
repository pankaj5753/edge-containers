package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import com.snnsportmed.edgeapp.exception.ProxyHttpMethodNotAllowedException;
import com.snnsportmed.edgeapp.exception.ProxyRouteException;
import com.snnsportmed.edgeapp.exception.ProxyServiceNotFoundException;
import com.snnsportmed.edgeapp.service.ProxyCallAuditService;
import com.snnsportmed.edgeapp.service.ProxyRouteMatcherService;
import com.snnsportmed.edgeapp.service.ProxyService;
import com.snnsportmed.edgeapp.service.proxy.ProxyAuthHeaderProcessor;
import com.snnsportmed.edgeapp.security.JwtUsernameExtractor;
import com.snnsportmed.edgeapp.util.ProxyHeaderNamesUtil;
import com.snnsportmed.edgeapp.service.resolver.ProxyServiceResolver;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.core.io.InputStreamResource;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProxyServiceImpl implements ProxyService {

    private final HttpClient outboundHttpClient;
    private final ProxyServiceResolver proxyServiceResolver;
    private final ProxyRouteMatcherService proxyRouteMatcherService;
    private final ProxyAuthHeaderProcessor proxyAuthHeaderProcessor;
    private final ProxyCallAuditService proxyCallAuditService;

    @Override
    public ResponseEntity<?> forward(
            String serviceName,
            String remainingPath,
            HttpMethod method,
            HttpServletRequest incomingRequest,
            byte[] requestBody
    ) {
        String user = JwtUsernameExtractor.resolveUsernameFromSecurityContext().orElse("");
        String correlationId = resolveCorrelationId(incomingRequest);
        final String queryString = incomingRequest != null ? incomingRequest.getQueryString() : null;

        ProxyPropertiesConfig.ProxyServiceConfig serviceConfig = proxyServiceResolver.resolveService(serviceName)
                .orElseThrow(() -> {
                    log.info(
                            "proxy rejected: service={}, targetPath={}, queryString={}, httpmethod={}, user={}, correlationId={}, status={}, reason={}",
                            serviceName,
                            remainingPath,
                            queryString,
                            method.name(),
                            user,
                            correlationId,
                            HttpStatus.NOT_FOUND.value(),
                            "unknown service"
                    );
                    proxyCallAuditService.logFailed(
                            incomingRequest,
                            serviceName,
                            remainingPath,
                            queryString,
                            method.name(),
                            user,
                            HttpStatus.NOT_FOUND.value(),
                            "unknown service"
                    );
                    return new ProxyServiceNotFoundException(serviceName);
                });

        ProxyPropertiesConfig.ProxyRouteConfig matchedRoute = proxyRouteMatcherService.findMatchingRoute(
                        serviceConfig,
                        remainingPath,
                        method
                )
                .orElseThrow(() -> {
                    log.info(
                            "proxy rejected: service={}, targetPath={}, queryString={}, httpmethod={}, user={}, correlationId={}, status={}, reason={}",
                            serviceName,
                            remainingPath,
                            queryString,
                            method.name(),
                            user,
                            correlationId,
                            HttpStatus.FORBIDDEN.value(),
                            "route or http-method not allowed"
                    );
                    proxyCallAuditService.logFailed(
                            incomingRequest,
                            serviceName,
                            remainingPath,
                            queryString,
                            method.name(),
                            user,
                            HttpStatus.FORBIDDEN.value(),
                            "route or http-method not allowed"
                    );
                    return new ProxyRouteException("Route or http-method not allowed");
                });

        URI targetUri = buildTargetUri(
                serviceConfig.getBaseUrl(),
                remainingPath,
                incomingRequest.getQueryString()
        );

        HttpHeaders outboundHeaders = copyRequestHeaders(incomingRequest);
        stripHopByHopHeaders(outboundHeaders);

        if (!CollectionUtils.isEmpty(matchedRoute.getHeaders())) {
            for (Map.Entry<String, String> entry : matchedRoute.getHeaders().entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    outboundHeaders.set(entry.getKey(), entry.getValue());
                }
            }
        }

        proxyAuthHeaderProcessor.apply(matchedRoute, outboundHeaders);

        byte[] bodyBytes = requiresBody(method)
                ? (requestBody != null ? requestBody : new byte[0])
                : null;

        final HttpRequest upstreamRequest;
        try {
            upstreamRequest = buildUpstreamRequest(
                    targetUri,
                    method,
                    outboundHeaders,
                    serviceConfig.getTimeoutSeconds(),
                    bodyBytes
            );
        } catch (ProxyHttpMethodNotAllowedException ex) {
            proxyCallAuditService.logFailed(
                    incomingRequest,
                    serviceName,
                    remainingPath,
                    queryString,
                    method.name(),
                    user,
                    ex.getStatus().value(),
                    ex.getMessage()
            );
            throw ex;
        }

        proxyCallAuditService.logInitiated(
                incomingRequest,
                serviceName,
                remainingPath,
                queryString,
                method.name(),
                user
        );

        try {
            HttpResponse<InputStream> upstream = outboundHttpClient.send(
                    upstreamRequest,
                    HttpResponse.BodyHandlers.ofInputStream()
            );

            int upstreamStatusCode = upstream.statusCode();
            HttpStatusCode statusCode = HttpStatusCode.valueOf(upstreamStatusCode);
            HttpHeaders responseHeaders = toSpringHeaders(upstream.headers());

            if (upstreamStatusCode >= 400) {
                byte[] errorBody;
                try (InputStream errorStream = upstream.body()) {
                    errorBody = errorStream.readAllBytes();
                }
                log.info(
                        "proxy completed: service={}, targetPath={}, queryString={}, httpmethod={}, user={}, correlationId={}, status={}",
                        serviceName,
                        remainingPath,
                        queryString,
                        method.name(),
                        user,
                        correlationId,
                        upstreamStatusCode
                );
                proxyCallAuditService.logFailed(
                        incomingRequest,
                        serviceName,
                        remainingPath,
                        queryString,
                        method.name(),
                        user,
                        upstreamStatusCode,
                        "Upstream returned error status"
                );
                return new ResponseEntity<>(errorBody, responseHeaders, statusCode);
            }

            responseHeaders.remove(HttpHeaders.CONTENT_LENGTH);

            InputStream upstreamBody = upstream.body();
            AtomicBoolean completionLogged = new AtomicBoolean();
            InputStream bodyForClient = new FilterInputStream(upstreamBody) {
                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        if (completionLogged.compareAndSet(false, true)) {
                            log.info(
                                    "proxy stream completed: service={}, targetPath={}, queryString={}, httpmethod={}, user={}, correlationId={}, status={}",
                                    serviceName,
                                    remainingPath,
                                    queryString,
                                    method.name(),
                                    user,
                                    correlationId,
                                    upstreamStatusCode
                            );
                            proxyCallAuditService.logSuccess(
                                    incomingRequest,
                                    serviceName,
                                    remainingPath,
                                    queryString,
                                    method.name(),
                                    user,
                                    upstreamStatusCode
                            );
                        }
                    }
                }
            };

            return new ResponseEntity<>(new InputStreamResource(bodyForClient), responseHeaders, statusCode);

        } catch (Exception ex) {
            proxyCallAuditService.logFailed(
                    incomingRequest,
                    serviceName,
                    remainingPath,
                    queryString,
                    method.name(),
                    user,
                    null,
                    "Downstream request failed"
            );
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Downstream request failed", ex);
        }
    }

    private HttpRequest buildUpstreamRequest(
            URI targetUri,
            HttpMethod method,
            HttpHeaders headers,
            int timeoutSeconds,
            byte[] bodyBytes
    ) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(targetUri)
                .timeout(Duration.ofSeconds(Math.max(1, timeoutSeconds)));

        headers.forEach((name, values) -> {
            if (ProxyHeaderNamesUtil.isHopByHop(name)
                    || ProxyHeaderNamesUtil.isRestrictedForJdkHttpClientRequest(name)) {
                return;
            }
            for (String value : values) {
                builder.header(name, value);
            }
        });

        if (HttpMethod.GET.equals(method)) {
            return builder.GET().build();
        }
        if (HttpMethod.POST.equals(method)) {
            byte[] body = bodyBytes != null ? bodyBytes : new byte[0];
            return builder.POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        }
        if (HttpMethod.PUT.equals(method)) {
            byte[] body = bodyBytes != null ? bodyBytes : new byte[0];
            return builder.PUT(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        }

        throw new ProxyHttpMethodNotAllowedException(method);
    }

    private URI buildTargetUri(String baseUrl, String remainingPath, String queryString) {
        String normalizedPath = normalizePath(remainingPath);

        UriComponentsBuilder uriBuilder = UriComponentsBuilder
                .fromUriString(baseUrl)
                .path(normalizedPath);

        if (queryString != null && !queryString.isBlank()) {
            uriBuilder.query(queryString);
        }

        return uriBuilder.build(true).toUri();
    }

    private String normalizePath(String remainingPath) {
        if (remainingPath == null || remainingPath.isBlank()) {
            return "";
        }
        return remainingPath.startsWith("/") ? remainingPath : "/" + remainingPath;
    }

    private boolean requiresBody(HttpMethod method) {
        return HttpMethod.POST.equals(method) || HttpMethod.PUT.equals(method);
    }

    private HttpHeaders copyRequestHeaders(HttpServletRequest request) {
        HttpHeaders headers = new HttpHeaders();

        Enumeration<String> headerNames = request.getHeaderNames();
        if (headerNames == null) {
            return headers;
        }

        while (headerNames.hasMoreElements()) {
            String headerName = headerNames.nextElement();
            Enumeration<String> values = request.getHeaders(headerName);

            if (values == null) {
                continue;
            }

            for (String value : Collections.list(values)) {
                headers.add(headerName, value);
            }
        }

        return headers;
    }

    private void stripHopByHopHeaders(HttpHeaders headers) {
        headers.keySet().removeIf(ProxyHeaderNamesUtil::isHopByHop);
    }

    private static String resolveCorrelationId(HttpServletRequest incomingRequest) {
        if (incomingRequest == null) {
            return "";
        }
        String id = incomingRequest.getHeader("X-Request-Id");
        if (StringUtils.hasText(id)) {
            return id.trim();
        }
        id = incomingRequest.getHeader("X-Correlation-Id");
        return StringUtils.hasText(id) ? id.trim() : "";
    }

    private HttpHeaders toSpringHeaders(java.net.http.HttpHeaders upstream) {
        HttpHeaders spring = new HttpHeaders();
        upstream.map().forEach((name, values) -> {
            if (!ProxyHeaderNamesUtil.isHopByHop(name)) {
                for (String value : values) {
                    spring.add(name, value);
                }
            }
        });
        return spring;
    }
}
