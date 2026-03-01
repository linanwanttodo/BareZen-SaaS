package com.barezen.saas.contracts.event;

import java.util.List;

/**
 * 事件类型常量。
 *
 * <p>取值与 RabbitMQ Routing Key 一致。骨架阶段只定义契约，不发布这些事件。</p>
 */
public final class EventTypes {

    public static final String PAYMENT_ORDER_SUCCEEDED = "payment.order.succeeded";
    public static final String PAYMENT_ORDER_FAILED = "payment.order.failed";
    public static final String PAYMENT_ORDER_REFUNDED = "payment.order.refunded";

    public static final String SUBSCRIPTION_CREATED = "subscription.subscription.created";
    public static final String SUBSCRIPTION_ACTIVATED = "subscription.subscription.activated";
    public static final String SUBSCRIPTION_RENEWED = "subscription.subscription.renewed";
    public static final String SUBSCRIPTION_CANCELED = "subscription.subscription.canceled";
    public static final String SUBSCRIPTION_EXPIRED = "subscription.subscription.expired";

    public static final String INVOICE_CREATED = "billing.invoice.created";
    public static final String INVOICE_PAID = "billing.invoice.paid";

    public static final String USAGE_RECORDED = "usage.event.recorded";

    public static final String ENTITLEMENT_ACTIVATED = "entitlement.entitlement.activated";
    public static final String ENTITLEMENT_REVOKED = "entitlement.entitlement.revoked";
    public static final String ENTITLEMENT_CHANGED = "entitlement.entitlement.changed";

    private static final List<String> ALL = List.of(
            PAYMENT_ORDER_SUCCEEDED,
            PAYMENT_ORDER_FAILED,
            PAYMENT_ORDER_REFUNDED,
            SUBSCRIPTION_CREATED,
            SUBSCRIPTION_ACTIVATED,
            SUBSCRIPTION_RENEWED,
            SUBSCRIPTION_CANCELED,
            SUBSCRIPTION_EXPIRED,
            INVOICE_CREATED,
            INVOICE_PAID,
            USAGE_RECORDED,
            ENTITLEMENT_ACTIVATED,
            ENTITLEMENT_REVOKED,
            ENTITLEMENT_CHANGED);

    private EventTypes() {
    }

    /**
     * 全部已定义事件类型，供契约校验和文档生成使用。
     */
    public static List<String> all() {
        return ALL;
    }
}
