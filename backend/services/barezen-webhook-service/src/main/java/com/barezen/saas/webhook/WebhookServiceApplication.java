package com.barezen.saas.webhook;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Webhook 服务启动入口。
 *
 * <p>本服务负责向第三方开发者投递事件，拥有独立数据库与独立迁移目录。
 * 骨架阶段只提供服务自述与健康检查，不包含投递接口。</p>
 */
@SpringBootApplication
@EnableConfigurationProperties(BareZenSecurityProperties.class)
public class WebhookServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(WebhookServiceApplication.class, args);
    }
}
