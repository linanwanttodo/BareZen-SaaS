package com.barezen.saas.gateway.status;

import com.barezen.saas.contracts.api.platform.PlatformServiceStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * 服务状态探测。
 *
 * <p>通过服务发现地址访问各服务内部健康端点，聚合为对外可见的三态状态。
 * 单个服务失败不阻塞整体聚合。响应不包含实例 IP、端口、实例 ID 或元数据。</p>
 */
@Service
public class ServiceStatusProbe {

    private static final Logger log = LoggerFactory.getLogger(ServiceStatusProbe.class);

    /** 聚合包含的固定服务清单：Gateway 自身加 10 个业务服务。 */
    public static final List<String> SERVICE_NAMES = List.of(
            "barezen-gateway",
            "barezen-identity-service",
            "barezen-tenant-service",
            "barezen-catalog-service",
            "barezen-subscription-service",
            "barezen-payment-service",
            "barezen-billing-service",
            "barezen-usage-service",
            "barezen-entitlement-service",
            "barezen-webhook-service",
            "barezen-notification-service");

    /** 内部健康端点，只在容器网络或本机回环可达。 */
    static final String HEALTH_PATH = "/actuator/health";

    /** 单个服务探测超时。 */
    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private final WebClient.Builder webClientBuilder;
    private final ServiceDiscoveryAddresses discovery;

    public ServiceStatusProbe(WebClient.Builder webClientBuilder, ServiceDiscoveryAddresses discovery) {
        this.webClientBuilder = webClientBuilder;
        this.discovery = discovery;
    }

    /**
     * 探测单个服务的健康状态。
     */
    public Mono<ServiceStatusResult> probe(String serviceName) {
        return discovery.addressesOf(serviceName)
                .flatMap(addresses -> {
                    if (addresses.isEmpty()) {
                        return Mono.just(new ServiceStatusResult(serviceName,
                                PlatformServiceStatus.UNKNOWN, Instant.now()));
                    }
                    // 全部实例都要健康才标记 UP：任一实例失败视为降级
                    return reactor.core.publisher.Flux.fromIterable(addresses)
                            .concatMap(address -> checkHealth(address))
                            .collectList()
                            .map(results -> new ServiceStatusResult(serviceName,
                                    results.stream().allMatch(Boolean::booleanValue)
                                            ? PlatformServiceStatus.UP
                                            : PlatformServiceStatus.DOWN,
                                    Instant.now()));
                })
                .switchIfEmpty(Mono.just(
                        new ServiceStatusResult(serviceName, PlatformServiceStatus.UNKNOWN, Instant.now())));
    }

    private Mono<Boolean> checkHealth(String address) {
        return webClientBuilder.build()
                .get()
                .uri(address + HEALTH_PATH)
                .retrieve()
                .toBodilessEntity()
                .timeout(TIMEOUT)
                .map(response -> response.getStatusCode().is2xxSuccessful())
                .onErrorResume(ignored -> Mono.just(Boolean.FALSE));
    }

    /**
     * 并行探测全部服务。
     */
    public Mono<List<ServiceStatusResult>> probeAll() {
        return Mono.zipDelayError(
                        SERVICE_NAMES.stream().map(this::probe).toList(),
                        results -> java.util.Arrays.stream(results)
                                .map(ServiceStatusResult.class::cast)
                                .toList())
                .defaultIfEmpty(List.of())
                .onErrorResume(error -> {
                    // 全部失败时仍返回每个服务的 UNKNOWN，不向客户端抛异常
                    log.warn("服务状态聚合失败", error);
                    Instant now = Instant.now();
                    return Mono.just(SERVICE_NAMES.stream()
                            .map(name -> new ServiceStatusResult(name, PlatformServiceStatus.UNKNOWN, now))
                            .toList());
                });
    }

    /**
     * 单个服务的探测结果。
     */
    public record ServiceStatusResult(String name, PlatformServiceStatus status, Instant checkedAt) {
    }
}
