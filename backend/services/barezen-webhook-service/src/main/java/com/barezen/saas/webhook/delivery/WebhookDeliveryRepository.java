package com.barezen.saas.webhook.delivery;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 * Webhook 投递仓储。
 */
public interface WebhookDeliveryRepository extends JpaRepository<WebhookDeliveryEntity, UUID> {

    Optional<WebhookDeliveryEntity> findByEndpointIdAndEventId(UUID endpointId, String eventId);

    Page<WebhookDeliveryEntity> findByEndpointIdOrderByCreatedAtDesc(
            UUID endpointId, Pageable pageable);

    List<WebhookDeliveryEntity>
            findTop20ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(
                    String status, Instant now);

    /**
     * 原子抢占一次投递，只有待投递或待重试的记录能进入发送中。
     */
    @Modifying
    @Transactional
    @Query("""
            update WebhookDeliveryEntity d
            set d.status = 'SENDING',
                d.updatedAt = :now
            where d.id = :id
              and d.status in ('PENDING', 'RETRYING')
              and d.attempts < :maxAttempts
            """)
    int claimForAttempt(@Param("id") UUID id, @Param("now") Instant now,
                        @Param("maxAttempts") int maxAttempts);

    /**
     * 原子重置已耗尽的投递，只有 EXHAUSTED 能回到待投递，避免并发覆盖结果。
     */
    @Modifying
    @Transactional
    @Query("""
            update WebhookDeliveryEntity d
            set d.status = 'PENDING',
                d.attempts = 0,
                d.lastError = null,
                d.nextAttemptAt = null,
                d.updatedAt = :now
            where d.id = :id
              and d.status = 'EXHAUSTED'
            """)
    int resetExhausted(@Param("id") UUID id, @Param("now") Instant now);

    /**
     * 回收超时的 SENDING 记录，避免进程崩溃后投递永久卡住。
     */
    @Modifying
    @Transactional
    @Query("""
            update WebhookDeliveryEntity d
            set d.status = 'RETRYING',
                d.nextAttemptAt = :now,
                d.updatedAt = :now
            where d.status = 'SENDING'
              and d.updatedAt < :threshold
            """)
    int recoverStaleSending(@Param("now") Instant now,
                            @Param("threshold") Instant threshold);

    /**
     * 将长时间未投递的 PENDING 记录提升为待重试，避免创建后崩溃造成孤儿记录。
     */
    @Modifying
    @Transactional
    @Query("""
            update WebhookDeliveryEntity d
            set d.status = 'RETRYING',
                d.nextAttemptAt = :now,
                d.updatedAt = :now
            where d.status = 'PENDING'
              and d.createdAt < :threshold
            """)
    int recoverStalePending(@Param("now") Instant now,
                            @Param("threshold") Instant threshold);

    /**
     * 端点停用后投递无法完成：直接置为 EXHAUSTED，避免它占据每轮重试扫描。
     */
    @Modifying
    @Transactional
    @Query("""
            update WebhookDeliveryEntity d
            set d.status = 'EXHAUSTED',
                d.nextAttemptAt = null,
                d.lastError = :error,
                d.updatedAt = :now
            where d.id = :id
              and d.status = 'RETRYING'
            """)
    int markExhausted(@Param("id") UUID id, @Param("now") Instant now,
                      @Param("error") String error);
}