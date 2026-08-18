package com.barezen.saas.tenant.config;

import com.barezen.saas.common.web.security.TenantMembershipResolver;
import com.barezen.saas.tenant.tenant.TenantService;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 租户服务本地的成员关系实现。
 *
 * <p>租户服务自己持有成员表，直接查询本地库，不再回环调用自身接口。</p>
 */
@Configuration(proxyBeanMethods = false)
public class LocalTenantMembershipConfiguration {

    @Bean
    public TenantMembershipResolver localTenantMembershipResolver(TenantService tenantService) {
        return new TenantMembershipResolver() {
            @Override
            public boolean isMember(UUID tenantId, UUID userId) {
                return tenantService.isMember(tenantId, userId);
            }
        };
    }
}