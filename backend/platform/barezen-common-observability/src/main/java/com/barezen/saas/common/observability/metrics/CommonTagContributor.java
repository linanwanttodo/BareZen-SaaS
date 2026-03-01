package com.barezen.saas.common.observability.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Tags;
import java.util.List;
import org.springframework.boot.micrometer.metrics.autoconfigure.MeterRegistryCustomizer;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 通用指标标签。
 *
 * <p>为所有指标统一附加 service 和 environment 标签，application 与 instance
 * 由 Spring Boot 默认提供。禁止把租户 ID、用户 ID、邮箱、支付单号等
 * 高基数或敏感值作为标签。</p>
 */
@Component
public class CommonTagContributor {

    private final String service;
    private final String environment;

    public CommonTagContributor(Environment environment) {
        this.service = environment.getProperty("spring.application.name", "unknown");
        String[] profiles = environment.getActiveProfiles();
        this.environment = profiles.length > 0 ? profiles[0] : "default";
    }

    /**
     * 输出统一标签列表，服务实现可引用。
     */
    public List<Tag> tags() {
        return Tags.of("service", service, "environment", environment).stream().toList();
    }

    /**
     * 注册通用标签定制器。
     */
    public MeterRegistryCustomizer<MeterRegistry> commonTags() {
        return registry -> registry.config().commonTags(
                "service", service,
                "environment", environment);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void logStartup() {
        // 启动时记录服务名与环境，便于在日志中核对标签是否生效
        org.slf4j.LoggerFactory.getLogger(CommonTagContributor.class)
                .info("指标标签已就绪: service={}, environment={}", service, environment);
    }
}
