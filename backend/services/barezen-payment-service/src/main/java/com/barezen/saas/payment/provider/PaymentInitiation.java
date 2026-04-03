package com.barezen.saas.payment.provider;

/**
 * 发起渠道支付的跳转地址。
 */
public record PaymentInitiation(String successUrl, String cancelUrl) {
}
