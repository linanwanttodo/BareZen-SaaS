package com.barezen.saas.gateway.security;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import reactor.core.publisher.Mono;

/**
 * Redis 共享 nonce 去重：SET NX EX，多网关实例共用一份占用记录。
 *
 * <p>Redis 不可用时放行并记录告警，避免存储故障放大为开放 API 整体不可用。</p>
 */
public class RedisNonceStore implements NonceStore {

    private static final Logger log = LoggerFactory.getLogger(RedisNonceStore.class);
    private static final String PREFIX = "barezen:openapi:nonce:";

    private final ReactiveStringRedisTemplate redis;
    private final NonceStore fallback = new InMemoryNonceStore();

    public RedisNonceStore(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Mono<Boolean> reserve(String key, long ttlSeconds) {
        return redis.opsForValue()
                .setIfAbsent(PREFIX + key, "1", Duration.ofSeconds(ttlSeconds))
                .defaultIfEmpty(Boolean.FALSE)
                .onErrorResume(error -> {
                    // Redis 故障时退回单实例内存去重：宁可拒绝重放，也不整体放行
                    log.warn("Redis nonce 去重失败，退回内存去重", error);
                    return fallback.reserve(key, ttlSeconds);
                });
    }
}
