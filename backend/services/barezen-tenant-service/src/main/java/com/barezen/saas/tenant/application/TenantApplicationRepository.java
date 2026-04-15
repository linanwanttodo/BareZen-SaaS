package com.barezen.saas.tenant.application;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 开发者应用仓储。
 */
public interface TenantApplicationRepository extends JpaRepository<TenantApplicationEntity, UUID> {

    List<TenantApplicationEntity> findByTenantIdOrderByCreatedAtAsc(UUID tenantId);

    java.util.Optional<TenantApplicationEntity> findByApiKeyHash(String apiKeyHash);

    boolean existsByTenantIdAndName(UUID tenantId, String name);
}