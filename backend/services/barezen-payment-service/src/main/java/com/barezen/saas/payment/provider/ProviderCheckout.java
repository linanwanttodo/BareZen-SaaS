package com.barezen.saas.payment.provider;

/**
 * 渠道返回的支付跳转数据。
 *
 * @param providerReference 渠道侧交易标识
 * @param clientPayload     客户端展示数据，例如跳转地址或二维码内容
 */
public record ProviderCheckout(String providerReference, String clientPayload) {
}
