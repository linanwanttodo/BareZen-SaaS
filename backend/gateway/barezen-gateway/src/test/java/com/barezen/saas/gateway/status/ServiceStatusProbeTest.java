package com.barezen.saas.gateway.status;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.contracts.api.platform.ServiceStatusItem;
import com.barezen.saas.contracts.api.platform.ServiceStatusResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

/**
 * 服务状态聚合测试。
 *
 * <p>验证聚合行为与响应内容边界：不包含 IP、端口、实例 ID 或元数据。</p>
 */
class ServiceStatusProbeTest {

    private final ServiceStatusProbe probe = new ServiceStatusProbe(
            org.springframework.web.reactive.function.client.WebClient.builder(),
            new FixedAddresses());

    /**
     * 固定地址解析：identity 返回地址，其他返回空。
     */
    private static final class FixedAddresses extends ServiceDiscoveryAddresses {
        FixedAddresses() {
            super(null);
        }

        @Override
        public Mono<String> addressOf(String serviceName) {
            if ("barezen-identity-service".equals(serviceName)) {
                return Mono.just("http://10.0.0.1:8080");
            }
            return Mono.empty();
        }
    }

    @Test
    void probeAllReturnsEveryServiceWithStatus() {
        List<ServiceStatusProbe.ServiceStatusResult> results =
                probe.probeAll().block(java.time.Duration.ofSeconds(10));

        assertEquals(11, results.size());
        assertTrue(results.stream().allMatch(result -> result.status() != null));
        // 无地址服务标记为 UNKNOWN，不抛异常
        assertTrue(results.stream()
                .filter(result -> "barezen-tenant-service".equals(result.name()))
                .allMatch(result -> result.status() == com.barezen.saas.contracts.api.platform.PlatformServiceStatus.UNKNOWN));
    }

    @Test
    void responseItemsNeverContainInstanceDetails() {
        ServiceStatusResponse response = new ServiceStatusResponse(List.of(
                new ServiceStatusItem("barezen-gateway",
                        com.barezen.saas.contracts.api.platform.PlatformServiceStatus.UP, Instant.now())),
                Instant.now());

        String serialized = response.toString();
        assertFalse(serialized.contains("10.0.0.1"));
        assertFalse(serialized.contains("port"));
        assertFalse(serialized.contains("instance"));
        assertFalse(serialized.contains("metadata"));
    }

}
