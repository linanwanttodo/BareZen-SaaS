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
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 权限点拦截器。
 *
 * <p>校验网关写入的 {@code X-BareZen-Permissions} 是否覆盖接口声明的权限。
 * 伪造的同名头已被网关清理，认证关闭（dev）时跳过校验。</p>
 *
 * <p>{@code /internal-api/**} 下的接口不默认放行：未声明权限点的接口必须
 * 显式标注 {@link PermittedInternal}，否则拒绝。网关与内部服务调用方会携带
 * {@link #INTERNAL_TOKEN_HEADER}，因此本规则只影响容器网络内无凭据的调用。</p>
 */
@Component
public class PermissionInterceptor implements HandlerInterceptor {

    public static final String PERMISSIONS_HEADER = "X-BareZen-Permissions";
    public static final String INTERNAL_TOKEN_HEADER = "X-BareZen-Internal-Token";
    public static final String INTERNAL_PATH_PREFIX = "/internal-api/";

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
        if (!authenticationEnabled) {
            return true;
        }
        if (!internalToken.isEmpty()
                && internalToken.equals(request.getHeader(INTERNAL_TOKEN_HEADER))) {
            return true;
        }
        RequiresPermission required =
                handlerMethod.getMethodAnnotation(RequiresPermission.class);
        if (required == null) {
            // 内部接口不允许隐式放行，未声明权限点即视为越权
            if (isInternalPath(request) && !isPermittedInternal(handlerMethod)) {
                throw new BareZenException(CommonErrorCode.FORBIDDEN,
                        "内部接口未声明访问权限", java.util.Map.of());
            }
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

    private static boolean isInternalPath(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null || path.isEmpty()) {
            path = request.getRequestURI();
        }
        return path != null && path.startsWith(INTERNAL_PATH_PREFIX);
    }

    private static boolean isPermittedInternal(HandlerMethod handlerMethod) {
        return handlerMethod.getMethodAnnotation(PermittedInternal.class) != null
                || AnnotatedElementUtils.hasAnnotation(
                        handlerMethod.getBeanType(), PermittedInternal.class);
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
