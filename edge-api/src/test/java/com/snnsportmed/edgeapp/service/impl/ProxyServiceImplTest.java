package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.ProxyPropertiesConfig;
import com.snnsportmed.edgeapp.exception.ProxyHttpMethodNotAllowedException;
import com.snnsportmed.edgeapp.exception.ProxyRouteException;
import com.snnsportmed.edgeapp.exception.ProxyServiceNotFoundException;
import com.snnsportmed.edgeapp.service.ProxyCallAuditService;
import com.snnsportmed.edgeapp.enums.AuthStrategy;
import com.snnsportmed.edgeapp.service.ProxyRouteMatcherService;
import com.snnsportmed.edgeapp.service.proxy.ProxyAuthHeaderProcessor;
import com.snnsportmed.edgeapp.service.resolver.ProxyServiceResolver;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProxyServiceImpl")
class ProxyServiceImplTest {

    @Mock
    private ProxyServiceResolver proxyServiceResolver;

    @Mock
    private ProxyRouteMatcherService proxyRouteMatcherService;

    @Mock
    private ProxyAuthHeaderProcessor proxyAuthHeaderProcessor;

    @Mock
    private ProxyCallAuditService proxyCallAuditService;

    private HttpServer httpServer;
    private String baseUrl;
    private ProxyServiceImpl proxyService;

    @BeforeEach
    void setUp() throws Exception {
        httpServer = HttpServer.create(new InetSocketAddress(0), 0);
        httpServer.start();
        int port = httpServer.getAddress().getPort();
        baseUrl = "http://127.0.0.1:" + port + "/api";
        HttpClient client = HttpClient.newHttpClient();
        proxyService = new ProxyServiceImpl(
                client,
                proxyServiceResolver,
                proxyRouteMatcherService,
                proxyAuthHeaderProcessor,
                proxyCallAuditService
        );
        lenient().doNothing().when(proxyCallAuditService).logInitiated(any(), any(), any(), any(), any(), any());
        lenient().doNothing().when(proxyCallAuditService).logSuccess(any(), any(), any(), any(), any(), any(), anyInt());
        lenient().doNothing().when(proxyCallAuditService).logFailed(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @AfterEach
    void tearDown() {
        if (httpServer != null) {
            httpServer.stop(0);
        }
    }

    @Test
    @DisplayName("unknown service returns NOT_FOUND")
    void forward_unknownService() {
        when(proxyServiceResolver.resolveService("nope")).thenReturn(Optional.empty());
        HttpServletRequest req = minimalRequest("GET", "/api/proxy/nope/x", null);

        assertThatThrownBy(() -> proxyService.forward("nope", "/x", HttpMethod.GET, req, null))
                .isInstanceOf(ProxyServiceNotFoundException.class)
                .satisfies(ex -> {
                    ProxyServiceNotFoundException e = (ProxyServiceNotFoundException) ex;
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.getErrorCode()).isEqualTo("PROXY_SERVICE_NOT_FOUND");
                    assertThat(e.getMessage()).contains("nope");
                });
    }

    @Test
    @DisplayName("disallowed route returns FORBIDDEN")
    void forward_routeNotAllowed() {
        stubServiceAndRouteConfig();
        when(proxyRouteMatcherService.findMatchingRoute(any(), eq("/missing"), eq(HttpMethod.GET)))
                .thenReturn(Optional.empty());
        HttpServletRequest req = minimalRequest("GET", "/api/proxy/mic/missing", null);

        assertThatThrownBy(() -> proxyService.forward("mic", "/missing", HttpMethod.GET, req, null))
                .isInstanceOf(ProxyRouteException.class)
                .satisfies(ex -> {
                    ProxyRouteException e = (ProxyRouteException) ex;
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getErrorCode()).isEqualTo("PROXY_ROUTE_NOT_ALLOWED");
                });
    }

    @Test
    @DisplayName("GET success streams upstream body")
    void forward_getSuccess() throws Exception {
        httpServer.createContext("/api/resource", exchange -> {
            byte[] body = "hello".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("X-Upstream", "1");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        stubServiceAndRouteConfig();
        when(proxyRouteMatcherService.findMatchingRoute(any(), eq("/resource"), eq(HttpMethod.GET)))
                .thenReturn(Optional.of(route("/resource/**", HttpMethod.GET, AuthStrategy.PASSTHROUGH)));
        HttpServletRequest req = minimalRequest("GET", "/api/proxy/mic/resource", null);

        ResponseEntity<?> response = proxyService.forward("mic", "/resource", HttpMethod.GET, req, null);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getFirst("X-Upstream")).isEqualTo("1");
        assertThat(response.getBody()).isInstanceOf(InputStreamResource.class);
        try (var in = ((InputStreamResource) response.getBody()).getInputStream()) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("hello");
        }
    }

    @Test
    @DisplayName("GET without leading slash on remaining path still reaches upstream")
    void forward_getNormalizesPath() throws Exception {
        httpServer.createContext("/api/noslash", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });

        stubServiceAndRouteConfig();
        when(proxyRouteMatcherService.findMatchingRoute(any(), eq("noslash"), eq(HttpMethod.GET)))
                .thenReturn(Optional.of(route("/noslash", HttpMethod.GET, AuthStrategy.PASSTHROUGH)));
        HttpServletRequest req = minimalRequest("GET", "/api/proxy/mic/noslash", null);

        ResponseEntity<?> response = proxyService.forward("mic", "noslash", HttpMethod.GET, req, null);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("POST forwards request body")
    void forward_postWithBody() throws Exception {
        httpServer.createContext("/api/upload", exchange -> {
            byte[] in = exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, in.length);
            exchange.getResponseBody().write(in);
            exchange.close();
        });

        stubServiceAndRouteConfig();
        when(proxyRouteMatcherService.findMatchingRoute(any(), eq("/upload"), eq(HttpMethod.POST)))
                .thenReturn(Optional.of(route("/upload", HttpMethod.POST, AuthStrategy.PASSTHROUGH)));
        HttpServletRequest req = minimalRequest("POST", "/api/proxy/mic/upload", null);

        ResponseEntity<?> response = proxyService.forward("mic", "/upload", HttpMethod.POST, req, "payload".getBytes(StandardCharsets.UTF_8));

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isInstanceOf(InputStreamResource.class);
        try (var in = ((InputStreamResource) response.getBody()).getInputStream()) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("payload");
        }
    }

    @Test
    @DisplayName("upstream 4xx returns error bytes (not streaming body)")
    void forward_upstreamError() throws Exception {
        httpServer.createContext("/api/bad", exchange -> {
            byte[] err = "denied".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(403, err.length);
            exchange.getResponseBody().write(err);
            exchange.close();
        });

        stubServiceAndRouteConfig();
        when(proxyRouteMatcherService.findMatchingRoute(any(), eq("/bad"), eq(HttpMethod.GET)))
                .thenReturn(Optional.of(route("/bad", HttpMethod.GET, AuthStrategy.PASSTHROUGH)));
        HttpServletRequest req = minimalRequest("GET", "/api/proxy/mic/bad", null);

        ResponseEntity<?> response = proxyService.forward("mic", "/bad", HttpMethod.GET, req, null);

        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getBody()).isInstanceOf(byte[].class);
        assertThat(new String((byte[]) response.getBody(), StandardCharsets.UTF_8)).isEqualTo("denied");
    }

    @Test
    @DisplayName("unsupported HTTP method -> METHOD_NOT_ALLOWED")
    void forward_unsupportedHttpMethod() {
        stubServiceAndRouteConfig();
        when(proxyRouteMatcherService.findMatchingRoute(any(), eq("/x"), eq(HttpMethod.PATCH)))
                .thenReturn(Optional.of(route("/x/**", HttpMethod.PATCH, AuthStrategy.PASSTHROUGH)));
        HttpServletRequest req = minimalRequest("PATCH", "/api/proxy/mic/x", null);

        assertThatThrownBy(() -> proxyService.forward("mic", "/x", HttpMethod.PATCH, req, null))
                .isInstanceOf(ProxyHttpMethodNotAllowedException.class)
                .satisfies(ex -> {
                    ProxyHttpMethodNotAllowedException e = (ProxyHttpMethodNotAllowedException) ex;
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
                    assertThat(e.getErrorCode()).isEqualTo("PROXY_HTTP_METHOD_NOT_ALLOWED");
                    assertThat(e.getMessage()).contains("PATCH");
                });
    }

    @Test
    @DisplayName("BAD_GATEWAY when upstream connection fails")
    void forward_upstreamUnreachable() {
        ProxyPropertiesConfig.ProxyServiceConfig cfg = new ProxyPropertiesConfig.ProxyServiceConfig();
        cfg.setBaseUrl("http://127.0.0.1:1");
        cfg.setTimeoutSeconds(1);
        when(proxyServiceResolver.resolveService("mic")).thenReturn(Optional.of(cfg));
        when(proxyRouteMatcherService.findMatchingRoute(any(), eq("/x"), eq(HttpMethod.GET)))
                .thenReturn(Optional.of(route("/x/**", HttpMethod.GET, AuthStrategy.PASSTHROUGH)));
        HttpServletRequest req = minimalRequest("GET", "/api/proxy/mic/x", null);

        assertThatThrownBy(() -> proxyService.forward("mic", "/x", HttpMethod.GET, req, null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode().value())
                .isEqualTo(HttpStatus.BAD_GATEWAY.value());
    }

    private void stubServiceAndRouteConfig() {
        ProxyPropertiesConfig.ProxyServiceConfig cfg = new ProxyPropertiesConfig.ProxyServiceConfig();
        cfg.setBaseUrl(baseUrl);
        cfg.setTimeoutSeconds(5);
        when(proxyServiceResolver.resolveService("mic")).thenReturn(Optional.of(cfg));
        lenient().doNothing().when(proxyAuthHeaderProcessor).apply(any(), any());
    }

    private static ProxyPropertiesConfig.ProxyRouteConfig route(String path, HttpMethod method, AuthStrategy auth) {
        ProxyPropertiesConfig.ProxyRouteConfig r = new ProxyPropertiesConfig.ProxyRouteConfig();
        r.setPath(path);
        r.setMethods(List.of(method));
        r.setAuthStrategy(auth);
        return r;
    }

    private static HttpServletRequest minimalRequest(String method, String requestUri, String queryString) {
        HttpServletRequest req = mock(HttpServletRequest.class);
        lenient().when(req.getMethod()).thenReturn(method);
        lenient().when(req.getRequestURI()).thenReturn(requestUri);
        lenient().when(req.getContextPath()).thenReturn("");
        lenient().when(req.getQueryString()).thenReturn(queryString);
        lenient().when(req.getHeaderNames()).thenReturn(Collections.emptyEnumeration());
        return req;
    }
}
