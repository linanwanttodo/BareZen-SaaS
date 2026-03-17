package com.barezen.saas.webhook.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 投递记录视图。
 */
public record DeliveryView(
        UUID id,
        UUID endpointId,
        String eventId,
        String eventType,
        String payload,
        String status,
        int attempts,
        Instant nextAttemptAt,
        String lastError,
        Instant createdAt,
        Instant updatedAt) {
}