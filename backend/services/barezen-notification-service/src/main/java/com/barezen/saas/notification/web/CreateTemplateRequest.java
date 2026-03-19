package com.barezen.saas.notification.web;

/**
 * 内部创建通知模板请求。
 */
public record CreateTemplateRequest(
        String code,
        String channel,
        String subject,
        String body) {
}