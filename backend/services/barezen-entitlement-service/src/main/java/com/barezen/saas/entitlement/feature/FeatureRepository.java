package com.barezen.saas.entitlement.feature;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 功能项仓储。
 */
public interface FeatureRepository extends JpaRepository<FeatureEntity, UUID> {

    boolean existsByTenantIdAndCode(UUID tenantId, String code);

    Optional<FeatureEntity> findByTenantIdAndCode(UUID tenantId, String code);

    List<FeatureEntity> findByTenantIdOrderByCodeAsc(UUID tenantId);
}