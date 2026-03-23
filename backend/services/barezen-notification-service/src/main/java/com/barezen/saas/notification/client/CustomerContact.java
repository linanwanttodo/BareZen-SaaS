package com.barezen.saas.notification.client;

import java.util.UUID;

/**
 * 客户联系方式视图，只保留发送通知所需字段。
 */
public record CustomerContact(UUID id, UUID tenantId, String email, String name, String status) {
}