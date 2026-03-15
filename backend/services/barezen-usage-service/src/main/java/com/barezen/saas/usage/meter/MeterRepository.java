package com.barezen.saas.usage.meter;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 计量项仓储。
 */
public interface MeterRepository extends JpaRepository<MeterEntity, UUID> {

    boolean existsByTenantIdAndCode(UUID tenantId, String code);

    List<MeterEntity> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}