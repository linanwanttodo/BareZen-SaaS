package com.barezen.saas.subscription.web;

/**
 * 公开结账支付结果。
 */
public record PayCheckoutResponse(
        String subscriptionId,
        String status,
        String successUrl,
        String provider,
        String clientPayload) {

    public PayCheckoutResponse(String subscriptionId, String status, String successUrl) {
        this(subscriptionId, status, successUrl, "manual", null);
    }
}