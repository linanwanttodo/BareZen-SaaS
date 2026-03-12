package com.barezen.saas.subscription.subscription;

/**
 * 订阅状态。
 *
 * <p>当前阶段不处理 PAST_DUE 等支付失败状态，后续由支付与账单服务补充。</p>
 */
public enum SubscriptionStatus {

    INCOMPLETE,
    ACTIVE,
    CANCELED
}
