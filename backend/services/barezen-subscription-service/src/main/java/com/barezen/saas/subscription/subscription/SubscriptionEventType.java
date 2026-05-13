package com.barezen.saas.subscription.subscription;

/**
 * 订阅事件类型。
 */
public enum SubscriptionEventType {

    CREATED,
    CANCEL_SCHEDULED,
    CANCELED,
    RESUMED,
    RENEWED,
    PAST_DUE,
    PAUSED,
    EXPIRED
}
