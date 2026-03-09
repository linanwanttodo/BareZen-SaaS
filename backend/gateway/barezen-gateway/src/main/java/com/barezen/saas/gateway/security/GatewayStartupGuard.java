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
    private final String apiBase;
    private final String docsUrl;

    public GatewayStartupGuard(Environment environment,
                               BareZenSecurityProperties securityProperties,
                               @Value("${barezen.platform.api-base}") String apiBase,
                               @Value("${barezen.platform.docs-url}") String docsUrl) {
        this.environment = environment;
        this.securityProperties = securityProperties;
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
            // 测试与本地默认运行不加载 profile 时不做生产校验
            return;
        }
        if (isDevProfile()) {
            if (!securityProperties.isAuthenticationEnabled()) {
                log.warn("网关认证已关闭，仅限本地开发环境使用");
            }
            return;
        }

        List<String> problems = new ArrayList<>();
        if (!securityProperties.isAuthenticationEnabled()) {
            problems.add("barezen.security.authentication-enabled 必须为 true");
        }
        if (securityProperties.getCorsAllowedOrigins().isEmpty()) {
            problems.add("barezen.security.cors.allowed-origins 不能为空");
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

    private boolean isDevProfile() {
        for (String profile : environment.getActiveProfiles()) {
            if (profile.toLowerCase(Locale.ROOT).equals("dev")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLocalAddress(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains("127.0.0.1") || lower.contains("localhost") || lower.contains("0.0.0.0");
    }
}