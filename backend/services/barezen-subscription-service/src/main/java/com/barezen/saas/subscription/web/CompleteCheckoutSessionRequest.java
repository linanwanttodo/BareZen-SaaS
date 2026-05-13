package com.barezen.saas.subscription.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 内部完成结账会话请求。
 *
 * <p>订阅服务不跨库读取套餐周期，调用方需提供计费周期与周期数量。
 * {@code trial} 为 true 时首个周期为试用周期，订阅以 TRIALING 状态创建。</p>
 */
public record CompleteCheckoutSessionRequest(
        @NotBlank(message = "支付引用不能为空")
        @Size(max = 100, message = "支付引用长度不能超过100个字符")
        String paymentReference,

        @NotBlank(message = "计费周期不能为空")
        String billingInterval,

        @NotNull(message = "计费周期数量不能为空")
        Integer intervalCount,

        Boolean trial) {

    /**
     * 是否按试用创建。字段缺省视为 false。
     */
    public boolean isTrial() {
        return Boolean.TRUE.equals(trial);
    }
}
