package com.barezen.saas.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.barezen.saas.common.web.security.TenantMembershipResolver;
import com.barezen.saas.notification.delivery.DeliveryResult;
import com.barezen.saas.notification.delivery.NotificationProvider;
import com.barezen.saas.notification.delivery.NotificationRequest;
import com.barezen.saas.notification.message.NotificationMessageEntity;
import com.barezen.saas.notification.message.NotificationMessageRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 通知消息租户归属校验：非成员不能读取、列出或发送其他租户的消息，
 * 成员与平台管理员按归属放行。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.profiles.active=dev",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.config.enabled=false",
                "spring.config.import=",
                "spring.flyway.enabled=false",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.jpa.open-in-view=false",
                "spring.datasource.url=jdbc:h2:mem:notificationtenant;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "barezen.notification.events-enabled=false",
                "management.health.rabbit.enabled=false",
                "management.endpoint.health.group.readiness.include=readinessState,db",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.tenant-scope.enforcement-enabled=true"
        })
class NotificationTenantIsolationTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/notifications";
    private static final Map<String, Set<String>> MEMBERSHIPS = new ConcurrentHashMap<>();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private NotificationMessageRepository messageRepository;

    @Autowired
    private CountingProvider provider;

    @TestConfiguration
    static class Stubs {
        @Bean
        @Primary
        TenantMembershipResolver tenantMembershipResolver() {
            return (tenantId, userId) -> MEMBERSHIPS
                    .getOrDefault(tenantId.toString(), Set.of())
                    .contains(userId.toString());
        }

        @Bean
        @Primary
        CountingProvider countingProvider() {
            return new CountingProvider();
        }
    }

    static class CountingProvider implements NotificationProvider {
        private final AtomicInteger sends = new AtomicInteger();

        void reset() {
            sends.set(0);
        }

        int sendCount() {
            return sends.get();
        }

        @Override
        public DeliveryResult send(NotificationRequest request) {
            sends.incrementAndGet();
            return DeliveryResult.ok();
        }
    }

    @BeforeEach
    void reset() {
        MEMBERSHIPS.clear();
        provider.reset();
    }

    @Test
    void nonMemberCannotCreateReadListOrSendOtherTenantMessages() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String templateCode = createTemplate();

        HttpResponse<String> create = postJson(BASE + "/messages",
                messageBody(tenantId, templateCode), userId.toString());
        assertEquals(404, create.statusCode(), create.body());
        assertEquals(0, messageRepository.findAll().stream()
                .filter(message -> tenantId.equals(message.getTenantId())).count());

        String messageId = createMessage(tenantId, templateCode);
        assertEquals(404, get(BASE + "/messages?tenantId=" + tenantId,
                userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/messages/" + messageId,
                userId.toString()).statusCode());

        HttpResponse<String> send = postJson(BASE + "/messages/" + messageId + "/send",
                "", userId.toString());
        assertEquals(404, send.statusCode(), send.body());
        NotificationMessageEntity stored = messageRepository.findById(UUID.fromString(messageId))
                .orElseThrow();
        assertEquals("PENDING", stored.getStatus());
        assertEquals(0, provider.sendCount());
    }

    @Test
    void memberCanReadListAndSendOwnTenantMessages() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        MEMBERSHIPS.put(tenantId.toString(), Set.of(userId.toString()));
        String templateCode = createTemplate();

        HttpResponse<String> created = postJson(BASE + "/messages",
                messageBody(tenantId, templateCode), userId.toString());
        assertEquals(200, created.statusCode(), created.body());
        String messageId = String.valueOf(dataOf(created.body()).get("id"));

        assertEquals(200, get(BASE + "/messages?tenantId=" + tenantId,
                userId.toString()).statusCode());
        assertEquals(200, get(BASE + "/messages/" + messageId,
                userId.toString()).statusCode());
        HttpResponse<String> sent = postJson(BASE + "/messages/" + messageId + "/send",
                "", userId.toString());
        assertEquals(200, sent.statusCode(), sent.body());
        assertEquals("SENT", dataOf(sent.body()).get("status"));
        assertEquals(1, provider.sendCount());
    }

    @Test
    void platformAdminCanReadOtherTenantMessage() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String templateCode = createTemplate();
        String messageId = createMessage(tenantId, templateCode);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + BASE
                        + "/messages/" + messageId))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-User-Id", UUID.randomUUID().toString())
                .header("X-BareZen-Roles", "PLATFORM_ADMIN")
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode(), response.body());
    }

    private String createTemplate() throws Exception {
        String code = "tpl-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        HttpResponse<String> response = postJson(BASE + "/templates",
                MAPPER.writeValueAsString(Map.of(
                        "code", code,
                        "channel", "EMAIL",
                        "subject", "主题",
                        "body", "正文 {{name}}")), null);
        assertEquals(200, response.statusCode(), response.body());
        return code;
    }

    private String createMessage(UUID tenantId, String templateCode) throws Exception {
        HttpResponse<String> response = postJson(BASE + "/messages",
                messageBody(tenantId, templateCode), null);
        assertEquals(200, response.statusCode(), response.body());
        return String.valueOf(dataOf(response.body()).get("id"));
    }

    private static String messageBody(UUID tenantId, String templateCode) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("recipient", "user@example.com");
        body.put("templateCode", templateCode);
        body.put("payload", "{\"name\":\"测试\"}");
        return MAPPER.writeValueAsString(body);
    }

    private HttpResponse<String> get(String path, String userId) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .GET();
        if (userId != null) {
            builder.header("X-BareZen-User-Id", userId);
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postJson(String path, String body, String userId)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body == null ? "" : body));
        if (userId != null) {
            builder.header("X-BareZen-User-Id", userId);
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = MAPPER.readValue(body,
                new TypeReference<LinkedHashMap<String, Object>>() {
                });
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) root.get("data");
        return data == null ? Map.of() : data;
    }
}
