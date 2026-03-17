package com.barezen.saas.webhook.delivery;

/**
 * 一次投递的目标与内容。
 *
 * @param url       目标地址
 * @param secret    签名密钥
 * @param eventId   事件 ID
 * @param eventType 事件类型
 * @param payload   JSON 文本
 */
public record EndpointTarget(
        String url,
        String secret,
        String eventId,
        String eventType,
        String payload) {
}