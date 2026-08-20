package com.barezen.saas.gateway.security;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import reactor.core.publisher.Mono;

/**
 * 单实例滑动窗口限流，Redis 未配置时的默认实现。
 */
public class InMemoryRateLimitStore implements RateLimitStore {

    private final ConcurrentHashMap<String, Deque<Long>> windows = new ConcurrentHashMap<>();

    @Override
    public Mono<Boolean> tryAcquire(String bucket, int limit, long windowMillis) {
        return Mono.fromSupplier(() -> record(bucket, limit, windowMillis));
    }

    private boolean record(String bucket, int limit, long windowMillis) {
        long now = System.currentTimeMillis();
        long threshold = now - windowMillis;
        if (windows.size() > 10_000) {
            windows.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    return entry.getValue().isEmpty()
                            || entry.getValue().peekFirst() < threshold;
                }
            });
        }
        Deque<Long> window = windows.computeIfAbsent(bucket, ignored -> new ArrayDeque<>());
        synchronized (window) {
            while (!window.isEmpty() && window.peekFirst() < threshold) {
                window.pollFirst();
            }
            if (window.size() >= limit) {
                return false;
            }
            window.addLast(now);
            return true;
        }
    }
}
