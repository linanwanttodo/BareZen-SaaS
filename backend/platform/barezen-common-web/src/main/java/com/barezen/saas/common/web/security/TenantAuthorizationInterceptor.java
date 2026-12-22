package com.barezen.saas.common.web.security;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.UriTemplate;

/**
 * 租户级授权拦截器。
 *
 * <p>平台管理员角色（全局角色 ADMIN / PLATFORM_ADMIN）可以访问任意租户；
 * 租户成员角色 OWNER / ADMIN 只在租户服务内部用于成员管理，不等同于全局 ADMIN，
 * 也不赋予跨租户访问权。其他调用者只能访问自己所属的租户。租户标识按优先级取自
 * 查询参数 {@code tenantId}、请求体中的 {@code tenantId} 字段与路径变量
 * {@code id}（仅租户服务自身路径）。</p>
 *
 * <p>租户归属由调用方通过 {@link TenantMembershipResolver} 提供：实现方可以调用
 * 租户服务的成员接口，也可以在本地库直接查询。没有实现方时按禁用处理，
 * 不做隐式放行。</p>
 */
public class TenantAuthorizationInterceptor implements HandlerInterceptor {

    private static final Logger log =
            LoggerFactory.getLogger(TenantAuthorizationInterceptor.class);
    private static final Set<String> ADMIN_ROLES = Set.of("ADMIN", "PLATFORM_ADMIN");

    private final boolean authenticationEnabled;
    private final TenantMembershipResolver membershipResolver;

    public TenantAuthorizationInterceptor(
            @Value("${barezen.security.authentication-enabled:false}")
            boolean authenticationEnabled,
            TenantMembershipResolver membershipResolver) {
        this.authenticationEnabled = authenticationEnabled;
        this.membershipResolver = membershipResolver;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) {
        if (!(handler instanceof HandlerMethod) || !authenticationEnabled) {
            return true;
        }
        String userId = request.getHeader("X-BareZen-User-Id");
        if (userId == null || userId.isBlank()) {
            // 未携带调用者身份的内部调用由权限点拦截器负责，这里不额外拦截
            return true;
        }
        if (hasAdminRole(request)) {
            return true;
        }
        UUID tenantId = resolveTenantId(request);
        if (tenantId == null) {
            // 与租户无关的接口不参与租户校验
            return true;
        }
        UUID requiredUserId = parseUserId(userId);
        if (!membershipResolver.isMember(tenantId, requiredUserId)) {
            log.info("拒绝跨租户访问: userId={}, tenantId={}, path={}",
                    requiredUserId, tenantId, request.getRequestURI());
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "资源不存在", Map.of("tenantId", "该租户下资源不存在"));
        }
        return true;
    }

    private static boolean hasAdminRole(HttpServletRequest request) {
        String roles = request.getHeader("X-BareZen-Roles");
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

    /**
     * 按查询参数、租户路径变量与 JSON 请求体 tenantId 解析目标租户；
     * 同时出现且不一致时按 400 拒绝。
     *
     * <p>路径匹配任意服务下的 {@code /tenants/{id}} 段，例如
     * {@code /internal-api/v1/billing/tenants/{id}/stats}。</p>
     */
    private static UUID resolveTenantId(HttpServletRequest request) {
        String queryTenant = request.getParameter("tenantId");
        UUID fromQuery = queryTenant == null || queryTenant.isBlank()
                ? null : parseTenantId(queryTenant);
        UUID fromPath = tenantFromPath(request.getRequestURI());
        Object bodyAttribute = request.getAttribute(
                TenantRequestBodyFilter.BODY_TENANT_ATTRIBUTE);
        UUID fromBody = bodyAttribute instanceof String bodyTenant && !bodyTenant.isBlank()
                ? parseTenantId(bodyTenant) : null;
        UUID resolved = null;
        for (UUID candidate : new UUID[] {fromQuery, fromPath, fromBody}) {
            if (candidate == null) {
                continue;
            }
            if (resolved != null && !resolved.equals(candidate)) {
                throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                        "请求参数不合法", Map.of("tenantId", "路径、查询参数与请求体的租户不一致"));
            }
            resolved = candidate;
        }
        return resolved;
    }

    private static UUID tenantFromPath(String path) {
        if (path == null) {
            return null;
        }
        String marker = "/tenants/";
        int index = path.indexOf(marker);
        while (index >= 0) {
            String remainder = path.substring(index + marker.length());
            int slash = remainder.indexOf('/');
            String candidate = slash >= 0 ? remainder.substring(0, slash) : remainder;
            UUID tenantId = parseTenantIdOrNull(candidate);
            if (tenantId != null) {
                return tenantId;
            }
            index = path.indexOf(marker, index + 1);
        }
        return null;
    }

    private static UUID parseTenantId(String raw) {
        UUID tenantId = parseTenantIdOrNull(raw);
        if (tenantId == null) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("tenantId", "租户 ID 格式不正确"));
        }
        return tenantId;
    }

    private static UUID parseTenantIdOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException exception) {
            return null;
        }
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