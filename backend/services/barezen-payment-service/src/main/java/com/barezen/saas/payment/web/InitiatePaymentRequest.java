package com.barezen.saas.payment.web;

/**
 * 发起渠道支付请求，提供支付完成后的跳转地址。
 */
public record InitiatePaymentRequest(String successUrl, String cancelUrl) {
}
