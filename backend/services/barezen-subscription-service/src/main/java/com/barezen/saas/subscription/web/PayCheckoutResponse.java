package com.barezen.saas.subscription.web;

/**
 * 公开结账支付结果。
 */
public record PayCheckoutResponse(
        String subscriptionId,
        String status,
        String successUrl) {
}