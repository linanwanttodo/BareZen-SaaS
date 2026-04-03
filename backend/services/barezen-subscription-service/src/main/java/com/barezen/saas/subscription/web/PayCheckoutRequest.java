package com.barezen.saas.subscription.web;

import jakarta.validation.constraints.Size;

/**
 * 公开结账支付请求。
 *
 * <p>金额与币种不接受客户端输入，由目录服务决定。</p>
 */
public record PayCheckoutRequest(
        @Size(max = 100, message = "渠道引用长度不能超过100个字符")
        String providerReference,

        @Size(max = 30, message = "渠道名称长度不能超过30个字符")
        String provider,

        @Size(max = 500, message = "返回地址长度不能超过500个字符")
        String returnUrl) {

    public PayCheckoutRequest(String providerReference) {
        this(providerReference, null, null);
    }
}