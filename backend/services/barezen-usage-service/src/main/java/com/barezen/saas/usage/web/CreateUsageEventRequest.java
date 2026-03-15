package com.barezen.saas.usage.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 内部上报用量事件请求。
 */
public record CreateUsageEventRequest(
        UUID meterId,
        UUID customerId,
        Long quantity,
        Instant occurredAt,
        String idempotencyKey,
        String properties) {
}