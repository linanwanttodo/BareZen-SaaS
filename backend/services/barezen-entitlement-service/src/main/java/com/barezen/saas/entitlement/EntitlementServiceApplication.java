package com.barezen.saas.entitlement;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Entitlement 服务启动入口。
 *
 * <p>本服务负责权益、配额与功能开关领域，拥有独立数据库与独立迁移目录。
 * 骨架阶段只提供服务自述与健康检查，不包含业务接口。</p>
 */
@SpringBootApplication
@EnableConfigurationProperties(BareZenSecurityProperties.class)
public class EntitlementServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(EntitlementServiceApplication.class, args);
    }
}
