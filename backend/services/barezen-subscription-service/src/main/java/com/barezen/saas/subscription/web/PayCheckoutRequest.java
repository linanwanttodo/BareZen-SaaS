package com.barezen.saas.subscription.web;

import jakarta.validation.constraints.Size;

/**
 * 公开结账支付请求。
 *
 * <p>金额与币种不接受客户端输入，由目录服务决定。</p>
 */
public record PayCheckoutRequest(
        @Size(max = 100, message = "渠道引用长度不能超过100个字符")
        String providerReference) {
}