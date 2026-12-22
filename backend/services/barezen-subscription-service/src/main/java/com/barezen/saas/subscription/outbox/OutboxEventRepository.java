package com.barezen.saas.subscription.outbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * 订阅 Outbox 仓储。
 */
public interface OutboxEventRepository extends JpaRepository<OutboxEventEntity, UUID> {

    /**
     * 扫描到期未发布事件。被其他实例认领且未超时的记录跳过，
     * 认领超时的记录重新进入扫描，避免实例崩溃后事件永久卡住。
     */
    @Query("""
            select e from OutboxEventEntity e
            where e.publishedAt is null
              and e.nextAttemptAt <= :now
              and (e.claimedAt is null or e.claimedAt < :staleBefore)
            order by e.createdAt asc
            """)
    List<OutboxEventEntity> findDue(@Param("now") Instant now,
                                    @Param("staleBefore") Instant staleBefore,
                                    Pageable pageable);

    /**
     * 未发布事件总数，用于积压指标。
     */
    long countByPublishedAtIsNull();

    /**
     * 最老未发布事件的创建时间，无积压时返回 null。
     */
    @Query("select min(e.createdAt) from OutboxEventEntity e where e.publishedAt is null")
    Instant findOldestPendingCreatedAt();

    /**
     * 原子认领：只有未发布、已到期且未被认领（或认领已超时）的记录能更新。
     * 多实例并发时只有一个返回 1，其余实例跳过本轮。
     */
    @Modifying
    @Transactional
    @Query("""
            update OutboxEventEntity e
            set e.claimedAt = :now
            where e.id = :id
              and e.publishedAt is null
              and e.nextAttemptAt <= :now
              and (e.claimedAt is null or e.claimedAt < :staleBefore)
            """)
    int claim(@Param("id") UUID id, @Param("now") Instant now,
              @Param("staleBefore") Instant staleBefore);

    /**
     * 标记发布成功并释放认领。
     */
    @Modifying
    @Transactional
    @Query("""
            update OutboxEventEntity e
            set e.publishedAt = :publishedAt,
                e.claimedAt = null
            where e.id = :id
              and e.publishedAt is null
            """)
    int markPublished(@Param("id") UUID id, @Param("publishedAt") Instant publishedAt);

    /**
     * 投递失败后记录退避并释放认领，下一轮重新扫描。
     */
    @Modifying
    @Transactional
    @Query("""
            update OutboxEventEntity e
            set e.attempts = :attempts,
                e.nextAttemptAt = :nextAttemptAt,
                e.claimedAt = null
            where e.id = :id
              and e.publishedAt is null
            """)
    int reschedule(@Param("id") UUID id, @Param("attempts") int attempts,
                   @Param("nextAttemptAt") Instant nextAttemptAt);
}
