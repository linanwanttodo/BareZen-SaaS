package com.barezen.saas.common.web.autoconfigure;

import com.barezen.saas.common.web.error.GlobalExceptionHandler;
import com.barezen.saas.common.web.security.PermissionInterceptor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 统一 Web 基础设施自动配置。
 *
 * <p>服务引入 barezen-common-web 后自动获得统一异常处理与权限点拦截器，
 * 不需要在各服务重复声明。</p>
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class BareZenWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler barezenGlobalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    public PermissionInterceptor barezenPermissionInterceptor() {
        return new PermissionInterceptor(false);
    }

    @Bean
    @ConditionalOnMissingBean
    public WebMvcConfigurer barezenPermissionInterceptorConfigurer(
            PermissionInterceptor permissionInterceptor) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(permissionInterceptor);
            }
        };
    }
}
