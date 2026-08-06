package com.barezen.saas.gateway.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 开放 API Key 滑动窗口限流。
 *
 * <p>单实例内存实现。两级同时限流：来源地址与 Key 各有一个每分钟配额。
 * Key 在验签前不可信，只按 Key 分会话会被轮换 Key 绕过；只按地址会让同一
 * 出口地址后的多个应用互相挤占，因此两级都要通过。多实例部署需要改为
 * Redis 或网关共享限流。</p>
 */
@Component
public class ApiKeyRateLimiter {

    private static final long WINDOW_MILLIS = 60_000L;
    private static final String IP_PREFIX = "ip:";
    private static final String KEY_PREFIX = "key:";

    private final int perKeyPerMinute;
    private final int perIpPerMinute;
    private final ConcurrentHashMap<String, Deque<Long>> windows = new ConcurrentHashMap<>();

    public ApiKeyRateLimiter(
            @Value("${barezen.gateway.rate-limit.per-minute:120}") int perKeyPerMinute,
            @Value("${barezen.gateway.rate-limit.per-ip-per-minute:600}") int perIpPerMinute) {
        this.perKeyPerMinute = perKeyPerMinute;
        this.perIpPerMinute = perIpPerMinute;
    }

    /**
     * 是否允许本次请求。地址配额始终先记，即使 Key 配额已超也计入地址用量。
     */
    public boolean allow(String clientAddress, String apiKey) {
        if (perKeyPerMinute <= 0 && perIpPerMinute <= 0) {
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
        String address = clientAddress == null || clientAddress.isBlank()
                ? "unknown" : clientAddress;
        if (perIpPerMinute > 0
                && !record(IP_PREFIX + address, perIpPerMinute, now, threshold)) {
            return false;
        }
        if (perKeyPerMinute <= 0) {
            return true;
        }
        // 只按 Key 分桶：同一应用从多个地址发起的请求共享配额。
        // 分桶用 Key 的 SHA-256，不同 Key 哈希碰撞会互相挤占配额，内存里也不保留明文 Key。
        String keyBucket = KEY_PREFIX + bucketOf(apiKey);
        return record(keyBucket, perKeyPerMinute, now, threshold);
    }

    private static String bucketOf(String apiKey) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(apiKey.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("无法计算 Key 分桶哈希", exception);
        }
    }

    private boolean record(String bucket, int limit, long now, long threshold) {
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
