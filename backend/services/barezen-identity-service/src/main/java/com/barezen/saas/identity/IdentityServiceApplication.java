package com.barezen.saas.identity;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Identity 服务启动入口。
 *
 * <p>本服务只负责 Identity 领域，拥有独立数据库与独立迁移目录。
 * 骨架阶段只提供服务自述与健康检查，不包含业务接口。</p>
 */
@SpringBootApplication
@EnableConfigurationProperties(BareZenSecurityProperties.class)
public class IdentityServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(IdentityServiceApplication.class, args);
    }
}
