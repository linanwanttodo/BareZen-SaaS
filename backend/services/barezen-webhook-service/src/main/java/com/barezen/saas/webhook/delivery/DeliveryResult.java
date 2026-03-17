package com.barezen.saas.webhook.delivery;

/**
 * 投递结果。
 *
 * @param success        是否成功
 * @param responseStatus 目标返回的 HTTP 状态码，请求未发出时为 null
 * @param errorMessage   安全错误文案，不包含响应体或内部地址
 */
public record DeliveryResult(boolean success, Integer responseStatus, String errorMessage) {

    public static DeliveryResult success(int responseStatus) {
        return new DeliveryResult(true, responseStatus, null);
    }

    public static DeliveryResult failure(Integer responseStatus, String errorMessage) {
        return new DeliveryResult(false, responseStatus, errorMessage);
    }
}