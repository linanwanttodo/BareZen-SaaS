package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import reactor.core.publisher.Flux;

/**
 * Redis 限流计数：脚本返回计数，超过上限拒绝。
 */
class RedisRateLimitStoreTest {

    @Test
    void rejectsWhenScriptCountExceedsLimit() {
        ReactiveStringRedisTemplate redis = org.mockito.Mockito.mock(
                ReactiveStringRedisTemplate.class);
        org.mockito.Mockito.when(redis.execute(
                        ArgumentMatchers.any(org.springframework.data.redis.core.script.RedisScript.class),
                        ArgumentMatchers.anyList(), ArgumentMatchers.anyList()))
                .thenReturn(Flux.just(1L))
                .thenReturn(Flux.just(4L));

        RedisRateLimitStore store = new RedisRateLimitStore(redis);

        assertEquals(Boolean.TRUE,
                store.tryAcquire("key:x", 3, 60_000L).block());
        assertEquals(Boolean.FALSE,
                store.tryAcquire("key:x", 3, 60_000L).block());
    }
}
