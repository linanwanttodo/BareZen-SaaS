package com.barezen.saas.notification.web;

import java.time.Instant;
import java.util.UUID;

/**
 * 通知模板视图。
 */
public record TemplateView(
        UUID id,
        String code,
        String channel,
        String subject,
        String body,
        Instant createdAt) {
}