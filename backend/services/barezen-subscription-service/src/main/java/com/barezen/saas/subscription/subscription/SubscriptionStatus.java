package com.barezen.saas.subscription.subscription;

/**
 * 订阅状态。
 *
 * <p>TRIALING 表示试用周期；周期结束且未续费时进入 PAST_DUE，
 * 长期未处理进入 EXPIRED；PAUSED 表示服务暂停，周期顺延，恢复后继续计费。</p>
 */
public enum SubscriptionStatus {

    INCOMPLETE,
    TRIALING,
    ACTIVE,
    PAST_DUE,
    PAUSED,
    EXPIRED,
    CANCELED
}
