package com.barezen.saas.common.web.security;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 权限点拦截器。
 *
 * <p>校验网关写入的 {@code X-BareZen-Permissions} 是否覆盖接口声明的权限。
 * 伪造的同名头已被网关清理，认证关闭（dev）时跳过校验。</p>
 */
@Component
public class PermissionInterceptor implements HandlerInterceptor {

    public static final String PERMISSIONS_HEADER = "X-BareZen-Permissions";
    public static final String INTERNAL_TOKEN_HEADER = "X-BareZen-Internal-Token";

    private final boolean authenticationEnabled;
    private final String internalToken;

    public PermissionInterceptor(
            @Value("${barezen.security.authentication-enabled:false}")
            boolean authenticationEnabled,
            @Value("${barezen.security.internal-token:}")
            String internalToken) {
        this.authenticationEnabled = authenticationEnabled;
        this.internalToken = internalToken == null ? "" : internalToken.trim();
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        RequiresPermission required =
                handlerMethod.getMethodAnnotation(RequiresPermission.class);
        if (required == null) {
            return true;
        }
        if (!authenticationEnabled) {
            return true;
        }
        if (!internalToken.isEmpty()
                && internalToken.equals(request.getHeader(INTERNAL_TOKEN_HEADER))) {
            return true;
        }
        Set<String> granted = grantedPermissions(request);
        for (String permission : required.value()) {
            if (!granted.contains(permission.toUpperCase(Locale.ROOT))) {
                throw new BareZenException(CommonErrorCode.FORBIDDEN,
                        "没有执行该操作的权限",
                        java.util.Map.of("permission", permission));
            }
        }
        return true;
    }

    private static Set<String> grantedPermissions(HttpServletRequest request) {
        String header = request.getHeader(PERMISSIONS_HEADER);
        if (header == null || header.isBlank()) {
            return Set.of();
        }
        Set<String> granted = new HashSet<>();
        Arrays.stream(header.split(","))
                .map(String::trim)
                .filter(item -> !item.isEmpty())
                .forEach(item -> granted.add(item.toUpperCase(Locale.ROOT)));
        return granted;
    }
}
