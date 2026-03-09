package com.barezen.saas.identity;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import com.barezen.saas.identity.config.JwtProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Identity 服务启动入口。
 *
 * <p>本服务负责用户、角色与认证令牌，拥有独立数据库与独立迁移目录。
 * 开发环境的演示账号来自 {@code db/seed}，仅用于本地联调。</p>
 */
@SpringBootApplication
@EnableConfigurationProperties({BareZenSecurityProperties.class, JwtProperties.class})
public class IdentityServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(IdentityServiceApplication.class, args);
    }
}
