package com.barezen.saas.gateway;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import com.barezen.saas.gateway.security.GatewayAuthProperties;
import com.barezen.saas.gateway.security.GatewayClientAddressProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * API 网关启动入口。
 *
 * <p>职责边界：显式路由、CORS、Trace 边界、令牌校验、请求日志和服务状态聚合。
 * 不包含任何业务逻辑，不做任意服务名动态代理。</p>
 */
@SpringBootApplication
@EnableConfigurationProperties({BareZenSecurityProperties.class, GatewayAuthProperties.class,
        GatewayClientAddressProperties.class})
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
