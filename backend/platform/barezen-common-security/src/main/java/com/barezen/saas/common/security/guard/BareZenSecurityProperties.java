package com.barezen.saas.common.security.guard;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 安全配置属性。
 *
 * <p>{@code authentication.enabled=false} 仅限本地开发 profile；
 * 非 dev 环境缺少必填项时启动失败，由 {@link SecurityStartupGuard} 校验。</p>
 */
@ConfigurationProperties(prefix = "barezen.security")
public class BareZenSecurityProperties {

    /**
     * 是否启用认证。令牌校验在网关完成，false 仅允许出现在 dev。
     */
    private boolean authenticationEnabled = false;

    /**
     * 是否信任传入的 traceparent。只有内部可信代理链路才允许 true。
     */
    private boolean trustIncomingTraceParent = false;

    /**
     * CORS 允许来源，环境变量注入。禁止 * 与凭证同时使用。
     */
    private List<String> corsAllowedOrigins = new ArrayList<>();

    /**
     * 服务间内部令牌，非 dev 且启用认证时必填；所有后端服务共用同一值。
     */
    private String internalToken;

    public boolean isAuthenticationEnabled() {
        return authenticationEnabled;
    }

    public void setAuthenticationEnabled(boolean authenticationEnabled) {
        this.authenticationEnabled = authenticationEnabled;
    }

    public boolean isTrustIncomingTraceParent() {
        return trustIncomingTraceParent;
    }

    public void setTrustIncomingTraceParent(boolean trustIncomingTraceParent) {
        this.trustIncomingTraceParent = trustIncomingTraceParent;
    }

    public List<String> getCorsAllowedOrigins() {
        return corsAllowedOrigins;
    }

    public void setCorsAllowedOrigins(List<String> corsAllowedOrigins) {
        this.corsAllowedOrigins = corsAllowedOrigins;
    }

    public String getInternalToken() {
        return internalToken;
    }

    public void setInternalToken(String internalToken) {
        this.internalToken = internalToken;
    }
}
