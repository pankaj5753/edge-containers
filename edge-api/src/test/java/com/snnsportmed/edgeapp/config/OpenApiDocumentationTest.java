package com.snnsportmed.edgeapp.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.autoconfigure.security.servlet.ManagementWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "springdoc.api-docs.enabled=true",
        "springdoc.swagger-ui.enabled=true",
        "spring.sql.init.mode=never"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ImportAutoConfiguration(exclude = {
        SecurityAutoConfiguration.class,
        OAuth2ResourceServerAutoConfiguration.class,
        ManagementWebSecurityAutoConfiguration.class
})
@ComponentScan(
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = SecurityConfig.class
        )
)
@Import(OpenApiDocumentationTest.PermitAllSecurityTestConfig.class)
class OpenApiDocumentationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void openApiDocument_isAvailableWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("EDGE API")))
                .andExpect(content().string(containsString("bearerAuth")));
    }

    @Test
    void openApiDocument_documentsUserAuthenticationResponses() throws Exception {
        String openApiJson = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode paths = objectMapper.readTree(openApiJson).path("paths");

        assertAuthEndpointResponses(paths, "/api/auth/login", Set.of("200", "400", "401", "503"));
        assertAuthEndpointResponses(
                paths,
                "/api/auth/mfa/challenge",
                Set.of("200", "400", "401", "422", "429", "503"));
        assertAuthEndpointResponses(paths, "/api/auth/mfa/verify", Set.of("200", "400", "401", "423", "503"));
        assertAuthEndpointResponses(paths, "/api/auth/refresh", Set.of("200", "400", "401", "503"));

        JsonNode schemas = objectMapper.readTree(openApiJson).path("components").path("schemas");
        assertThat(schemas.has("AuthErrorResponse")).isTrue();
        assertThat(schemas.has("AuthTokenResponse")).isTrue();
        assertThat(schemas.has("MfaChallengeErrorResponse")).isTrue();
        assertThat(schemas.has("MfaVerifyErrorResponse")).isTrue();

        JsonNode challengePost = paths.path("/api/auth/mfa/challenge").path("post");
        JsonNode rateLimitExamples = challengePost.path("responses").path("429").path("content")
                .path("application/json").path("examples");
        assertThat(rateLimitExamples.has("email_cooldown")).isTrue();
        assertThat(rateLimitExamples.has("sms_cooldown")).isTrue();
    }

    @Test
    void openApiDocument_documentsProxyAndS3DownloadResponses() throws Exception {
        String openApiJson = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode root = objectMapper.readTree(openApiJson);
        JsonNode paths = root.path("paths");

        assertEndpointResponses(
                paths.path("/api/proxy/{service}/**").path("get").path("responses"),
                Set.of("200", "401", "403", "404", "502", "503", "500"));
        assertEndpointResponses(
                paths.path("/api/proxy/{service}/**").path("post").path("responses"),
                Set.of("200", "401", "403", "404", "502", "503", "500"));
        assertEndpointResponses(
                paths.path("/api/proxy/{service}/**").path("put").path("responses"),
                Set.of("200", "401", "403", "404", "502", "503", "500"));
        assertEndpointResponses(
                paths.path("/api/downloads/stream").path("get").path("responses"),
                Set.of("200", "400", "401", "403", "410", "502", "500"));
        assertEndpointResponses(
                paths.path("/api/downloads/presigned-url").path("post").path("responses"),
                Set.of("200", "400", "401", "403", "404", "502"));

        JsonNode schemas = root.path("components").path("schemas");
        assertThat(schemas.has("ApiErrorResponse")).isTrue();
        assertThat(schemas.has("JwtUnauthorizedErrorResponse")).isTrue();
        assertThat(schemas.has("DownloadPresignedUrlResponse")).isTrue();
    }

    @Test
    void openApiDocument_documentsFileUploadResponses() throws Exception {
        String openApiJson = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode root = objectMapper.readTree(openApiJson);
        JsonNode paths = root.path("paths");

        assertEndpointResponses(
                paths.path("/api/uploads/initiate").path("post").path("responses"),
                Set.of("200", "400", "401", "409", "500", "503", "507"));
        assertEndpointResponses(
                paths.path("/api/uploads/{upload_id}").path("put").path("responses"),
                Set.of("200", "400", "401", "404", "409", "415", "500", "503"));
        assertEndpointResponses(
                paths.path("/api/uploads/{upload_id}/chunks/{chunk_number}").path("put").path("responses"),
                Set.of("200", "400", "401", "404", "409", "415", "500", "503"));
        assertEndpointResponses(
                paths.path("/api/uploads/{upload_id}/complete").path("post").path("responses"),
                Set.of("200", "400", "401", "404", "409", "500", "503"));
        assertEndpointResponses(
                paths.path("/api/uploads/{upload_id}/status").path("get").path("responses"),
                Set.of("200", "400", "401", "404", "500", "503"));

        JsonNode schemas = root.path("components").path("schemas");
        assertThat(schemas.has("FileUploadChunksMissingErrorResponse")).isTrue();
        assertThat(schemas.has("FileUploadInitiateResponse")).isTrue();

        JsonNode initiatePost = paths.path("/api/uploads/initiate").path("post");
        JsonNode initiateRequestExamples = initiatePost.path("requestBody").path("content")
                .path("application/json").path("examples");
        assertThat(initiateRequestExamples.has("tablet_video")).isTrue();
        assertThat(initiateRequestExamples.has("ccu_dicom")).isTrue();

        JsonNode statusGet = paths.path("/api/uploads/{upload_id}/status").path("get");
        JsonNode statusExamples = statusGet.path("responses").path("200").path("content")
                .path("application/json").path("examples");
        assertThat(statusExamples.has("failed")).isTrue();
    }

    private static void assertAuthEndpointResponses(JsonNode paths, String path, Set<String> expectedCodes) {
        assertEndpointResponses(paths.path(path).path("post").path("responses"), expectedCodes);
    }

    private static void assertEndpointResponses(JsonNode responses, Set<String> expectedCodes) {
        Set<String> documentedCodes = new HashSet<>();
        responses.fieldNames().forEachRemaining(documentedCodes::add);
        assertThat(documentedCodes).containsExactlyInAnyOrderElementsOf(expectedCodes);
    }

    @TestConfiguration
    @EnableWebSecurity
    static class PermitAllSecurityTestConfig {

        @Bean
        SecurityFilterChain openApiTestSecurityFilterChain(HttpSecurity http) throws Exception {
            http.csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
            return http.build();
        }
    }
}
