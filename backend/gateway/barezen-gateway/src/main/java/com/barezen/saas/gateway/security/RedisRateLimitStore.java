package com.barezen.saas.gateway.security;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import reactor.core.publisher.Mono;

/**
 * Redis 共享固定窗口限流：INCR 后首键设置过期，多网关实例共用配额。
 *
 * <p>Redis 不可用时放行并记录告警，避免存储故障放大为开放 API 整体不可用。</p>
 */
public class RedisRateLimitStore implements RateLimitStore {

    private static final Logger log = LoggerFactory.getLogger(RedisRateLimitStore.class);
    private static final String PREFIX = "barezen:openapi:limit:";

    private final ReactiveStringRedisTemplate redis;

    public RedisRateLimitStore(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Mono<Boolean> tryAcquire(String bucket, int limit, long windowMillis) {
        String key = PREFIX + bucket;
        return redis.opsForValue()
                .increment(key)
                .flatMap(count -> count == 1
                        ? redis.expire(key, Duration.ofMillis(windowMillis)).thenReturn(count)
                        : Mono.just(count))
                .map(count -> count <= limit)
                .defaultIfEmpty(Boolean.TRUE)
                .onErrorResume(error -> {
                    log.warn("Redis 限流计数失败，按放行处理", error);
                    return Mono.just(Boolean.TRUE);
                });
    }
}
