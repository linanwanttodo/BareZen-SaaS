package com.barezen.saas.common.observability.autoconfigure;

import com.barezen.saas.common.observability.metrics.CommonTagContributor;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.micrometer.metrics.autoconfigure.MeterRegistryCustomizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 可观测性自动配置。
 *
 * <p>提供通用指标标签；日志脱敏通过 Logback 转换器在
 * logback-spring.xml 中显式引用，不在代码中全局替换。</p>
 */
@AutoConfiguration
@ConditionalOnClass(MeterRegistry.class)
public class BareZenObservabilityAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(CommonTagContributor.class)
    public CommonTagContributor commonTagContributor(
            org.springframework.core.env.Environment environment) {
        return new CommonTagContributor(environment);
    }

    @Bean
    @ConditionalOnMissingBean(name = "barezenCommonTags")
    public MeterRegistryCustomizer<MeterRegistry> barezenCommonTags(
            CommonTagContributor contributor) {
        return contributor.commonTags();
    }
}
