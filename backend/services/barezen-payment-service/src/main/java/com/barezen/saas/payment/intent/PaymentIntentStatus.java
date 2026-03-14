package com.barezen.saas.payment.intent;

/**
 * 支付意图状态。
 */
public enum PaymentIntentStatus {

    REQUIRES_CONFIRMATION,
    SUCCEEDED,
    FAILED,
    CANCELED,
    PARTIALLY_REFUNDED,
    REFUNDED
}