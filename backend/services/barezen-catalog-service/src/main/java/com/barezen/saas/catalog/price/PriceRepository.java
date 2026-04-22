package com.barezen.saas.catalog.price;

import java.util.Collection;
import java.util.List;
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

    boolean existsByPlanIdAndCurrencyAndType(UUID planId, String currency, PriceType type);
}
