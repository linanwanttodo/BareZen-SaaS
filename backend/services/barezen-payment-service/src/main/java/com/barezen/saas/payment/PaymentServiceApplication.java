package com.barezen.saas.payment;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Payment 服务启动入口。
 *
 * <p>本服务负责支付、退款与支付渠道适配领域，拥有独立数据库与独立迁移目录。
 * 服务拥有独立数据库与独立迁移目录，对外只暴露内部接口与健康检查。</p>
 */
@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(BareZenSecurityProperties.class)
public class PaymentServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentServiceApplication.class, args);
    }
}
