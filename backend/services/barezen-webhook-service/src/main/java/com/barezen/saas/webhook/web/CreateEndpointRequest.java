package com.barezen.saas.webhook.web;

import java.util.List;
import java.util.UUID;

/**
 * 内部注册端点请求。
 */
public record CreateEndpointRequest(
        UUID tenantId,
        String url,
        String secret,
        List<String> events) {
}