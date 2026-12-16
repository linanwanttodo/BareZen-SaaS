package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Mono;

/**
 * Redis 故障时退回内存去重：同一 nonce 第二次必然被拒。
 */
class RedisNonceStoreTest {

    @Test
    @SuppressWarnings("unchecked")
    void fallsBackToInMemoryDedupeWhenRedisFails() {
        ReactiveStringRedisTemplate redis = org.mockito.Mockito.mock(
                ReactiveStringRedisTemplate.class);
        ReactiveValueOperations<String, String> operations = org.mockito.Mockito.mock(
                ReactiveValueOperations.class);
        org.mockito.Mockito.when(redis.opsForValue()).thenReturn(operations);
        org.mockito.Mockito.when(operations.setIfAbsent(
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.any(java.time.Duration.class)))
                .thenReturn(Mono.error(new IllegalStateException("redis down")));

        RedisNonceStore store = new RedisNonceStore(redis);

        assertEquals(Boolean.TRUE, store.reserve("app:nonce-1", 600).block());
        assertEquals(Boolean.FALSE, store.reserve("app:nonce-1", 600).block());
    }
}
