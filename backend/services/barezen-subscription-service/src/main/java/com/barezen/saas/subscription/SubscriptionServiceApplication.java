package com.barezen.saas.subscription;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import com.barezen.saas.subscription.client.CheckoutClientProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Subscription 服务启动入口。
 *
 * <p>本服务负责客户、结账会话与订阅生命周期领域，拥有独立数据库与独立迁移目录。
 * 业务接口只暴露在内网 /internal-api 下，不进入网关路由表。</p>
 */
@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties({BareZenSecurityProperties.class, CheckoutClientProperties.class})
public class SubscriptionServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(SubscriptionServiceApplication.class, args);
    }
}
