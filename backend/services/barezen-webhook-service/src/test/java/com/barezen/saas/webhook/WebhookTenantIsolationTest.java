package com.barezen.saas.webhook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.web.security.TenantMembershipResolver;
import com.barezen.saas.webhook.delivery.DeliveryResult;
import com.barezen.saas.webhook.delivery.WebhookDeliveryEntity;
import com.barezen.saas.webhook.delivery.WebhookDeliveryRepository;
import com.barezen.saas.webhook.delivery.WebhookSender;
import com.barezen.saas.webhook.endpoint.WebhookEndpointEntity;
import com.barezen.saas.webhook.endpoint.WebhookEndpointRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
 * Webhook 资源租户归属校验：非成员不能读取或操作其他租户的端点与投递，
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
                "spring.datasource.url=jdbc:h2:mem:webhooktenant;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.webhook.events-enabled=false",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "barezen.webhook.allow-private-targets=false",
                "barezen.tenant-scope.enforcement-enabled=true"
        })
class WebhookTenantIsolationTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/webhooks";
    private static final String SECRET = "sec-tenant-isolation-123456";
    private static final Map<String, Set<String>> MEMBERSHIPS = new ConcurrentHashMap<>();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private WebhookEndpointRepository endpointRepository;

    @Autowired
    private WebhookDeliveryRepository deliveryRepository;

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
        WebhookSender webhookSender() {
            return target -> DeliveryResult.success(200);
        }
    }

    @BeforeEach
    void resetMemberships() {
        MEMBERSHIPS.clear();
    }

    @Test
    void nonMemberCannotCreateReadRotateOrDisableEndpoints() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        HttpResponse<String> create = postJson(BASE + "/endpoints",
                endpointBody(tenantId, "https://example.com/hooks/" + UUID.randomUUID()),
                userId.toString());
        assertEquals(404, create.statusCode(), create.body());
        assertEquals(0, endpointRepository.findAll().stream()
                .filter(endpoint -> tenantId.equals(endpoint.getTenantId())).count());

        String endpointId = createEndpoint(tenantId);
        assertEquals(404, get(BASE + "/endpoints?tenantId=" + tenantId, userId.toString())
                .statusCode());

        WebhookEndpointEntity before = endpointRepository.findById(UUID.fromString(endpointId))
                .orElseThrow();
        String originalSecret = before.getSecret();
        HttpResponse<String> rotate = postJson(BASE + "/endpoints/" + endpointId
                        + "/rotate-secret",
                MAPPER.writeValueAsString(Map.of("secret", "new-secret-1234567890")),
                userId.toString());
        assertEquals(404, rotate.statusCode(), rotate.body());
        assertEquals(originalSecret, endpointRepository.findById(UUID.fromString(endpointId))
                .orElseThrow().getSecret());

        HttpResponse<String> disable = postJson(BASE + "/endpoints/" + endpointId + "/disable",
                "", userId.toString());
        assertEquals(404, disable.statusCode(), disable.body());
        assertEquals("ACTIVE", endpointRepository.findById(UUID.fromString(endpointId))
                .orElseThrow().getStatus());
    }

    @Test
    void nonMemberCannotReadOrOperateOtherTenantDeliveries() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String endpointId = createEndpoint(tenantId);
        String deliveryId = createDelivery(endpointId);
        WebhookDeliveryEntity before = deliveryRepository.findById(UUID.fromString(deliveryId))
                .orElseThrow();

        assertEquals(404, get(BASE + "/deliveries?endpointId=" + endpointId,
                userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/deliveries/" + deliveryId,
                userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/deliveries/" + deliveryId + "/attempts",
                userId.toString()).statusCode());
        assertEquals(404, postJson(BASE + "/deliveries/" + deliveryId + "/retry",
                "", userId.toString()).statusCode());

        HttpResponse<String> create = postJson(BASE + "/deliveries",
                deliveryBody(endpointId), userId.toString());
        assertEquals(404, create.statusCode(), create.body());
        assertEquals(1, deliveryRepository.findAll().stream()
                .filter(delivery -> endpointId.equals(delivery.getEndpointId().toString()))
                .count(), "被拒绝的请求不应创建投递");
        WebhookDeliveryEntity after = deliveryRepository.findById(UUID.fromString(deliveryId))
                .orElseThrow();
        assertEquals(before.getStatus(), after.getStatus());
        assertEquals(before.getAttempts(), after.getAttempts());
    }

    @Test
    void memberCanReadAndOperateOwnTenantEndpoints() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        MEMBERSHIPS.put(tenantId.toString(), Set.of(userId.toString()));

        HttpResponse<String> created = postJson(BASE + "/endpoints",
                endpointBody(tenantId, "https://example.com/hooks/" + UUID.randomUUID()),
                userId.toString());
        assertEquals(200, created.statusCode(), created.body());
        String endpointId = String.valueOf(dataOf(created.body()).get("id"));

        assertEquals(200, get(BASE + "/endpoints?tenantId=" + tenantId,
                userId.toString()).statusCode());
        HttpResponse<String> delivery = postJson(BASE + "/deliveries",
                deliveryBody(endpointId), userId.toString());
        assertEquals(200, delivery.statusCode(), delivery.body());
        String deliveryId = String.valueOf(dataOf(delivery.body()).get("id"));
        assertEquals(200, get(BASE + "/deliveries/" + deliveryId,
                userId.toString()).statusCode());
        assertEquals(200, get(BASE + "/deliveries/" + deliveryId + "/attempts",
                userId.toString()).statusCode());
        HttpResponse<String> rotated = postJson(BASE + "/endpoints/" + endpointId
                        + "/rotate-secret",
                MAPPER.writeValueAsString(Map.of("secret", "member-secret-123456")),
                userId.toString());
        assertEquals(200, rotated.statusCode(), rotated.body());
        assertNotEquals(SECRET, dataOf(rotated.body()).get("secret"));
    }

    @Test
    void platformAdminCanAccessOtherTenantEndpoints() throws Exception {
        UUID tenantId = UUID.randomUUID();
        createEndpoint(tenantId);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + BASE
                        + "/endpoints?tenantId=" + tenantId))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-User-Id", UUID.randomUUID().toString())
                .header("X-BareZen-Roles", "PLATFORM_ADMIN")
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode(), response.body());
        assertTrue(!dataListOf(response.body()).isEmpty());
    }

    private String createEndpoint(UUID tenantId) throws Exception {
        HttpResponse<String> response = postJson(BASE + "/endpoints",
                endpointBody(tenantId, "https://example.com/hooks/" + UUID.randomUUID()), null);
        assertEquals(200, response.statusCode(), response.body());
        return String.valueOf(dataOf(response.body()).get("id"));
    }

    private String createDelivery(String endpointId) throws Exception {
        HttpResponse<String> response = postJson(BASE + "/deliveries",
                deliveryBody(endpointId), null);
        assertEquals(200, response.statusCode(), response.body());
        return String.valueOf(dataOf(response.body()).get("id"));
    }

    private static String endpointBody(UUID tenantId, String url) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("url", url);
        body.put("secret", SECRET);
        body.put("events", List.of("order.created"));
        return MAPPER.writeValueAsString(body);
    }

    private static String deliveryBody(String endpointId) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("endpointId", endpointId);
        body.put("eventId", "evt-" + UUID.randomUUID());
        body.put("eventType", "order.created");
        body.put("payload", "{\"orderId\":\"A1\"}");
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

    private static List<Map<String, Object>> dataListOf(String body) {
        Map<String, Object> root = MAPPER.readValue(body,
                new TypeReference<LinkedHashMap<String, Object>>() {
                });
        Object data = root.get("data");
        if (!(data instanceof List<?>)) {
            return List.of();
        }
        return mapList(data);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapList(Object data) {
        return (List<Map<String, Object>>) data;
    }
}
