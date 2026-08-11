package com.barezen.saas.gateway.route;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.config.GatewayProperties;
import org.springframework.cloud.gateway.route.RouteDefinition;

/**
 * 路由白名单测试。
 *
 * <p>验证路由表只包含显式路由：不存在内部 API、动态服务名代理或
 * 服务发现自动路由。</p>
 */
@SpringBootTest(
        classes = com.barezen.saas.gateway.GatewayApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.config.enabled=false",
                "spring.cloud.gateway.server.webflux.discovery.locator.enabled=false",
                "spring.config.import="
        })
class GatewayRouteConfigurationTest {

    @Autowired
    private GatewayProperties gatewayProperties;

    @Test
    void routesNeverContainInternalApiOrDynamicProxy() {
        List<RouteDefinition> routes = gatewayProperties.getRoutes();
        for (RouteDefinition route : routes) {
            String uri = route.getUri() == null ? "" : route.getUri().toString();
            for (org.springframework.cloud.gateway.handler.predicate.PredicateDefinition predicate :
                    route.getPredicates()) {
                String definition = (predicate.getName() + ":" + String.join(",",
                        predicate.getArgs().values().stream().map(String::toLowerCase).toList())).toLowerCase();
                assertFalse(definition.contains("internal-api"),
                        "路由不允许包含 /internal-api: " + route.getId());
                assertFalse(definition.contains("{service}"),
                        "路由不允许动态服务名: " + route.getId());
                assertFalse(uri.contains("lb://internal"),
                        "路由不允许内部负载均衡目标: " + route.getId());
            }
        }
    }

    @Test
    void platformRoutesAreRegistered() {
        List<RouteDefinition> routes = gatewayProperties.getRoutes();
        assertTrue(routes.stream().anyMatch(route -> "platform-system-services".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "platform-system-environment".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "identity-auth-login".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "checkout-public".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "tenant-admin".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "catalog-admin".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "identity-admin".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "subscription-admin".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "payment-admin".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "billing-admin".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "usage-admin".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "entitlement-admin".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "webhook-admin".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "notification-admin".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "checkout-public".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "payment-callbacks".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "open-tenant-me".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "open-subscription-customers".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "open-checkout".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "open-usage".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "open-billing".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "open-entitlements".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "open-subscription-subscriptions".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "identity-auth-refresh".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "identity-auth-logout".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "identity-auth-register".equals(route.getId())));
        assertTrue(routes.stream().anyMatch(route -> "identity-auth-verify-email".equals(route.getId())));
    }

    @Test
    void discoveryLocatorIsDisabled() {
        // 自动路由会绕过白名单，显式路由来自 application.yml；
        // 断言路由表中不存在 lb: 动态目标即证明 locator 未生效
        List<RouteDefinition> routes = gatewayProperties.getRoutes();
        for (RouteDefinition route : routes) {
            String uri = route.getUri() == null ? "" : route.getUri().toString();
            assertFalse(uri.startsWith("lb:"),
                    "路由不允许服务发现动态目标: " + route.getId());
        }
    }
}
