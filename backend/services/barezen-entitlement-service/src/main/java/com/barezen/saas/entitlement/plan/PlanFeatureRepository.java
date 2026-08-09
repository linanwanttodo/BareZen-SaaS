package com.barezen.saas.entitlement.plan;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 套餐功能绑定仓储。
 */
public interface PlanFeatureRepository extends JpaRepository<PlanFeatureEntity, UUID> {

    boolean existsByPlanIdAndFeatureCode(UUID planId, String featureCode);

    List<PlanFeatureEntity> findByPlanIdOrderByFeatureCodeAsc(UUID planId);

    List<PlanFeatureEntity> findByTenantIdAndPlanIdOrderByFeatureCodeAsc(
            UUID tenantId, UUID planId);
}