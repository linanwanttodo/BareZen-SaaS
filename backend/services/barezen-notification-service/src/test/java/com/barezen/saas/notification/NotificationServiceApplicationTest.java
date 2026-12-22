package com.barezen.saas.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.health.registry.HealthContributorRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 服务启动与信息接口测试。
 *
 * <p>使用内存数据库与关闭的 RabbitMQ 监听验证上下文、服务信息接口与 liveness。
 * 真实的 RabbitMQ 连接与拓扑验证在第 23 步全量集成时执行。</p>
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.profiles.active=dev",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.config.enabled=false",
                "spring.config.import=",
                "spring.flyway.enabled=false",
                "spring.datasource.url=jdbc:h2:mem:notification;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "barezen.notification.events-enabled=false",
                "management.health.rabbit.enabled=false",
                "management.endpoint.health.group.readiness.include=readinessState,db",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false"
        })
class NotificationServiceApplicationTest {

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private ThreadPoolTaskScheduler taskScheduler;

    @Autowired
    private HealthContributorRegistry healthContributorRegistry;

    @Test
    void scheduledTasksUseDedicatedPool() {
        assertTrue(taskScheduler.getScheduledThreadPoolExecutor().getCorePoolSize() >= 4);
        assertEquals("barezen-sched-", taskScheduler.getThreadNamePrefix());
    }

    @Test
    void schedulerLockHealthContributorIsRegistered() {
        assertNotNull(healthContributorRegistry.getContributor("schedulerLock"));
    }

    private String get(int port, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        assertTrue(response.statusCode() >= 200 && response.statusCode() < 300,
                "请求失败: " + response.statusCode() + " " + response.body());
        return response.body();
    }

    @Test
    void serviceInfoExposesOnlySafeFields() throws Exception {
        String body = get(serverPort, "/internal-api/v1/service-info");

        assertTrue(body.contains("barezen-notification-service"));
        assertFalse(body.contains("jdbc:"));
        assertFalse(body.contains("username"));
        assertFalse(body.contains("password"));
        assertFalse(body.contains("amqp://"));
    }

    @Test
    void livenessIsUpWithoutExternalDependencies() throws Exception {
        String body = get(managementPort, "/actuator/health/liveness");

        assertTrue(body.contains("UP"));
    }
}
