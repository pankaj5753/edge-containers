package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.constants.HealthConstants;
import com.snnsportmed.edgeapp.dto.response.HealthResponse.DatabaseHealth;
import com.snnsportmed.edgeapp.service.DatabaseHealthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

@Slf4j
@Service
@RequiredArgsConstructor
public class DatabaseHealthServiceImpl implements DatabaseHealthService {

    private final DataSource dataSource;
    private final EdgeProperties edgeProperties;

    @Override
    public DatabaseHealth checkDatabaseHealth() {
        log.trace(HealthConstants.Log.CHECKING_DATABASE_HEALTH);

        int connectionValidationTimeoutSeconds =
                edgeProperties.getHealth().getConnectionValidationTimeoutSeconds();

        try (Connection connection = dataSource.getConnection()) {
            if (!connection.isValid(connectionValidationTimeoutSeconds)) {
                log.warn(HealthConstants.Log.DATABASE_CONNECTION_VALIDATION_FAILED);
                return databaseDown(HealthConstants.DATABASE_TYPE_UNKNOWN);
            }

            String databaseType = connection.getMetaData().getDatabaseProductName();
            log.trace(HealthConstants.Log.DATABASE_HEALTH_CHECK_PASSED, databaseType);
            return DatabaseHealth.builder()
                    .status(HealthConstants.STATUS_UP)
                    .type(databaseType)
                    .build();
        } catch (SQLException e) {
            log.warn(HealthConstants.Log.DATABASE_HEALTH_CHECK_FAILED, e);
            return databaseDown(HealthConstants.DATABASE_TYPE_UNKNOWN);
        }
    }

    private static DatabaseHealth databaseDown(String type) {
        return DatabaseHealth.builder()
                .status(HealthConstants.STATUS_DOWN)
                .type(type)
                .build();
    }
}
