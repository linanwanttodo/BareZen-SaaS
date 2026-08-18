package com.barezen.saas.gateway.platform;

import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.contracts.api.platform.PlatformEnvironmentResponse;
import com.barezen.saas.contracts.api.platform.PlatformServiceStatus;
import com.barezen.saas.contracts.api.platform.QueueDepthItem;
import com.barezen.saas.contracts.api.platform.QueueDepthResponse;
import com.barezen.saas.contracts.api.platform.ServiceStatusItem;
import com.barezen.saas.contracts.api.platform.ServiceStatusResponse;
import com.barezen.saas.gateway.platform.QueueDepthProbe;
import com.barezen.saas.gateway.status.ServiceStatusProbe;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/**
 * 平台状态与环境信息。
 *
 * <p>服务状态聚合只在 dev 环境或携带管理员角色时可用；非 dev 默认拒绝，不降级开放。
 * 响应只包含服务名、三态状态和检查时间。</p>
 */
@RestController
@RequestMapping("/platform-api/v1/system")
public class SystemController {

    private static final String DEV_PROFILE = "dev";
    private static final String PLATFORM_ADMIN_ROLE = "PLATFORM_ADMIN";
    private static final String VIEW_SERVICES_PERMISSION = "PLATFORM.SYSTEM.READ";

    private final ServiceStatusProbe statusProbe;
    private final QueueDepthProbe queueDepthProbe;
    private final Environment environment;
    private final String apiBase;
    private final String docsUrl;
    private final boolean authenticationEnabled;

    public SystemController(ServiceStatusProbe statusProbe,
                            QueueDepthProbe queueDepthProbe,
                            Environment environment,
                            @Value("${barezen.platform.api-base:http://127.0.0.1:8080}") String apiBase,
                            @Value("${barezen.platform.docs-url:http://127.0.0.1:5176}") String docsUrl,
                            @Value("${barezen.security.authentication-enabled:false}") boolean authenticationEnabled) {
        this.statusProbe = statusProbe;
        this.queueDepthProbe = queueDepthProbe;
        this.environment = environment;
        this.apiBase = apiBase;
        this.docsUrl = docsUrl;
        this.authenticationEnabled = authenticationEnabled;
    }

    /**
     * 服务状态聚合。
     */
    @GetMapping("/services")
    public Mono<ResponseEntity<ApiResponse<ServiceStatusResponse>>> services(
            @RequestHeader(value = "X-BareZen-Roles", required = false) String roles,
            @RequestHeader(value = "X-BareZen-Permissions", required = false) String permissions) {
        return allowedToViewServices(roles, permissions)
                .flatMap(allowed -> {
                    if (!allowed) {
                        return Mono.just(ResponseEntity.status(403)
                                .<ApiResponse<ServiceStatusResponse>>body(failure("COMMON_FORBIDDEN",
                                        "需要平台管理员权限")));
                    }
                    return statusProbe.probeAll()
                            .map(results -> ResponseEntity.ok(ApiResponse.ok(toResponse(results))));
                });
    }

    private static <T> ApiResponse<T> failure(String code, String message) {
        com.barezen.saas.common.web.api.ApiError error =
                new com.barezen.saas.common.web.api.ApiError(code, message, null, Instant.now(), java.util.Map.of());
        return new ApiResponse<>(null, error);
    }

    /**
     * 队列深度聚合：只返回队列名、消息数、消费者数与死信标记。
     */
    @GetMapping("/queues")
    public Mono<ResponseEntity<ApiResponse<QueueDepthResponse>>> queues(
            @RequestHeader(value = "X-BareZen-Roles", required = false) String roles,
            @RequestHeader(value = "X-BareZen-Permissions", required = false) String permissions) {
        return allowedToViewServices(roles, permissions)
                .flatMap(allowed -> {
                    if (!allowed) {
                        return Mono.just(ResponseEntity.status(403)
                                .<ApiResponse<QueueDepthResponse>>body(failure("COMMON_FORBIDDEN",
                                        "需要平台管理员权限")));
                    }
                    return queueDepthProbe.probe()
                            .map(snapshot -> ResponseEntity.ok(ApiResponse.ok(
                                    new QueueDepthResponse(snapshot.queues(),
                                            snapshot.checkedAt(), snapshot.available()))));
                });
    }

    /**
     * 平台环境与入口地址。
     */
    @GetMapping("/environment")
    public Mono<ResponseEntity<ApiResponse<PlatformEnvironmentResponse>>> environment() {
        String profile = activeProfile();
        return Mono.just(ResponseEntity.ok(ApiResponse.ok(
                new PlatformEnvironmentResponse(profile, apiBase, docsUrl))));
    }

    /**
     * dev 环境开放；非 dev 需要 PLATFORM_ADMIN 角色且持有平台状态查看权限。
     */
    private Mono<Boolean> allowedToViewServices(String roles, String permissions) {
        if (isDevProfile()) {
            return Mono.just(true);
        }
        if (!authenticationEnabled || roles == null || roles.isBlank()) {
            return Mono.just(false);
        }
        boolean admin = List.of(roles.split(",")).stream()
                .map(String::trim)
                .anyMatch(PLATFORM_ADMIN_ROLE::equalsIgnoreCase);
        if (!admin) {
            return Mono.just(false);
        }
        boolean permitted = permissions != null && !permissions.isBlank()
                && List.of(permissions.split(",")).stream()
                        .map(String::trim)
                        .anyMatch(VIEW_SERVICES_PERMISSION::equalsIgnoreCase);
        return Mono.just(permitted);
    }

    /**
     * 只有全部激活 profile 都是 dev 才算开发环境；prod,dev 同时激活按生产处理。
     */
    private boolean isDevProfile() {
        String[] profiles = environment.getActiveProfiles();
        if (profiles.length == 0) {
            return false;
        }
        for (String profile : profiles) {
            if (!DEV_PROFILE.equalsIgnoreCase(profile)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 存在非 dev profile 时优先展示该 profile，避免生产环境报告为 dev。
     */
    private String activeProfile() {
        String[] profiles = environment.getActiveProfiles();
        if (profiles.length == 0) {
            return "default";
        }
        for (String profile : profiles) {
            if (!DEV_PROFILE.equalsIgnoreCase(profile)) {
                return profile;
            }
        }
        return DEV_PROFILE;
    }

    private static ServiceStatusResponse toResponse(List<ServiceStatusProbe.ServiceStatusResult> results) {
        List<ServiceStatusItem> items = results.stream()
                .map(result -> new ServiceStatusItem(result.name(), result.status(), result.checkedAt()))
                .toList();
        return new ServiceStatusResponse(items, Instant.now());
    }
}
