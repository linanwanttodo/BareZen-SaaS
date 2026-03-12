package com.barezen.saas.subscription.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * 内部创建结账会话请求。
 */
public record CreateCheckoutSessionRequest(
        @NotNull(message = "租户 ID 不能为空")
        UUID tenantId,

        @NotNull(message = "客户 ID 不能为空")
        UUID customerId,

        @NotNull(message = "套餐 ID 不能为空")
        UUID planId,

        @NotNull(message = "价格 ID 不能为空")
        UUID priceId,

        @Size(max = 500, message = "成功回跳链接长度不能超过500个字符")
        String successUrl,

        @Size(max = 500, message = "取消回跳链接长度不能超过500个字符")
        String cancelUrl) {
}
