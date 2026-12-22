package com.barezen.saas.gateway.security;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.List;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import reactor.core.publisher.Mono;

/**
 * Redis 共享固定窗口限流：INCR 后首键设置过期，多网关实例共用配额。
 *
 * <p>Redis 不可用时退回单实例内存限流并记录告警：不会因存储故障整体放行，
 * 也不会完全阻断开放 API。</p>
 */
public class RedisRateLimitStore implements RateLimitStore {

    private static final Logger log = LoggerFactory.getLogger(RedisRateLimitStore.class);
    private static final String PREFIX = "barezen:openapi:limit:";

    /** INCR 与首次 EXPIRE 在同一脚本内执行，避免并发下窗口永不过期。 */
    private static final RedisScript<Long> INCREMENT_WITH_TTL = RedisScript.of(
            "local c = redis.call('INCR', KEYS[1]) "
                    + "if c == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end "
                    + "return c", Long.class);

    private final ReactiveStringRedisTemplate redis;
    private final RateLimitStore fallback = new InMemoryRateLimitStore();

    public RedisRateLimitStore(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Mono<Boolean> tryAcquire(String bucket, int limit, long windowMillis) {
        String key = PREFIX + bucket;
        long seconds = Math.max(1L, windowMillis / 1000L);
        return redis.execute(INCREMENT_WITH_TTL, List.of(key), List.of(String.valueOf(seconds)))
                .next()
                .map(count -> count <= limit)
                .defaultIfEmpty(Boolean.TRUE)
                .onErrorResume(error -> {
                    log.warn("Redis 限流计数失败，退回内存限流", error);
                    return fallback.tryAcquire(bucket, limit, windowMillis);
                });
    }
}
