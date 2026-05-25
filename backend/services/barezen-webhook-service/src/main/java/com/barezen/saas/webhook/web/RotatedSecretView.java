package com.barezen.saas.webhook.web;

import java.util.UUID;

/**
 * 轮换后的签名密钥，只在本次响应返回原文。
 */
public record RotatedSecretView(UUID endpointId, String secret) {
}
