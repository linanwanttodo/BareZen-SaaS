package com.barezen.saas.notification;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Notification 服务启动入口。
 *
 * <p>本服务负责邮件通知、站内通知与模板管理领域，拥有独立数据库与独立迁移目录。
 * 服务拥有独立数据库与独立迁移目录，对外只暴露内部接口与健康检查。</p>
 */
@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(BareZenSecurityProperties.class)
public class NotificationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }
}
