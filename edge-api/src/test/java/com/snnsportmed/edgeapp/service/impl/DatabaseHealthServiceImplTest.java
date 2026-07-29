package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.HealthConstants;
import com.snnsportmed.edgeapp.dto.response.HealthResponse.DatabaseHealth;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Database Health Service Tests")
class DatabaseHealthServiceImplTest {

    private static final int CONNECTION_VALIDATION_TIMEOUT_SECONDS = 5;

    @Mock
    private DataSource dataSource;

    @Mock
    private EdgeProperties edgeProperties;

    @InjectMocks
    private DatabaseHealthServiceImpl databaseHealthService;

    @BeforeEach
    void setUp() {
        EdgeProperties.Health health = new EdgeProperties.Health();
        health.setConnectionValidationTimeoutSeconds(CONNECTION_VALIDATION_TIMEOUT_SECONDS);
        when(edgeProperties.getHealth()).thenReturn(health);
    }

    @Test
    @DisplayName("Should return UP when database connection is valid")
    void checkDatabaseHealth_ShouldReturnUp_WhenConnectionIsValid() throws SQLException {
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(CONNECTION_VALIDATION_TIMEOUT_SECONDS)).thenReturn(true);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("MySQL");

        DatabaseHealth result = databaseHealthService.checkDatabaseHealth();

        assertThat(result.getStatus()).isEqualTo(HealthConstants.STATUS_UP);
        assertThat(result.getType()).isEqualTo("MySQL");
    }

    @Test
    @DisplayName("Should return DOWN when database connection is invalid")
    void checkDatabaseHealth_ShouldReturnDown_WhenConnectionIsInvalid() throws SQLException {
        Connection connection = mock(Connection.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(CONNECTION_VALIDATION_TIMEOUT_SECONDS)).thenReturn(false);

        DatabaseHealth result = databaseHealthService.checkDatabaseHealth();

        assertThat(result.getStatus()).isEqualTo(HealthConstants.STATUS_DOWN);
        assertThat(result.getType()).isEqualTo(HealthConstants.DATABASE_TYPE_UNKNOWN);
    }

    @Test
    @DisplayName("Should return DOWN when database connection cannot be obtained")
    void checkDatabaseHealth_ShouldReturnDown_WhenConnectionFails() throws SQLException {
        when(dataSource.getConnection()).thenThrow(new SQLException("Connection refused"));

        DatabaseHealth result = databaseHealthService.checkDatabaseHealth();

        assertThat(result.getStatus()).isEqualTo(HealthConstants.STATUS_DOWN);
        assertThat(result.getType()).isEqualTo(HealthConstants.DATABASE_TYPE_UNKNOWN);
    }
}
