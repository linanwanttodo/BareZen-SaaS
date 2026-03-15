package com.barezen.saas.usage.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 对外的计量项视图。
 */
public record MeterView(
        UUID id,
        UUID tenantId,
        String code,
        String name,
        String unit,
        String status,
        Instant createdAt) {
}