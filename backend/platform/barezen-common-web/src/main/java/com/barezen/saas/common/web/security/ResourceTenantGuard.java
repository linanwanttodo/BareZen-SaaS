package com.barezen.saas.common.web.security;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 按资源归属做租户校验。
 *
 * <p>参数级拦截器无法覆盖「按资源 ID 查询」的接口：资源加载后必须再比对
 * 资源所属租户与调用者身份。管理员与不带调用者头的内部调用放行；
 * 非成员返回 404，不透露资源是否存在。</p>
 */
public class ResourceTenantGuard {

    private static final Set<String> ADMIN_ROLES = Set.of("ADMIN", "PLATFORM_ADMIN");

    private final TenantMembershipResolver resolver;

    public ResourceTenantGuard(TenantMembershipResolver resolver) {
        this.resolver = resolver;
    }

    public void requireAccess(UUID tenantId) {
        if (tenantId == null || hasAccess(tenantId)) {
            return;
        }
        throw new BareZenException(CommonErrorCode.NOT_FOUND,
                "资源不存在", Map.of("tenantId", "该租户下资源不存在"));
    }

    /**
     * 当前调用者是否可访问该租户资源；列表过滤等场景使用，不抛异常。
     */
    public boolean hasAccess(UUID tenantId) {
        if (tenantId == null) {
            return true;
        }
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            // 定时任务等无请求上下文的调用不受限
            return true;
        }
        HttpServletRequest request = attributes.getRequest();
        String userId = request.getHeader("X-BareZen-User-Id");
        if (userId == null || userId.isBlank()) {
            // 内部服务调用不带调用者身份，由权限点与内部令牌约束
            return true;
        }
        if (hasAdminRole(request.getHeader("X-BareZen-Roles"))) {
            return true;
        }
        return resolver.isMember(tenantId, parseUserId(userId));
    }

    private static boolean hasAdminRole(String roles) {
        if (roles == null || roles.isBlank()) {
            return false;
        }
        for (String role : roles.split(",")) {
            if (ADMIN_ROLES.contains(role.trim().toUpperCase(java.util.Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static UUID parseUserId(String raw) {
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException exception) {
            throw new BareZenException(CommonErrorCode.UNAUTHORIZED,
                    "未认证或认证已失效", Map.of("userId", "缺少有效的调用者身份"));
        }
    }
}
