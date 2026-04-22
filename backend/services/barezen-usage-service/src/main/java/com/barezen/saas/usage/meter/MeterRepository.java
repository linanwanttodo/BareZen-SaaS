package com.barezen.saas.usage.meter;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 计量项仓储。
 */
public interface MeterRepository extends JpaRepository<MeterEntity, UUID> {

    boolean existsByTenantIdAndCode(UUID tenantId, String code);

    Page<MeterEntity> findByTenantIdOrderByCreatedAtDesc(UUID tenantId, Pageable pageable);
}