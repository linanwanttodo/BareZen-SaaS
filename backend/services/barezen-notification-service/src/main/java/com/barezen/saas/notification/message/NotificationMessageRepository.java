package com.barezen.saas.notification.message;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * 通知消息仓储。
 */
public interface NotificationMessageRepository
        extends JpaRepository<NotificationMessageEntity, UUID> {

    Page<NotificationMessageEntity> findByTenantIdOrderByCreatedAtDesc(
            UUID tenantId, Pageable pageable);

    /**
     * 按租户与事件 ID 查询消息，用于事件消费幂等。
     */
    Optional<NotificationMessageEntity> findByTenantIdAndEventId(
            UUID tenantId, String eventId);

    /**
     * 回收长时间停留在 SENDING 的消息，避免进程崩溃后永久卡住。
     */
    @Modifying
    @Transactional
    @Query("""
            update NotificationMessageEntity m
            set m.status = 'FAILED',
                m.lastError = '发送超时'
            where m.status = 'SENDING'
              and coalesce(m.sendingStartedAt, m.createdAt) < :threshold
            """)
    int recoverStaleSending(@Param("threshold") Instant threshold);

    /**
     * 原子抢占发送权：只有 PENDING 或 FAILED 的消息能改为 SENDING。
     */
    @Modifying
    @Transactional
    @Query("""
            update NotificationMessageEntity m
            set m.status = 'SENDING',
                m.sendingStartedAt = :now
            where m.id = :id
              and m.status in ('PENDING', 'FAILED')
            """)
    int claimForSending(@Param("id") UUID id, @Param("now") Instant now);

    /**
     * 保存发送结果后更新状态与时间。
     */
    @Modifying
    @Transactional
    @Query("""
            update NotificationMessageEntity m
            set m.status = :status,
                m.sentAt = :sentAt,
                m.lastError = :lastError
            where m.id = :id
              and m.status = 'SENDING'
            """)
    int finishSending(@Param("id") UUID id, @Param("status") String status,
                      @Param("sentAt") Instant sentAt, @Param("lastError") String lastError);

    /**
     * 发送失败后安排重试：尝试次数加一，写入下次重试时间。
     */
    @Modifying
    @Transactional
    @Query("update NotificationMessageEntity m "
            + "set m.attempts = m.attempts + 1, m.nextRetryAt = :nextRetryAt "
            + "where m.id = :id and m.status = :status")
    int scheduleRetry(@Param("id") UUID id, @Param("status") String status,
                      @Param("nextRetryAt") Instant nextRetryAt);

    /**
     * 到期且未超过重试上限的失败消息。
     */
    List<NotificationMessageEntity> findTop20ByStatusAndAttemptsLessThanAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
            String status, int maxAttempts, Instant now);
}