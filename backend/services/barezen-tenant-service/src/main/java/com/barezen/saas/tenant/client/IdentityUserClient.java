package com.barezen.saas.tenant.client;

import java.util.UUID;

/**
 * Identity 服务的用户查询客户端。
 *
 * <p>租户服务按值引用 Identity 用户，不建立跨库外键；添加成员前必须确认用户真实存在。</p>
 */
public interface IdentityUserClient {

    /**
     * 判断用户是否存在且可用。依赖服务不可用时抛异常，不静默放行。
     */
    boolean exists(UUID userId);
}
