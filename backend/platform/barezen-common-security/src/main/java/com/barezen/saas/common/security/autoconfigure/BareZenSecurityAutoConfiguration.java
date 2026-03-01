package com.barezen.saas.common.security.autoconfigure;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import com.barezen.saas.common.security.guard.SecurityStartupGuard;
import com.barezen.saas.common.security.trace.TraceContextFilter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 安全基础自动配置。
 *
 * <p>登记安全属性、启动守卫和 Trace 过滤器。过滤器顺序靠前，
 * 保证日志和错误响应尽早带上 traceId。</p>
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(BareZenSecurityProperties.class)
public class BareZenSecurityAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public TraceContextFilter traceContextFilter(BareZenSecurityProperties properties) {
        return new TraceContextFilter(properties.isTrustIncomingTraceParent());
    }

    @Bean
    @ConditionalOnMissingBean
    public SecurityStartupGuard securityStartupGuard(BareZenSecurityProperties properties,
                                                     org.springframework.core.env.Environment environment) {
        return new SecurityStartupGuard(properties, environment);
    }
}
