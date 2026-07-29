package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.constants.HealthConstants;
import com.snnsportmed.edgeapp.dto.response.HealthResponse;
import com.snnsportmed.edgeapp.dto.response.HealthResponse.DatabaseHealth;
import com.snnsportmed.edgeapp.service.DatabaseHealthService;
import com.snnsportmed.edgeapp.service.HealthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class HealthServiceImpl implements HealthService {

    private final DatabaseHealthService databaseHealthService;

    @Value("${spring.application.name}")
    private String applicationName;

    @Value("${spring.application.version}")
    private String applicationVersion;

    @Override
    public HealthResponse getHealthStatus() {
        log.trace(HealthConstants.Log.BUILDING_HEALTH_STATUS, applicationName);

        DatabaseHealth databaseHealth = databaseHealthService.checkDatabaseHealth();

        String overallStatus = HealthConstants.STATUS_UP.equals(databaseHealth.getStatus())
                ? HealthConstants.STATUS_UP
                : HealthConstants.STATUS_DOWN;

        HealthResponse response = HealthResponse.builder()
                .status(overallStatus)
                .serviceName(applicationName)
                .version(applicationVersion)
                .timestamp(Instant.now())
                .database(databaseHealth)
                .build();

        log.trace(HealthConstants.Log.HEALTH_STATUS_BUILT,
                overallStatus, databaseHealth.getStatus());

        return response;
    }
}
