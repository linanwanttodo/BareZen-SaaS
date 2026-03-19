package com.barezen.saas.notification.delivery;

/**
 * 通知发送抽象。实现不得抛出外部异常，失败通过结果表达。
 */
public interface NotificationProvider {

    /**
     * 发送一条通知，失败时返回安全的错误文案。
     */
    DeliveryResult send(NotificationRequest request);
}