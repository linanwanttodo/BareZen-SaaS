package com.barezen.saas.catalog.plan;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 套餐仓储。
 */
public interface PlanRepository extends JpaRepository<PlanEntity, UUID> {

    List<PlanEntity> findByProductIdOrderByCreatedAtAsc(UUID productId);

    Page<PlanEntity> findByProductIdOrderByCreatedAtAsc(UUID productId, Pageable pageable);

    boolean existsByProductIdAndCode(UUID productId, String code);
}
