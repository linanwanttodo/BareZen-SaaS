package com.barezen.saas.notification.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 通知消息视图，lastError 只保存安全文案。
 */
public record MessageView(
        UUID id,
        UUID tenantId,
        String recipient,
        String templateCode,
        String payload,
        String status,
        String lastError,
        Instant createdAt,
        Instant sentAt) {
}