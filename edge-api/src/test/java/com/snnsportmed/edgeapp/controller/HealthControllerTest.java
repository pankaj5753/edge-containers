package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.constants.HealthConstants;
import com.snnsportmed.edgeapp.dto.response.HealthResponse;
import com.snnsportmed.edgeapp.dto.response.HealthResponse.DatabaseHealth;
import com.snnsportmed.edgeapp.service.HealthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(HealthController.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@ImportAutoConfiguration(exclude = {
        OAuth2ResourceServerAutoConfiguration.class,
        SecurityAutoConfiguration.class
})
@DisplayName("Health Controller Tests")
class HealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private HealthService healthService;

    @MockBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("GET /api/health - Should return health status with database info")
    void checkHealth_ShouldReturnHealthStatus() throws Exception {

        // Given
        DatabaseHealth dbHealth = DatabaseHealth.builder()
                .status(HealthConstants.STATUS_UP)
                .type("MySQL")
                .build();

        HealthResponse mockResponse = HealthResponse.builder()
                .status(HealthConstants.STATUS_UP)
                .serviceName("edge-app")
                .version("0.0.1-SNAPSHOT")
                .timestamp(Instant.now())
                .database(dbHealth)
                .build();

        when(healthService.getHealthStatus()).thenReturn(mockResponse);

        // When & Then
        mockMvc.perform(get("/api/health")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(HealthConstants.STATUS_UP))
                .andExpect(jsonPath("$.serviceName").value("edge-app"))
                .andExpect(jsonPath("$.version").value("0.0.1-SNAPSHOT"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.database.status").value(HealthConstants.STATUS_UP))
                .andExpect(jsonPath("$.database.type").value("MySQL"));
    }

    @Test
    @DisplayName("GET /api/health - Should return 503 when health status is DOWN")
    void checkHealth_ShouldReturnServiceUnavailable_WhenStatusIsDown() throws Exception {
        DatabaseHealth dbHealth = DatabaseHealth.builder()
                .status(HealthConstants.STATUS_DOWN)
                .type(HealthConstants.DATABASE_TYPE_UNKNOWN)
                .build();

        HealthResponse mockResponse = HealthResponse.builder()
                .status(HealthConstants.STATUS_DOWN)
                .serviceName("edge-app")
                .version("0.0.1-SNAPSHOT")
                .timestamp(Instant.now())
                .database(dbHealth)
                .build();

        when(healthService.getHealthStatus()).thenReturn(mockResponse);

        mockMvc.perform(get("/api/health")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(HealthConstants.STATUS_DOWN))
                .andExpect(jsonPath("$.database.status").value(HealthConstants.STATUS_DOWN));
    }
}
