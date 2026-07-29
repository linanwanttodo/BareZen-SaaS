package com.barezen.saas.subscription.web;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * 开放 API 创建结账会话请求。
 *
 * <p>租户来自 API Key 上下文，请求体只指定客户、套餐与价格。</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenCreateCheckoutSessionRequest(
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