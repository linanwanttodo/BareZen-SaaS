package com.barezen.saas.gateway.security;

import reactor.core.publisher.Mono;

/**
 * Nonce 去重存储。
 *
 * <p>同一应用密钥下的 nonce 在有效期内只能占用一次；存储失败时按放行处理，
 * 保持与单实例实现相同的可用性，同时记录告警。</p>
 */
public interface NonceStore {

    /**
     * 尝试占用 nonce，返回 true 表示首次使用。
     */
    Mono<Boolean> reserve(String key, long ttlSeconds);
}
