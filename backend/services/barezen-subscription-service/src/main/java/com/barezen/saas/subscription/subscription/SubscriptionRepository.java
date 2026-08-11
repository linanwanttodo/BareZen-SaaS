package com.barezen.saas.subscription.subscription;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 订阅仓储。
 */
public interface SubscriptionRepository extends JpaRepository<SubscriptionEntity, UUID> {

    List<SubscriptionEntity> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    Page<SubscriptionEntity> findByCustomerIdOrderByCreatedAtDesc(
            UUID customerId, Pageable pageable);

    List<SubscriptionEntity>
            findTop50ByStatusAndCurrentPeriodEndLessThanEqualOrderByCurrentPeriodEndAsc(
                    SubscriptionStatus status, Instant now);

    List<SubscriptionEntity> findTop50ByStatusAndUpdatedAtLessThanEqualOrderByUpdatedAtAsc(
            SubscriptionStatus status, Instant cutoff);

    long countByTenantId(UUID tenantId);

    long countByTenantIdAndStatus(UUID tenantId, SubscriptionStatus status);

    /**
     * 悲观写锁读取订阅，周期到期处理时串行化同一订阅。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SubscriptionEntity s where s.id = :id")
    Optional<SubscriptionEntity> findByIdForUpdate(@Param("id") UUID id);
}
