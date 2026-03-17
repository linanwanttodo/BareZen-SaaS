package com.barezen.saas.webhook.endpoint;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Webhook 端点仓储。
 */
public interface WebhookEndpointRepository extends JpaRepository<WebhookEndpointEntity, UUID> {

    List<WebhookEndpointEntity> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}