package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.constants.HealthConstants;
import com.snnsportmed.edgeapp.dto.response.HealthResponse;
import com.snnsportmed.edgeapp.dto.response.HealthResponse.DatabaseHealth;
import com.snnsportmed.edgeapp.service.DatabaseHealthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Health Service Tests")
class HealthServiceImplTest {

    @Mock
    private DatabaseHealthService databaseHealthService;

    @InjectMocks
    private HealthServiceImpl healthService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(healthService, "applicationName", "edge-app");
        ReflectionTestUtils.setField(healthService, "applicationVersion", "0.0.1-SNAPSHOT");
    }

    @Test
    @DisplayName("Should return UP status when database is healthy")
    void getHealthStatus_ShouldReturnUpStatus_WhenDatabaseIsUp() {
        // Given
        DatabaseHealth dbHealth = DatabaseHealth.builder()
                .status(HealthConstants.STATUS_UP)
                .type("MySQL")
                .build();
        when(databaseHealthService.checkDatabaseHealth()).thenReturn(dbHealth);

        // When
        HealthResponse response = healthService.getHealthStatus();

        // Then
        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(HealthConstants.STATUS_UP);
        assertThat(response.getServiceName()).isEqualTo("edge-app");
        assertThat(response.getVersion()).isEqualTo("0.0.1-SNAPSHOT");
        assertThat(response.getTimestamp()).isNotNull();
        assertThat(response.getDatabase().getStatus()).isEqualTo(HealthConstants.STATUS_UP);
        assertThat(response.getDatabase().getType()).isEqualTo("MySQL");
    }

    @Test
    @DisplayName("Should return DOWN status when database is unhealthy")
    void getHealthStatus_ShouldReturnDownStatus_WhenDatabaseIsDown() {
        // Given
        DatabaseHealth dbHealth = DatabaseHealth.builder()
                .status(HealthConstants.STATUS_DOWN)
                .type(HealthConstants.DATABASE_TYPE_UNKNOWN)
                .build();
        when(databaseHealthService.checkDatabaseHealth()).thenReturn(dbHealth);

        // When
        HealthResponse response = healthService.getHealthStatus();

        // Then
        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(HealthConstants.STATUS_DOWN);
        assertThat(response.getDatabase().getStatus()).isEqualTo(HealthConstants.STATUS_DOWN);
    }
}
