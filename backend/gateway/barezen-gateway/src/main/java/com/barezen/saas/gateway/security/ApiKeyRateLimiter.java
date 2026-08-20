package com.barezen.saas.gateway.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * 开放 API Key 限流。
 *
 * <p>两级同时限流：来源地址与 Key 各有一个每分钟配额。
 * Key 在验签前不可信，只按 Key 分桶会被轮换 Key 绕过；只按地址会让同一
 * 出口地址后的多个应用互相挤占，因此两级都要通过。</p>
 *
 * <p>计数由 {@link RateLimitStore} 提供：未配置 Redis 时为单实例内存滑动窗口，
 * 配置后多网关实例共享固定窗口配额。分桶用 Key 的 SHA-256，
 * 不同 Key 哈希碰撞会互相挤占配额，存储里也不保留明文 Key。</p>
 */
@Component
public class ApiKeyRateLimiter {

    private static final long WINDOW_MILLIS = 60_000L;
    private static final String IP_PREFIX = "ip:";
    private static final String KEY_PREFIX = "key:";

    private final RateLimitStore store;
    private final int perKeyPerMinute;
    private final int perIpPerMinute;

    /** 测试与单实例部署使用的内存实现。 */
    public ApiKeyRateLimiter(int perKeyPerMinute, int perIpPerMinute) {
        this(new InMemoryRateLimitStore(), perKeyPerMinute, perIpPerMinute);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ApiKeyRateLimiter(RateLimitStore store,
                             @Value("${barezen.gateway.rate-limit.per-minute:120}") int perKeyPerMinute,
                             @Value("${barezen.gateway.rate-limit.per-ip-per-minute:600}") int perIpPerMinute) {
        this.store = store;
        this.perKeyPerMinute = perKeyPerMinute;
        this.perIpPerMinute = perIpPerMinute;
    }

    /**
     * 是否允许本次请求。地址配额始终先记，即使 Key 配额已超也计入地址用量。
     */
    public Mono<Boolean> allow(String clientAddress, String apiKey) {
        if (perKeyPerMinute <= 0 && perIpPerMinute <= 0) {
            return Mono.just(Boolean.TRUE);
        }
        String address = clientAddress == null || clientAddress.isBlank()
                ? "unknown" : clientAddress;
        if (perIpPerMinute <= 0) {
            return acquireKeyQuota(apiKey);
        }
        return store.tryAcquire(IP_PREFIX + address, perIpPerMinute, WINDOW_MILLIS)
                .flatMap(ipAllowed -> ipAllowed ? acquireKeyQuota(apiKey) : Mono.just(Boolean.FALSE));
    }

    private Mono<Boolean> acquireKeyQuota(String apiKey) {
        if (perKeyPerMinute <= 0) {
            return Mono.just(Boolean.TRUE);
        }
        // 只按 Key 分桶：同一应用从多个地址发起的请求共享配额。
        return store.tryAcquire(KEY_PREFIX + bucketOf(apiKey), perKeyPerMinute, WINDOW_MILLIS);
    }

    private static String bucketOf(String apiKey) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(apiKey.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("无法计算 Key 分桶哈希", exception);
        }
    }
}
