package com.barezen.saas.catalog.plan;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 套餐仓储。
 */
public interface PlanRepository extends JpaRepository<PlanEntity, UUID> {

    List<PlanEntity> findByProductIdOrderByCreatedAtAsc(UUID productId);

    boolean existsByProductIdAndCode(UUID productId, String code);
}
