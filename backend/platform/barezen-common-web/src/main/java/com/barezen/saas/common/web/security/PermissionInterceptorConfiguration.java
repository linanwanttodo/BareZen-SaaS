package com.barezen.saas.common.web.security;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 权限点拦截器注册。
 *
 * <p>独立配置类而不是自动配置里的 Bean：{@code WebMvcConfigurer} 类型上使用
 * {@code @ConditionalOnMissingBean} 会与 Spring MVC 自身的配置互相判定，
 * 导致拦截器未注册。</p>
 */
@Configuration(proxyBeanMethods = false)
public class PermissionInterceptorConfiguration implements WebMvcConfigurer {

    private final PermissionInterceptor permissionInterceptor;

    public PermissionInterceptorConfiguration(PermissionInterceptor permissionInterceptor) {
        this.permissionInterceptor = permissionInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(permissionInterceptor);
    }
}
