package com.barezen.saas.tenant.tenant;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 租户仓储。
 */
public interface TenantRepository extends JpaRepository<TenantEntity, UUID> {

    Optional<TenantEntity> findBySlug(String slug);

    boolean existsBySlug(String slug);

    Page<TenantEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByStatus(TenantStatus status);
}