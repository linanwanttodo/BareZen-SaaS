package com.barezen.saas.gateway.security;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import reactor.core.publisher.Mono;

/**
 * 单实例内存 nonce 去重，Redis 未配置时的默认实现。
 */
public class InMemoryNonceStore implements NonceStore {

    private static final int CACHE_LIMIT = 10_000;

    private final Clock clock;
    private final ConcurrentHashMap<String, Long> nonces = new ConcurrentHashMap<>();

    public InMemoryNonceStore() {
        this(Clock.systemUTC());
    }

    public InMemoryNonceStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public Mono<Boolean> reserve(String key, long ttlSeconds) {
        long now = clock.instant().getEpochSecond();
        if (nonces.size() > CACHE_LIMIT) {
            nonces.entrySet().removeIf(entry -> entry.getValue() < now);
        }
        long expiresAt = now + ttlSeconds;
        Long previous = nonces.putIfAbsent(key, expiresAt);
        if (previous == null) {
            return Mono.just(true);
        }
        return Mono.just(previous < now && nonces.replace(key, previous, expiresAt));
    }
}
