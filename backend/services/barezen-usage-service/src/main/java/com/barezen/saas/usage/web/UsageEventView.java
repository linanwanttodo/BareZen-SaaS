package com.barezen.saas.usage.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的用量事件视图。
 */
public record UsageEventView(
        UUID id,
        UUID meterId,
        UUID customerId,
        long quantity,
        Instant occurredAt,
        String idempotencyKey,
        String properties,
        Instant createdAt,
        Instant voidedAt,
        String voidReason) {
}