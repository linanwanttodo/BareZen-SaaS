package com.barezen.saas.catalog;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Catalog 服务启动入口。
 *
 * <p>本服务负责产品、套餐、价格与计费规则领域，拥有独立数据库与独立迁移目录。
 * 服务拥有独立数据库与独立迁移目录，对外只暴露内部接口与健康检查。</p>
 */
@SpringBootApplication
@EnableConfigurationProperties(BareZenSecurityProperties.class)
public class CatalogServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CatalogServiceApplication.class, args);
    }
}
