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

    /**
     * 分页事件列表。排序必须稳定：同一时刻可能有多条事件，
     * 只按 occurredAt 排序时跨页会重复或漏行，追加主键升序作平局判定。
     */
    @Query("""
            select e from UsageEventEntity e
            where e.meterId = :meterId
              and e.customerId = :customerId
              and e.occurredAt >= :from
              and e.occurredAt < :to
            order by e.occurredAt desc, e.id asc
            """)
    Page<UsageEventEntity> findEventsInWindow(@Param("meterId") UUID meterId,
                                              @Param("customerId") UUID customerId,
                                              @Param("from") Instant from,
                                              @Param("to") Instant to,
                                              Pageable pageable);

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