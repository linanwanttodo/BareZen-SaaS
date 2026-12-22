package com.barezen.saas.usage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.web.security.TenantMembershipResolver;
import com.barezen.saas.usage.event.UsageEventEntity;
import com.barezen.saas.usage.event.UsageEventRepository;
import com.barezen.saas.usage.meter.MeterRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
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
 * 用量资源租户归属校验：非成员不能读取或操作其他租户的计量项与用量事件，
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
                "spring.datasource.url=jdbc:h2:mem:usagetenant;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.tenant-scope.enforcement-enabled=true"
        })
class UsageTenantIsolationTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/usage";
    private static final Map<String, Set<String>> MEMBERSHIPS = new ConcurrentHashMap<>();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private MeterRepository meterRepository;

    @Autowired
    private UsageEventRepository eventRepository;

    @TestConfiguration
    static class MembershipStub {
        @Bean
        @Primary
        TenantMembershipResolver tenantMembershipResolver() {
            return (tenantId, userId) -> MEMBERSHIPS
                    .getOrDefault(tenantId.toString(), Set.of())
                    .contains(userId.toString());
        }
    }

    @BeforeEach
    void resetMemberships() {
        MEMBERSHIPS.clear();
    }

    @Test
    void nonMemberCannotCreateReadOrListOtherTenantMeters() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        HttpResponse<String> create = postJson(BASE + "/meters",
                meterBody(tenantId, "forbidden-meter"), userId.toString());
        assertEquals(404, create.statusCode(), create.body());
        assertEquals(0, meterRepository.findAll().stream()
                .filter(meter -> tenantId.equals(meter.getTenantId())).count(),
                "被拒绝的请求不应创建计量项");

        String meterId = createMeter(tenantId, "own-meter");
        assertEquals(404, get(BASE + "/meters/" + meterId, userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/meters?tenantId=" + tenantId,
                userId.toString()).statusCode());
    }

    @Test
    void nonMemberCannotRecordVoidListOrAggregateOtherTenantEvents() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        String meterId = createMeter(tenantId, "usage-meter");
        Instant occurredAt = Instant.now().minus(Duration.ofHours(1));
        String eventId = createEvent(meterId, customerId, occurredAt);

        HttpResponse<String> record = postJson(BASE + "/events",
                eventBody(meterId, customerId, 5L, occurredAt, "idem-" + UUID.randomUUID()),
                userId.toString());
        assertEquals(404, record.statusCode(), record.body());
        assertEquals(1, eventRepository.findAll().stream()
                .filter(event -> meterId.equals(event.getMeterId().toString())).count());

        HttpResponse<String> voidResponse = postJson(BASE + "/events/" + eventId + "/void",
                "", userId.toString());
        assertEquals(404, voidResponse.statusCode(), voidResponse.body());
        UsageEventEntity stored = eventRepository.findById(UUID.fromString(eventId))
                .orElseThrow();
        assertNull(stored.getVoidedAt(), "被拒绝的请求不应作废用量事件");

        String range = "&from=" + occurredAt.minus(Duration.ofHours(1))
                + "&to=" + Instant.now();
        HttpResponse<String> list = get(BASE + "/events?meterId=" + meterId
                + "&customerId=" + customerId + range, userId.toString());
        assertEquals(404, list.statusCode(), list.body());

        HttpResponse<String> aggregate = get(BASE + "/aggregate?meterId=" + meterId
                + "&customerId=" + customerId + range, userId.toString());
        assertEquals(404, aggregate.statusCode(), aggregate.body());
    }

    @Test
    void memberCanOperateOwnTenantUsage() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        MEMBERSHIPS.put(tenantId.toString(), Set.of(userId.toString()));

        HttpResponse<String> meter = postJson(BASE + "/meters",
                meterBody(tenantId, "member-meter"), userId.toString());
        assertEquals(200, meter.statusCode(), meter.body());
        String meterId = String.valueOf(dataOf(meter.body()).get("id"));

        Instant occurredAt = Instant.now().minus(Duration.ofHours(1));
        HttpResponse<String> event = postJson(BASE + "/events",
                eventBody(meterId, customerId, 5L, occurredAt, "idem-" + UUID.randomUUID()),
                userId.toString());
        assertEquals(200, event.statusCode(), event.body());
        String eventId = String.valueOf(dataOf(event.body()).get("id"));

        assertEquals(200, get(BASE + "/meters/" + meterId, userId.toString()).statusCode());
        assertEquals(200, get(BASE + "/meters?tenantId=" + tenantId,
                userId.toString()).statusCode());
        String range = "&from=" + occurredAt.minus(Duration.ofHours(1))
                + "&to=" + Instant.now();
        assertEquals(200, get(BASE + "/events?meterId=" + meterId + "&customerId="
                + customerId + range, userId.toString()).statusCode());
        assertEquals(200, get(BASE + "/aggregate?meterId=" + meterId + "&customerId="
                + customerId + range, userId.toString()).statusCode());
        assertEquals(200, postJson(BASE + "/events/" + eventId + "/void", "",
                userId.toString()).statusCode());
    }

    @Test
    void platformAdminCanAccessOtherTenantMeter() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String meterId = createMeter(tenantId, "admin-meter");

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + BASE
                        + "/meters/" + meterId))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-User-Id", UUID.randomUUID().toString())
                .header("X-BareZen-Roles", "PLATFORM_ADMIN")
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode(), response.body());
    }

    private String createMeter(UUID tenantId, String code) throws Exception {
        HttpResponse<String> response = postJson(BASE + "/meters",
                meterBody(tenantId, code), null);
        assertEquals(200, response.statusCode(), response.body());
        return String.valueOf(dataOf(response.body()).get("id"));
    }

    private String createEvent(String meterId, UUID customerId, Instant occurredAt)
            throws Exception {
        HttpResponse<String> response = postJson(BASE + "/events",
                eventBody(meterId, customerId, 3L, occurredAt,
                        "idem-" + UUID.randomUUID()), null);
        assertEquals(200, response.statusCode(), response.body());
        return String.valueOf(dataOf(response.body()).get("id"));
    }

    private static String meterBody(UUID tenantId, String code) throws Exception {
        return MAPPER.writeValueAsString(Map.of(
                "tenantId", tenantId.toString(),
                "code", code,
                "name", "计量项",
                "unit", "requests"));
    }

    private static String eventBody(String meterId, UUID customerId, long quantity,
                                    Instant occurredAt, String idempotencyKey)
            throws Exception {
        return MAPPER.writeValueAsString(Map.of(
                "meterId", meterId,
                "customerId", customerId.toString(),
                "quantity", quantity,
                "occurredAt", occurredAt.toString(),
                "idempotencyKey", idempotencyKey));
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
