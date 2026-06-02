package com.barezen.saas.webhook.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 单次投递尝试视图。
 */
public record DeliveryAttemptView(
        UUID id,
        UUID deliveryId,
        int attempt,
        boolean success,
        Integer responseStatus,
        String error,
        Instant createdAt) {
}
