package com.barezen.saas.usage;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Usage 服务启动入口。
 *
 * <p>本服务负责用量采集、去重、聚合与计费数据准备领域，拥有独立数据库与独立迁移目录。
 * 骨架阶段只提供服务自述与健康检查，不包含业务接口。</p>
 */
@SpringBootApplication
@EnableConfigurationProperties(BareZenSecurityProperties.class)
public class UsageServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(UsageServiceApplication.class, args);
    }
}
