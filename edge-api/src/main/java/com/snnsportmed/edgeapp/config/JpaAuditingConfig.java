package com.snnsportmed.edgeapp.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Enables JPA entity auditing for fields such as {@code @CreatedDate} and {@code @LastModifiedDate} on
 * {@link com.snnsportmed.edgeapp.entity.BaseEntity}. Add {@code AuditorAware} or {@code DateTimeProvider} beans here
 * if you enable {@code @CreatedBy} / {@code @LastModifiedBy} or need a test clock.
 */
@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {
}
