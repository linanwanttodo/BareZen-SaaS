package com.barezen.saas.gateway.security;

import com.barezen.saas.common.security.guard.BareZenSecurityProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 网关生产环境启动校验。
 *
 * <p>网关运行在 reactive 栈，公共安全模块的 servlet 启动守卫不会生效，
 * 因此这里独立校验认证开关、CORS 与对外地址，缺少配置直接失败。</p>
 */
@Component
public class GatewayStartupGuard implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(GatewayStartupGuard.class);

    private final Environment environment;
    private final BareZenSecurityProperties securityProperties;
    private final GatewayJwtVerifier jwtVerifier;
    private final String apiBase;
    private final String docsUrl;

    public GatewayStartupGuard(Environment environment,
                               BareZenSecurityProperties securityProperties,
                               GatewayJwtVerifier jwtVerifier,
                               @Value("${barezen.platform.api-base}") String apiBase,
                               @Value("${barezen.platform.docs-url}") String docsUrl) {
        this.environment = environment;
        this.securityProperties = securityProperties;
        this.jwtVerifier = jwtVerifier;
        this.apiBase = apiBase;
        this.docsUrl = docsUrl;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        check();
    }

    void check() {
        String[] profiles = environment.getActiveProfiles();
        if (profiles.length == 0) {
            // 测试与本地默认运行不加载 profile：api-base 仍是回环地址时视为
            // 本地运行，跳过生产校验；api-base 指向外部地址说明是真实部署
            // 却忘了设置 profile，必须按生产校验失败，不能静默
            if (!isLocalAddress(apiBase) && securityProperties.isAuthenticationEnabled()) {
                checkProduction();
            }
            return;
        }
        if (isDevProfile()) {
            if (!securityProperties.isAuthenticationEnabled()) {
                log.warn("网关认证已关闭，仅限本地开发环境使用");
            }
            return;
        }

        checkProduction();
    }

    private void checkProduction() {
        List<String> problems = new ArrayList<>();
        if (!securityProperties.isAuthenticationEnabled()) {
            problems.add("barezen.security.authentication-enabled 必须为 true");
        }
        if (securityProperties.getInternalToken() == null
                || securityProperties.getInternalToken().isBlank()) {
            problems.add("barezen.security.internal-token 必须配置，否则内部服务调用会被拒绝");
        }
        if (securityProperties.getCorsAllowedOrigins().isEmpty()) {
            problems.add("barezen.security.cors.allowed-origins 不能为空");
        }
        if (securityProperties.getCorsAllowedOrigins().stream()
                .anyMatch(origin -> origin == null || origin.isBlank() || "*".equals(origin.trim()))) {
            problems.add("barezen.security.cors.allowed-origins 不允许通配符，需列出具体来源");
        }
        if (!jwtVerifier.isConfigured()) {
            problems.add("barezen.gateway.auth.jwt-secret 必须配置且不少于32字节");
        }
        if (isLocalAddress(apiBase)) {
            problems.add("barezen.platform.api-base 不能使用本机回环地址");
        }
        if (isLocalAddress(docsUrl)) {
            problems.add("barezen.platform.docs-url 不能使用本机回环地址");
        }
        if (!problems.isEmpty()) {
            String message = "网关生产环境配置不完整: " + String.join("; ", problems);
            log.error(message);
            throw new IllegalStateException(message);
        }
    }

    /**
     * 只有 dev 是唯一激活的 profile 时才视为开发环境。
     * 同时激活 prod 与 dev 时按生产校验，避免 dev 覆盖生产开关。
     */
    private boolean isDevProfile() {
        String[] profiles = environment.getActiveProfiles();
        return profiles.length == 1 && profiles[0].toLowerCase(Locale.ROOT).equals("dev");
    }

    private static boolean isLocalAddress(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains("127.0.0.1") || lower.contains("localhost") || lower.contains("0.0.0.0");
    }
}