package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * 租户服务 Key 校验的失败分类。
 *
 * <p>用 JDK 内置 HttpServer 模拟下游：Key 不存在（404）按无效 Key 处理，
 * 5xx、超时与连接失败按依赖不可用处理，不再折叠成同一个 401。</p>
 */
class TenantApiKeyVerifierTest {

    private HttpServer server;
    private int port;
    private final AtomicInteger hits = new AtomicInteger();

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal-api/v1/open-api-applications/verify", exchange -> {
            hits.incrementAndGet();
            // 分支按 Key 值选择，校验器把 Key 放在请求头而不是 URL 上
            String apiKey = exchange.getRequestHeaders().getFirst("X-Api-Key");
            if (apiKey == null) {
                exchange.sendResponseHeaders(400, -1);
                exchange.close();
            } else if (apiKey.endsWith("-404")) {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
            } else if (apiKey.endsWith("-500")) {
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
            } else if (apiKey.endsWith("-hang")) {
                // 不响应也不关闭，触发客户端 2 秒超时
                return;
            } else {
                byte[] body = ("{\"data\":{\"id\":\"" + UUID.randomUUID() + "\","
                        + "\"tenantId\":\"" + UUID.randomUUID() + "\","
                        + "\"apiSecret\":\"bz_sk_test\"},\"error\":null}")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            }
        });
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        port = server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private TenantApiKeyVerifier verifier() {
        return new TenantApiKeyVerifier(WebClient.builder(),
                "http://127.0.0.1:" + port, "internal-secret");
    }

    @Test
    void returnsIdentityForValidKey() {
        Optional<ApiKeyVerifier.Identity> identity = verifier().verify("bz_live_ok")
                .block(java.time.Duration.ofSeconds(5));

        assertTrue(identity.isPresent());
        assertEquals("bz_sk_test", identity.get().apiSecret());
    }

    @Test
    void unknownKeyMapsToEmptyInsteadOfError() {
        Optional<ApiKeyVerifier.Identity> identity = verifier().verify("bz_live-404")
                .block(java.time.Duration.ofSeconds(5));

        assertTrue(identity.isEmpty());
    }

    @Test
    void downstreamErrorMapsToUnavailable() {
        var error = org.junit.jupiter.api.Assertions.assertThrows(
                TenantVerifierUnavailableException.class,
                () -> verifier().verify("bz_live-500")
                        .block(java.time.Duration.ofSeconds(5)));

        assertEquals("租户服务暂时不可用", error.getMessage());
    }

    @Test
    void timeoutMapsToUnavailable() {
        var error = org.junit.jupiter.api.Assertions.assertThrows(
                TenantVerifierUnavailableException.class,
                () -> verifier().verify("bz_live-hang")
                        .block(java.time.Duration.ofSeconds(10)));

        assertEquals("租户服务暂时不可用", error.getMessage());
    }

    @Test
    void connectionRefusedMapsToUnavailable() {
        TenantApiKeyVerifier unreachable = new TenantApiKeyVerifier(WebClient.builder(),
                "http://127.0.0.1:1", "internal-secret");

        org.junit.jupiter.api.Assertions.assertThrows(
                TenantVerifierUnavailableException.class,
                () -> unreachable.verify("bz_live_ok")
                        .block(java.time.Duration.ofSeconds(5)));
    }
}
