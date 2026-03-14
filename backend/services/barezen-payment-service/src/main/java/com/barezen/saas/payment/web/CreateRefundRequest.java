package com.barezen.saas.payment.web;

import jakarta.validation.constraints.NotNull;

/**
 * 内部创建退款请求。
 */
public record CreateRefundRequest(
        @NotNull(message = "退款金额不能为空")
        Long amount,

        String reason,

        String idempotencyKey) {
}