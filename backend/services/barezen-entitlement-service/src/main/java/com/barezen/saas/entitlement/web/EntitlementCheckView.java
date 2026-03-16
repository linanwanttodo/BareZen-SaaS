package com.barezen.saas.entitlement.web;

import java.time.Instant;

/**
 * 权益检查结果。
 *
 * <p>没有可用权益时 allowed 为 false，limit 与 remaining 为 null。</p>
 */
public record EntitlementCheckView(
        boolean allowed,
        Long limit,
        Long used,
        Long remaining,
        Instant periodEnd) {
}