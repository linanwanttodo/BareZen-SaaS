package com.barezen.saas.payment.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的退款视图。
 *
 * <p>不包含幂等键与渠道内部数据。</p>
 */
public record RefundView(
        UUID id,
        UUID tenantId,
        UUID paymentIntentId,
        long amount,
        String status,
        String reason,
        String lastError,
        Instant createdAt) {
}