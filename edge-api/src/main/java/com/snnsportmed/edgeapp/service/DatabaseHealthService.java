package com.snnsportmed.edgeapp.service;

import com.snnsportmed.edgeapp.dto.response.HealthResponse.DatabaseHealth;

public interface DatabaseHealthService {

    DatabaseHealth checkDatabaseHealth();
}
