package com.barezen.saas.common.web.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * 租户级授权自动配置。
 *
 * <p>只有显式开启 {@code barezen.tenant-scope.enforcement-enabled=true} 的服务才会
 * 注册成员校验客户端与拦截器；未开启时行为与之前一致，避免误伤未改造的服务。</p>
 */
@AutoConfiguration
@ConditionalOnProperty(name = "barezen.tenant-scope.enforcement-enabled",
        havingValue = "true")
public class TenantScopeAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public TenantMembershipResolver tenantMembershipResolver(
            @Value("${barezen.clients.tenant.base-url:http://127.0.0.1:8082}")
            String baseUrl,
            @Value("${barezen.security.internal-token:}") String internalToken) {
        return new TenantMembershipHttpClient(baseUrl, internalToken);
    }

    @Bean
    @ConditionalOnMissingBean
    public ResourceTenantGuard resourceTenantGuard(TenantMembershipResolver resolver) {
        return new ResourceTenantGuard(resolver);
    }

    @Bean
    @ConditionalOnMissingBean
    public TenantAuthorizationInterceptor tenantAuthorizationInterceptor(
            @Value("${barezen.security.authentication-enabled:false}")
            boolean authenticationEnabled,
            TenantMembershipResolver resolver) {
        return new TenantAuthorizationInterceptor(authenticationEnabled, resolver);
    }
}