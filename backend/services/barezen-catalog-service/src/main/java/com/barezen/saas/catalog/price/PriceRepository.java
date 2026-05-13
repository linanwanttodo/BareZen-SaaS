package com.barezen.saas.catalog.price;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 价格仓储。
 */
public interface PriceRepository extends JpaRepository<PriceEntity, UUID> {

    List<PriceEntity> findByPlanIdOrderByCreatedAtAsc(UUID planId);

    Page<PriceEntity> findByPlanIdOrderByCreatedAtAsc(UUID planId, Pageable pageable);

    List<PriceEntity> findByPlanIdInOrderByCreatedAtAsc(Collection<UUID> planIds);

    /**
     * 同套餐、同币种、同类型是否已有生效价格。每种组合只允许一个 ACTIVE 价格。
     */
    boolean existsByPlanIdAndCurrencyAndTypeAndStatus(
            UUID planId, String currency, PriceType type, PriceStatus status);

    /**
     * 按计划、币种与类型读取生效价格，结账详情使用。
     */
    Optional<PriceEntity> findFirstByPlanIdAndCurrencyAndTypeAndStatusOrderByCreatedAtDesc(
            UUID planId, String currency, PriceType type, PriceStatus status);
}
