package com.barezen.saas.identity.web;

/**
 * 刷新或撤销令牌请求。
 */
public record RefreshTokenRequest(String refreshToken) {
}