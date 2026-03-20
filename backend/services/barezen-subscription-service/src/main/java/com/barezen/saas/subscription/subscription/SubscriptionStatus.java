package com.barezen.saas.subscription.subscription;

/**
 * 订阅状态。
 *
 * <p>周期结束且未续费时进入 PAST_DUE，等待新的结账会话或人工处理。</p>
 */
public enum SubscriptionStatus {

    INCOMPLETE,
    ACTIVE,
    PAST_DUE,
    CANCELED
}
