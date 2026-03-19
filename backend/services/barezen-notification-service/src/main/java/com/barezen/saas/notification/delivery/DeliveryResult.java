package com.barezen.saas.notification.delivery;

/**
 * 通知发送结果。
 *
 * @param success      是否成功
 * @param errorMessage 安全错误文案，不得包含提供方响应体或内部细节
 */
public record DeliveryResult(boolean success, String errorMessage) {

    public static DeliveryResult ok() {
        return new DeliveryResult(true, null);
    }

    public static DeliveryResult failure(String errorMessage) {
        return new DeliveryResult(false, errorMessage);
    }
}