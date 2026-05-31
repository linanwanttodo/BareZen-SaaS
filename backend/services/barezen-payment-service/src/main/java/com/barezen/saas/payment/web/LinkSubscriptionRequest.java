package com.barezen.saas.payment.web;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * 结账完成后关联订阅请求。
 */
public record LinkSubscriptionRequest(
        @NotNull(message = "订阅 ID 不能为空")
        UUID subscriptionId) {
}
