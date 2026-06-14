package com.barezen.saas.gateway.security;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 开放 API Key 滑动窗口限流。
 *
 * <p>单实例内存实现，按应用每分钟请求数限制；多实例部署需要改为 Redis
 * 或网关共享限流。</p>
 */
@Component
public class ApiKeyRateLimiter {

    private static final long WINDOW_MILLIS = 60_000L;

    private final int perMinute;
    private final ConcurrentHashMap<String, Deque<Long>> windows = new ConcurrentHashMap<>();

    public ApiKeyRateLimiter(
            @Value("${barezen.gateway.rate-limit.per-minute:120}") int perMinute) {
        this.perMinute = perMinute;
    }

    /**
     * 是否允许本次请求。
     */
    public boolean allow(String key) {
        if (perMinute <= 0) {
            return true;
        }
        long now = System.currentTimeMillis();
        long threshold = now - WINDOW_MILLIS;
        if (windows.size() > 10_000) {
            windows.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    return entry.getValue().isEmpty()
                            || entry.getValue().peekFirst() < threshold;
                }
            });
        }
        Deque<Long> window = windows.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (window) {
            while (!window.isEmpty() && window.peekFirst() < threshold) {
                window.pollFirst();
            }
            if (window.size() >= perMinute) {
                return false;
            }
            window.addLast(now);
            return true;
        }
    }
}
