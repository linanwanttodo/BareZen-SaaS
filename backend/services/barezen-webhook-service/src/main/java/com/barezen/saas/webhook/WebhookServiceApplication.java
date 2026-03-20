package com.barezen.saas.webhook;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Webhook 服务启动入口。
 *
 * <p>本服务负责向第三方开发者投递事件，拥有独立数据库与独立迁移目录。
 * 服务拥有独立数据库与独立迁移目录，对外只暴露内部接口与健康检查。</p>
 */
@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(BareZenSecurityProperties.class)
public class WebhookServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(WebhookServiceApplication.class, args);
    }
}
