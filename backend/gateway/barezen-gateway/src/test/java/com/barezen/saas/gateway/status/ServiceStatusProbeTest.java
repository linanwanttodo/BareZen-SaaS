package com.barezen.saas.gateway.status;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.contracts.api.platform.PlatformServiceStatus;
import com.barezen.saas.contracts.api.platform.ServiceStatusItem;
import com.barezen.saas.contracts.api.platform.ServiceStatusResponse;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

/**
 * 服务状态聚合测试。
 *
 * <p>用本机 HTTP 桩验证 UP/DOWN/UNKNOWN 映射，不访问外部网络；
 * 同时验证响应不包含 IP、端口、实例 ID 或元数据。</p>
 */
class ServiceStatusProbeTest {

    private HttpServer upServer;
    private HttpServer downServer;

    @AfterEach
    void stopServers() {
        if (upServer != null) {
            upServer.stop(0);
        }
        if (downServer != null) {
            downServer.stop(0);
        }
    }

    @Test
    void probeAllMapsHealthResponsesToStatuses() throws IOException {
        upServer = server(200);
        downServer = server(500);
        ServiceStatusProbe probe = new ServiceStatusProbe(
                org.springframework.web.reactive.function.client.WebClient.builder(),
                new FixedAddresses(upServer, downServer));

        List<ServiceStatusProbe.ServiceStatusResult> results =
                probe.probeAll().block(java.time.Duration.ofSeconds(10));

        assertEquals(11, results.size());
        assertEquals(PlatformServiceStatus.UP, statusOf(results, "barezen-identity-service"));
        assertEquals(PlatformServiceStatus.DOWN, statusOf(results, "barezen-tenant-service"));
        assertEquals(PlatformServiceStatus.UNKNOWN, statusOf(results, "barezen-catalog-service"));
    }

    @Test
    void responseItemsNeverContainInstanceDetails() {
        ServiceStatusResponse response = new ServiceStatusResponse(List.of(
                new ServiceStatusItem("barezen-gateway", PlatformServiceStatus.UP, Instant.now())),
                Instant.now());

        String serialized = response.toString();
        assertFalse(serialized.contains("10.0.0.1"));
        assertFalse(serialized.contains("port"));
        assertFalse(serialized.contains("instance"));
        assertFalse(serialized.contains("metadata"));
    }

    private static PlatformServiceStatus statusOf(
            List<ServiceStatusProbe.ServiceStatusResult> results, String name) {
        return results.stream()
                .filter(result -> name.equals(result.name()))
                .map(ServiceStatusProbe.ServiceStatusResult::status)
                .findFirst()
                .orElseThrow();
    }

    private static HttpServer server(int statusCode) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/actuator/health", exchange -> {
            exchange.sendResponseHeaders(statusCode, -1);
            exchange.close();
        });
        server.start();
        return server;
    }

    /**
     * 固定地址解析：identity 指向正常服务，tenant 指向故障服务，其他无地址。
     */
    private static final class FixedAddresses extends ServiceDiscoveryAddresses {
        private final HttpServer upServer;
        private final HttpServer downServer;

        private FixedAddresses(HttpServer upServer, HttpServer downServer) {
            super(null);
            this.upServer = upServer;
            this.downServer = downServer;
        }

        @Override
        public Mono<java.util.List<String>> addressesOf(String serviceName) {
            return addressOf(serviceName).map(java.util.List::of);
        }

        @Override
        public Mono<String> addressOf(String serviceName) {
            if ("barezen-identity-service".equals(serviceName)) {
                return Mono.just(address(upServer));
            }
            if ("barezen-tenant-service".equals(serviceName)) {
                return Mono.just(address(downServer));
            }
            return Mono.empty();
        }

        private static String address(HttpServer server) {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }
    }
}
