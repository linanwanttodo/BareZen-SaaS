package com.barezen.saas.webhook.delivery;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 投递尝试记录仓储。
 */
public interface WebhookDeliveryAttemptRepository
        extends JpaRepository<WebhookDeliveryAttemptEntity, UUID> {

    List<WebhookDeliveryAttemptEntity> findByDeliveryIdOrderByAttemptAsc(UUID deliveryId);
}
