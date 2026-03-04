package com.barezen.saas.subscription;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Subscription 服务启动入口。
 *
 * <p>本服务负责客户、结账会话与订阅生命周期领域，拥有独立数据库与独立迁移目录。
 * 骨架阶段只提供服务自述与健康检查，不包含业务接口。</p>
 */
@SpringBootApplication
@EnableConfigurationProperties(BareZenSecurityProperties.class)
public class SubscriptionServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(SubscriptionServiceApplication.class, args);
    }
}
