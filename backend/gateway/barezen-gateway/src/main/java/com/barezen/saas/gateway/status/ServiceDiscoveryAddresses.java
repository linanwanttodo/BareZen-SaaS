package com.barezen.saas.gateway.status;

import java.net.URI;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/**
 * 服务发现地址解析。
 *
 * <p>只向内部调用暴露服务地址；任何对外响应都不得携带
 * 从这里取到的 IP、端口或实例信息。</p>
 */
@Service
public class ServiceDiscoveryAddresses {

    private static final Logger log = LoggerFactory.getLogger(ServiceDiscoveryAddresses.class);

    /** 服务名到 Compose 服务名的映射，容器网络内通过服务名解析。 */
    private static final java.util.Map<String, String> COMPOSE_NAMES = java.util.Map.ofEntries(
            java.util.Map.entry("barezen-gateway", "gateway"),
            java.util.Map.entry("barezen-identity-service", "identity-service"),
            java.util.Map.entry("barezen-tenant-service", "tenant-service"),
            java.util.Map.entry("barezen-catalog-service", "catalog-service"),
            java.util.Map.entry("barezen-subscription-service", "subscription-service"),
            java.util.Map.entry("barezen-payment-service", "payment-service"),
            java.util.Map.entry("barezen-billing-service", "billing-service"),
            java.util.Map.entry("barezen-usage-service", "usage-service"),
            java.util.Map.entry("barezen-entitlement-service", "entitlement-service"),
            java.util.Map.entry("barezen-webhook-service", "webhook-service"),
            java.util.Map.entry("barezen-notification-service", "notification-service"));

    /** 容器内服务统一管理端口，健康检查只在该端口暴露。 */
    private static final int MANAGEMENT_PORT = 19090;

    private final DiscoveryClient discoveryClient;

    public ServiceDiscoveryAddresses(DiscoveryClient discoveryClient) {
        this.discoveryClient = discoveryClient;
    }

    /**
     * 解析服务地址；服务未注册时返回空 Mono，状态聚合记为 UNKNOWN。
     */
    public Mono<String> addressOf(String serviceName) {
        return addressesOf(serviceName).flatMap(list -> list.isEmpty()
                ? Mono.empty() : Mono.just(list.get(0)));
    }

    /**
     * 解析服务的全部实例管理地址：聚合健康时任一实例失败即标记降级。
     */
    public Mono<List<String>> addressesOf(String serviceName) {
        return Mono.fromCallable(() -> {
            List<ServiceInstance> instances = discoveryClient.getInstances(serviceName);
            if (instances == null || instances.isEmpty()) {
                return Optional.<List<String>>empty();
            }
            return Optional.of(instances.stream()
                    .map(instance -> URI.create(
                            "http://" + instance.getHost() + ":" + MANAGEMENT_PORT).toString())
                    .toList());
        }).flatMap(optional -> optional.map(Mono::just)
                .orElseGet(() -> composeFallback(serviceName).map(List::of)))
                .onErrorResume(error -> {
                    // 注册中心暂时不可用时退回容器服务名，避免整次聚合失败
                    log.warn("读取服务实例失败，改用容器网络地址: {}", serviceName, error);
                    return composeFallback(serviceName).map(List::of);
                });
    }

    /**
     * 服务发现不可用时的容器网络回退，地址只在容器网络内有效。
     */
    private Mono<String> composeFallback(String serviceName) {
        String composeName = COMPOSE_NAMES.get(serviceName);
        if (composeName == null) {
            return Mono.empty();
        }
        return Mono.just(URI.create("http://" + composeName + ":" + MANAGEMENT_PORT).toString());
    }
}
