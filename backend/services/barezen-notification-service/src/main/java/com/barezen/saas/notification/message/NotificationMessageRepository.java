package com.barezen.saas.notification.message;

import java.time.Instant;
import java.util.List;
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

    List<NotificationMessageEntity> findTop200ByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    /**
     * 原子抢占发送权：只有 PENDING 或 FAILED 的消息能改为 SENDING。
     */
    @Modifying
    @Transactional
    @Query("""
            update NotificationMessageEntity m
            set m.status = 'SENDING'
            where m.id = :id
              and m.status in ('PENDING', 'FAILED')
            """)
    int claimForSending(@Param("id") UUID id);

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
}