package com.barezen.saas.webhook.delivery;

/**
 * Webhook 投递抽象。
 */
public interface WebhookSender {

    /**
     * 投递一次事件，不抛出网络异常，失败通过结果表达。
     */
    DeliveryResult send(EndpointTarget target);
}