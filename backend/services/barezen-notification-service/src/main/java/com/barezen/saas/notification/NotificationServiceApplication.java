package com.barezen.saas.notification;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Notification 服务启动入口。
 *
 * <p>本服务负责邮件通知、站内通知与模板管理领域，拥有独立数据库与独立迁移目录。
 * 本轮接入 RabbitMQ 连接与拓扑验证，是消息消费端的骨架验证服务。</p>
 */
@SpringBootApplication
@EnableConfigurationProperties(BareZenSecurityProperties.class)
public class NotificationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }
}
