package com.barezen.saas.subscription.web;

/**
 * 内部续费请求，paymentReference 为已完成支付的凭据。
 */
public record RenewSubscriptionRequest(String paymentReference) {
}
