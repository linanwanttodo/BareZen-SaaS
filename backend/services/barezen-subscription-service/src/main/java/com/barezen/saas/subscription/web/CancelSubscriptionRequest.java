package com.barezen.saas.subscription.web;

import jakarta.validation.constraints.NotNull;

/**
 * 内部取消订阅请求。
 *
 * <p>{@code atPeriodEnd} 为 true 时只标记周期结束时取消，为 false 时立即取消。</p>
 */
public record CancelSubscriptionRequest(
        @NotNull(message = "atPeriodEnd 不能为空")
        Boolean atPeriodEnd) {
}
