package com.barezen.saas.webhook.web;

/**
 * 轮换端点签名密钥请求。secret 为空时由服务端生成。
 */
public record RotateSecretRequest(String secret) {
}
