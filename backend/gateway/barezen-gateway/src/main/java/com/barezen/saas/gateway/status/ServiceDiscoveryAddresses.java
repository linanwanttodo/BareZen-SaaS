package com.barezen.saas.gateway.status;

import java.net.URI;
import java.util.List;
import java.util.Optional;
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

    /** 服务名到 Compose 服务名的映射，容器网络内通过服务名解析。 */
    private static final java.util.Map<String, String> COMPOSE_NAMES = java.util.Map.ofEntries(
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

    /** 容器内服务统一业务端口。 */
    private static final int SERVICE_PORT = 8080;

    private final DiscoveryClient discoveryClient;

    public ServiceDiscoveryAddresses(DiscoveryClient discoveryClient) {
        this.discoveryClient = discoveryClient;
    }

    /**
     * 解析服务地址；服务未注册时返回空 Mono，状态聚合记为 UNKNOWN。
     */
    public Mono<String> addressOf(String serviceName) {
        return Mono.fromCallable(() -> {
            List<ServiceInstance> instances = discoveryClient.getInstances(serviceName);
            if (instances == null || instances.isEmpty()) {
                return Optional.<String>empty();
            }
            ServiceInstance instance = instances.get(0);
            return Optional.of(instance.getUri().toString());
        }).flatMap(optional -> optional.map(Mono::just)
                .orElseGet(() -> composeFallback(serviceName)));
    }

    /**
     * 服务发现不可用时的容器网络回退，地址只在容器网络内有效。
     */
    private Mono<String> composeFallback(String serviceName) {
        String composeName = COMPOSE_NAMES.get(serviceName);
        if (composeName == null) {
            return Mono.empty();
        }
        return Mono.just(URI.create("http://" + composeName + ":" + SERVICE_PORT).toString());
    }
}
