package com.barezen.saas.gateway.security;

/**
 * 租户服务校验开放 API Key 时不可用。
 *
 * <p>下游 403、5xx、超时与连接失败都归入此类；网关据此返回 503，
 * 与「Key 无效」的 401 区分开，避免配置错误或下游抖动被静默折叠成
 * 所有开放 API 未认证。</p>
 */
public class TenantVerifierUnavailableException extends RuntimeException {

    public TenantVerifierUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
