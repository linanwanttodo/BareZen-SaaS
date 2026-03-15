package com.barezen.saas.usage.web;

import java.util.UUID;

/**
 * 内部创建计量项请求。
 */
public record CreateMeterRequest(
        UUID tenantId,
        String code,
        String name,
        String unit) {
}