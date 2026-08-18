package com.barezen.saas.gateway.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.barezen.saas.contracts.api.platform.PlatformEnvironmentResponse;
import com.barezen.saas.contracts.api.platform.PlatformServiceStatus;
import com.barezen.saas.gateway.status.ServiceStatusProbe;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * 平台状态接口的访问控制。
 *
 * <p>prod 与 dev 同时激活时必须按生产处理；非 dev 只允许 PLATFORM_ADMIN。</p>
 */
class SystemControllerTest {

    private static SystemController controller(String[] profiles, boolean authenticationEnabled) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return new SystemController(new StubProbe(), new StubQueueDepthProbe(), environment,
                "http://127.0.0.1:8080", "http://127.0.0.1:5176", authenticationEnabled);
    }

    private static HttpStatus status(SystemController controller, String roles) {
        return status(controller, roles, null);
    }

    private static HttpStatus status(SystemController controller, String roles,
                                     String permissions) {
        ResponseEntity<?> response = controller.services(roles, permissions).block();
        return HttpStatus.valueOf(response.getStatusCode().value());
    }

    private static HttpStatus queueStatus(SystemController controller, String roles,
                                          String permissions) {
        ResponseEntity<?> response = controller.queues(roles, permissions).block();
        return HttpStatus.valueOf(response.getStatusCode().value());
    }

    @Test
    void devOnlyAllowsWithoutRoles() {
        assertEquals(HttpStatus.OK, status(controller(new String[]{"dev"}, true), null));
        assertEquals(HttpStatus.OK,
                queueStatus(controller(new String[]{"dev"}, true), null, null));
    }

    @Test
    void queuesReturnsUnavailableWhenProbeUnconfigured() {
        SystemController controller = controller(new String[]{"dev"}, true);
        ResponseEntity<?> response = controller.queues(null, null).block();
        com.barezen.saas.common.web.api.ApiResponse<com.barezen.saas.contracts.api.platform.QueueDepthResponse>
                body = (com.barezen.saas.common.web.api.ApiResponse<com.barezen.saas.contracts.api.platform.QueueDepthResponse>)
                response.getBody();
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(false, body.data().available());
        assertEquals(0, body.data().queues().size());
    }

    @Test
    void prodWithDevProfileIsNotTreatedAsDev() {
        assertEquals(HttpStatus.FORBIDDEN,
                status(controller(new String[]{"prod", "dev"}, true), null));
    }

    @Test
    void prodWithDevProfileAllowsPlatformAdmin() {
        assertEquals(HttpStatus.OK,
                status(controller(new String[]{"prod", "dev"}, true),
                        "PLATFORM_ADMIN", "PLATFORM.SYSTEM.READ"));
    }

    @Test
    void prodRejectsPlatformAdminWithoutPermission() {
        assertEquals(HttpStatus.FORBIDDEN,
                status(controller(new String[]{"prod", "dev"}, true),
                        "PLATFORM_ADMIN", null));
    }

    @Test
    void prodRejectsUnrelatedPermission() {
        assertEquals(HttpStatus.FORBIDDEN,
                status(controller(new String[]{"prod", "dev"}, true),
                        "PLATFORM_ADMIN", "TENANT.READ"));
    }

    @Test
    void prodForgedPermissionHeaderWithoutAdminRoleIsRejected() {
        assertEquals(HttpStatus.FORBIDDEN,
                status(controller(new String[]{"prod", "dev"}, true),
                        null, "PLATFORM.SYSTEM.READ"));
    }

    @Test
    void prodRejectsLegacyAdminRole() {
        assertEquals(HttpStatus.FORBIDDEN,
                status(controller(new String[]{"prod", "dev"}, true), "ADMIN"));
    }

    @Test
    void prodRejectsWhenAuthenticationIsDisabled() {
        assertEquals(HttpStatus.FORBIDDEN,
                status(controller(new String[]{"prod", "dev"}, false), "PLATFORM_ADMIN"));
    }

    @Test
    void noActiveProfileIsTreatedAsProduction() {
        assertEquals(HttpStatus.FORBIDDEN, status(controller(new String[]{}, true), null));
    }

    @Test
    void environmentReportsNonDevProfile() {
        ResponseEntity<com.barezen.saas.common.web.api.ApiResponse<PlatformEnvironmentResponse>> response = controller(new String[]{"prod", "dev"}, true).environment().block();
        PlatformEnvironmentResponse body = response.getBody().data();
        assertEquals("prod", body.environment());
    }

    private static final class StubProbe extends ServiceStatusProbe {
        private StubProbe() {
            super(WebClient.builder(), null);
        }

        @Override
        public Mono<List<ServiceStatusResult>> probeAll() {
            return Mono.just(List.of(new ServiceStatusResult(
                    "barezen-gateway", PlatformServiceStatus.UP, Instant.now())));
        }
    }

    private static final class StubQueueDepthProbe extends QueueDepthProbe {
        private StubQueueDepthProbe() {
            super(null, "%2F", "", "", "");
        }

        @Override
        public Mono<QueueSnapshot> probe() {
            return Mono.just(QueueSnapshot.unavailable());
        }
    }
}
