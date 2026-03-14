package com.barezen.saas.payment.web;

/**
 * 内部确认支付意图请求。
 */
public record ConfirmPaymentIntentRequest(String providerReference) {
}