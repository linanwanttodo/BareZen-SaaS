package com.barezen.saas.common.web.security;

import java.util.UUID;

/**
 * 租户归属查询。
 *
 * <p>由各服务提供实现：租户服务直接查本地成员表，其他服务调用租户服务的内部接口。
 * 没有实现时租户级授权按拒绝处理，不做隐式放行。</p>
 */
public interface TenantMembershipResolver {

    /**
     * 用户是否属于该租户。
     */
    boolean isMember(UUID tenantId, UUID userId);
}