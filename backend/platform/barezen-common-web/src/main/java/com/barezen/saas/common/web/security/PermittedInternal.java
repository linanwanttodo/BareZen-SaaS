package com.barezen.saas.common.web.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 显式声明该接口允许在无权限点的情况下经内部网络访问。
 *
 * <p>{@code /internal-api/**} 下的接口不依赖权限点时必须有本注解，
 * 否则按默认拒绝处理，避免新增接口被静默放行。</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface PermittedInternal {
}
