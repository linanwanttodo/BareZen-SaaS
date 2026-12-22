package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import reactor.core.publisher.Flux;

/**
 * Redis 共享 nonce 去重与限流的真实 Redis 集成测试。
 */
@Testcontainers(disabledWithoutDocker = true)
class RedisSharedStoreIT {

    @Container
    static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    private static LettuceConnectionFactory factory;
    private static ReactiveStringRedisTemplate template;

    @BeforeAll
    static void setUpRedis() {
        RedisStandaloneConfiguration configuration = new RedisStandaloneConfiguration(
                REDIS.getHost(), REDIS.getMappedPort(6379));
        factory = new LettuceConnectionFactory(configuration);
        factory.afterPropertiesSet();
        template = new ReactiveStringRedisTemplate(factory);
    }

    @AfterAll
    static void tearDownRedis() {
        if (factory != null) {
            factory.destroy();
        }
    }

    @Test
    void nonceReserveIsAtomicAndCarriesTtl() {
        RedisNonceStore store = new RedisNonceStore(template);
        String key = "it-" + UUID.randomUUID();

        assertTrue(store.reserve(key, 60).block());
        assertFalse(store.reserve(key, 60).block());

        Duration ttl = template.getExpire("barezen:openapi:nonce:" + key).block();
        assertNotNull(ttl);
        assertTrue(ttl.toSeconds() > 0 && ttl.toSeconds() <= 60);
    }

    @Test
    void concurrentNonceReservationOnlyOneWins() {
        RedisNonceStore store = new RedisNonceStore(template);
        String key = "concurrent-" + UUID.randomUUID();

        List<Boolean> results = Flux.range(0, 20)
                .flatMap(index -> store.reserve(key, 60), 20)
                .collectList()
                .block();

        assertNotNull(results);
        assertEquals(20, results.size());
        assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
    }

    @Test
    void rateLimitCountsWithinWindowAndResetsAfterExpiry() throws InterruptedException {
        RedisRateLimitStore store = new RedisRateLimitStore(template);
        String bucket = "it-" + UUID.randomUUID();

        assertTrue(store.tryAcquire(bucket, 3, 1000L).block());
        assertTrue(store.tryAcquire(bucket, 3, 1000L).block());
        assertTrue(store.tryAcquire(bucket, 3, 1000L).block());
        assertFalse(store.tryAcquire(bucket, 3, 1000L).block());

        Duration ttl = template.getExpire("barezen:openapi:limit:" + bucket).block();
        assertNotNull(ttl);
        assertTrue(ttl.toMillis() > 0);

        Thread.sleep(1500);
        assertTrue(store.tryAcquire(bucket, 3, 1000L).block());
    }

    @Test
    void redisFailureDegradesSafely() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        LettuceConnectionFactory badFactory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration("127.0.0.1", closedPort),
                LettuceClientConfiguration.builder()
                        .commandTimeout(Duration.ofMillis(500))
                        .build());
        badFactory.afterPropertiesSet();
        try {
            ReactiveStringRedisTemplate badTemplate = new ReactiveStringRedisTemplate(badFactory);
            RedisNonceStore nonceStore = new RedisNonceStore(badTemplate);
            String nonce = "fallback-" + UUID.randomUUID();
            assertTrue(nonceStore.reserve(nonce, 60).block(Duration.ofSeconds(5)));
            assertFalse(nonceStore.reserve(nonce, 60).block(Duration.ofSeconds(5)));

            RedisRateLimitStore limitStore = new RedisRateLimitStore(badTemplate);
            String bucket = "fallback-" + UUID.randomUUID();
            assertTrue(limitStore.tryAcquire(bucket, 1, 60_000L).block(Duration.ofSeconds(5)));
            assertFalse(limitStore.tryAcquire(bucket, 1, 60_000L).block(Duration.ofSeconds(5)),
                    "Redis 故障时应退回内存限流，超过配额仍拒绝");
        } finally {
            badFactory.destroy();
        }
    }
}
