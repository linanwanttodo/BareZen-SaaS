package com.barezen.saas.common.web.security;

import org.springframework.beans.factory.ObjectProvider;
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
    private final ObjectProvider<TenantAuthorizationInterceptor> tenantInterceptor;

    public PermissionInterceptorConfiguration(
            PermissionInterceptor permissionInterceptor,
            ObjectProvider<TenantAuthorizationInterceptor> tenantInterceptor) {
        this.permissionInterceptor = permissionInterceptor;
        this.tenantInterceptor = tenantInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(permissionInterceptor);
        // 租户级授权只在显式开启的服务注册，顺序放在权限点之后
        TenantAuthorizationInterceptor tenant = tenantInterceptor.getIfAvailable();
        if (tenant != null) {
            registry.addInterceptor(tenant);
        }
    }
}
