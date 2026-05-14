package com.barezen.saas.usage.event;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 用量事件仓储。
 */
public interface UsageEventRepository extends JpaRepository<UsageEventEntity, UUID> {

    Optional<UsageEventEntity> findByMeterIdAndIdempotencyKey(
            UUID meterId, String idempotencyKey);

    Page<UsageEventEntity>
            findByMeterIdAndCustomerIdAndOccurredAtGreaterThanEqualAndOccurredAtLessThanOrderByOccurredAtDesc(
                    UUID meterId, UUID customerId, Instant from, Instant to, Pageable pageable);

    @Query("""
            select coalesce(sum(e.quantity), 0) as total,
                   count(e) as eventCount
            from UsageEventEntity e
            where e.meterId = :meterId
              and e.customerId = :customerId
              and e.occurredAt >= :from
              and e.occurredAt < :to
              and e.voidedAt is null
            """)
    UsageAggregate aggregate(@Param("meterId") UUID meterId,
                             @Param("customerId") UUID customerId,
                             @Param("from") Instant from,
                             @Param("to") Instant to);
}