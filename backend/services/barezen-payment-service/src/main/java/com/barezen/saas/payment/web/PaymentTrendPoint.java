package com.barezen.saas.payment.web;

import java.time.LocalDate;

/**
 * 支付日趋势点。
 *
 * <p>金额单位为最小货币单位；成功金额只统计 SUCCEEDED 状态。</p>
 */
public record PaymentTrendPoint(
        LocalDate day,
        String currency,
        long intentCount,
        long succeededCount,
        long succeededTotal) {
}
