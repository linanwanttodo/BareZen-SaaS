package com.barezen.saas.tenant.application;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 应用审计仓储。
 */
public interface ApplicationAuditRepository
        extends JpaRepository<ApplicationAuditEntity, UUID> {

    List<ApplicationAuditEntity> findByApplicationIdOrderByCreatedAtDesc(UUID applicationId);
}
