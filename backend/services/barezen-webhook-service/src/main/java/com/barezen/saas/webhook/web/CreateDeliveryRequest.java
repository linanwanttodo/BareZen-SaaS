package com.barezen.saas.webhook.web;

import java.util.UUID;

/**
 * 内部创建投递请求，payload 为 JSON 文本。
 */
public record CreateDeliveryRequest(
        UUID endpointId,
        String eventId,
        String eventType,
        String payload) {
}