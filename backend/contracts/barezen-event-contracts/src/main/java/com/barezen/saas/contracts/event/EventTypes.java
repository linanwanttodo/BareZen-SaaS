package com.barezen.saas.contracts.event;

import java.util.List;

/**
 * 事件类型常量。
 *
 * <p>取值与 RabbitMQ Routing Key 一致，消费端按类型路由。集合必须与真实生产者、
 * 消费者保持一致，新增或下线事件时同步修改此处与对齐测试。</p>
 */
public final class EventTypes {

    public static final String PAYMENT_INTENT_SUCCEEDED = "payment.intent.succeeded";
    public static final String PAYMENT_REFUND_SUCCEEDED = "payment.refund.succeeded";
    public static final String PAYMENT_REFUND_FAILED = "payment.refund.failed";

    public static final String SUBSCRIPTION_CREATED = "subscription.subscription.created";
    public static final String SUBSCRIPTION_RENEWED = "subscription.subscription.renewed";
    public static final String SUBSCRIPTION_CANCELED = "subscription.subscription.canceled";
    public static final String SUBSCRIPTION_CANCEL_SCHEDULED =
            "subscription.subscription.cancel_scheduled";
    public static final String SUBSCRIPTION_RESUMED = "subscription.subscription.resumed";
    public static final String SUBSCRIPTION_PAST_DUE = "subscription.subscription.past_due";
    public static final String SUBSCRIPTION_PAUSED = "subscription.subscription.paused";
    public static final String SUBSCRIPTION_EXPIRED = "subscription.subscription.expired";

    private static final List<String> ALL = List.of(
            PAYMENT_INTENT_SUCCEEDED,
            PAYMENT_REFUND_SUCCEEDED,
            PAYMENT_REFUND_FAILED,
            SUBSCRIPTION_CREATED,
            SUBSCRIPTION_RENEWED,
            SUBSCRIPTION_CANCELED,
            SUBSCRIPTION_CANCEL_SCHEDULED,
            SUBSCRIPTION_RESUMED,
            SUBSCRIPTION_PAST_DUE,
            SUBSCRIPTION_PAUSED,
            SUBSCRIPTION_EXPIRED);

    private EventTypes() {
    }

    /**
     * 全部已定义事件类型，供契约校验和文档生成使用。
     */
    public static List<String> all() {
        return ALL;
    }
}
