package com.barezen.saas.notification.web;

import java.util.UUID;

/**
 * 内部创建通知消息请求，payload 为不透明文本。
 */
public record CreateMessageRequest(
        UUID tenantId,
        String recipient,
        String templateCode,
        String payload) {
}