package com.barezen.saas.identity.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 对外的用户视图，不包含密码哈希等敏感字段。
 */
public record UserView(
        UUID id,
        String email,
        String displayName,
        String status,
        List<String> roles,
        Instant createdAt) {
}