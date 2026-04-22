package com.barezen.saas.tenant.application;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 开发者应用仓储。
 */
public interface TenantApplicationRepository extends JpaRepository<TenantApplicationEntity, UUID> {

    Page<TenantApplicationEntity> findByTenantIdOrderByCreatedAtAsc(
            UUID tenantId, Pageable pageable);

    java.util.Optional<TenantApplicationEntity> findByApiKeyHash(String apiKeyHash);

    boolean existsByTenantIdAndName(UUID tenantId, String name);
}