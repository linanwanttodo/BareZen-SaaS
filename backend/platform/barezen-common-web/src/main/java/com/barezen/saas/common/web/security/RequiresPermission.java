package com.barezen.saas.common.web.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明访问该接口所需的权限点。
 *
 * <p>网关校验令牌后把权限集合写入 {@code X-BareZen-Permissions} 头，
 * 拦截器按本注解校验。dev 环境且认证关闭时跳过校验。</p>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPermission {

    /**
     * 所需权限编码，全部满足才放行。
     */
    String[] value();
}
