package com.barezen.saas.common.web.autoconfigure;

import com.barezen.saas.common.web.error.GlobalExceptionHandler;
import com.barezen.saas.common.web.security.PermissionInterceptor;
import com.barezen.saas.common.web.security.PermissionInterceptorConfiguration;
import com.barezen.saas.common.web.security.TenantRequestBodyFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * 统一 Web 基础设施自动配置。
 *
 * <p>服务引入 barezen-common-web 后自动获得统一异常处理与权限点拦截器，
 * 不需要在各服务重复声明。</p>
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Import(PermissionInterceptorConfiguration.class)
public class BareZenWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler barezenGlobalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    public TenantRequestBodyFilter barezenTenantRequestBodyFilter() {
        return new TenantRequestBodyFilter();
    }

    @Bean
    @ConditionalOnMissingBean
    public PermissionInterceptor barezenPermissionInterceptor(
            @Value("${barezen.security.authentication-enabled:false}")
            boolean authenticationEnabled,
            @Value("${barezen.security.internal-token:}")
            String internalToken) {
        return new PermissionInterceptor(authenticationEnabled, internalToken);
    }
}
