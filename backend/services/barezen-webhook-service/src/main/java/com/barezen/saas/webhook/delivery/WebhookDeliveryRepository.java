package com.barezen.saas.webhook.delivery;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Webhook 投递仓储。
 */
public interface WebhookDeliveryRepository extends JpaRepository<WebhookDeliveryEntity, UUID> {

    Optional<WebhookDeliveryEntity> findByEndpointIdAndEventId(UUID endpointId, String eventId);

    List<WebhookDeliveryEntity> findByEndpointIdOrderByCreatedAtDesc(UUID endpointId);
}