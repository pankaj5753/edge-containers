package com.snnsportmed.edgeapp.repository;

import com.snnsportmed.edgeapp.entity.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
}
