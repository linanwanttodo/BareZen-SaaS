package com.barezen.saas.tenant.web;

import java.util.UUID;

/**
 * 供网关验签使用的应用凭据，包含签名密钥原文。
 *
 * <p>只通过不挂载网关管理路由的内部接口返回，且调用方必须携带内部令牌。</p>
 */
public record ApplicationCredentialsView(
        UUID id,
        UUID tenantId,
        String apiSecret) {
}
