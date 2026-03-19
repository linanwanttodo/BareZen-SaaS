package com.barezen.saas.notification.message;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 通知消息仓储。
 */
public interface NotificationMessageRepository
        extends JpaRepository<NotificationMessageEntity, UUID> {

    List<NotificationMessageEntity> findTop200ByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}