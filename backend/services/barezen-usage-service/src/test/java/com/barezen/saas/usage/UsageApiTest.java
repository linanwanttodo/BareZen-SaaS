package com.barezen.saas.usage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Usage 真实端口接口测试。
 *
 * <p>使用 H2 内存库并由 JPA 建表，Flyway 在测试中关闭，不依赖外部 PostgreSQL。</p>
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
                "spring.datasource.url=jdbc:h2:mem:usageapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false"
        })
class UsageApiTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/usage";
    private static final String OPEN_BASE = "/internal-api/v1/open/usage";
    private static final String TENANT_HEADER = "X-BareZen-Tenant-Id";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Test
    void createsMeter() throws Exception {
        UUID tenantId = UUID.randomUUID();

        HttpResponse<String> response = post(BASE + "/meters",
                meterBody(tenantId, "api-calls", "接口调用", "requests"));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(tenantId.toString(), data.get("tenantId"));
        assertEquals("api-calls", data.get("code"));
        assertEquals("接口调用", data.get("name"));
        assertEquals("requests", data.get("unit"));
        assertEquals("ACTIVE", data.get("status"));
        assertNotNull(data.get("createdAt"));
    }

    @Test
    void duplicateCodeInSameTenantReturnsConflict() throws Exception {
        UUID tenantId = UUID.randomUUID();
        assertEquals(200, post(BASE + "/meters",
                meterBody(tenantId, "api-calls", "接口调用", "requests")).statusCode());

        HttpResponse<String> response = post(BASE + "/meters",
                meterBody(tenantId, "api-calls", "另一个名称", "times"));

        assertEquals(409, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_CONFLICT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("code"));
    }

    @Test
    void invalidCodeReturnsInvalidArgument() throws Exception {
        HttpResponse<String> response = post(BASE + "/meters",
                meterBody(UUID.randomUUID(), "API_CALLS", "接口调用", "requests"));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("code"));
    }

    @Test
    void findsMeterByIdAndListsByTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String firstId = createMeter(tenantId, "api-calls");
        String secondId = createMeter(tenantId, "storage-gb");

        HttpResponse<String> byId = get(BASE + "/meters/" + firstId);
        assertEquals(200, byId.statusCode(), byId.body());
        assertEquals(firstId, dataOf(byId.body()).get("id"));

        HttpResponse<String> byTenant = get(BASE + "/meters?tenantId=" + tenantId);
        assertEquals(200, byTenant.statusCode(), byTenant.body());
        List<Map<String, Object>> meters = dataListOf(byTenant.body());
        assertEquals(2, meters.size());
        assertTrue(meters.stream().anyMatch(meter -> firstId.equals(meter.get("id"))));
        assertTrue(meters.stream().anyMatch(meter -> secondId.equals(meter.get("id"))));

        HttpResponse<String> missing = get(BASE + "/meters/" + UUID.randomUUID());
        assertEquals(404, missing.statusCode(), missing.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(missing.body()).get("code"));
    }

    @Test
    void paginatesMetersAndEvents() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String meterId = createMeter(tenantId, "meter-a");
        createMeter(tenantId, "meter-b");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        post(BASE + "/events", eventBody(meterId, customerId, 3L,
                now.minus(Duration.ofHours(2)), "idem-" + UUID.randomUUID(), null));
        post(BASE + "/events", eventBody(meterId, customerId, 4L,
                now.minus(Duration.ofHours(1)), "idem-" + UUID.randomUUID(), null));

        HttpResponse<String> meters = get(BASE + "/meters?tenantId=" + tenantId
                + "&page=0&size=1");
        assertEquals(200, meters.statusCode(), meters.body());
        assertEquals("2", meters.headers().firstValue("X-Total-Count").orElse(null));
        assertEquals("1", meters.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals(1, dataListOf(meters.body()).size());

        HttpResponse<String> events = get(BASE + "/events"
                + "?meterId=" + meterId
                + "&customerId=" + customerId
                + "&from=" + now.minus(Duration.ofDays(1))
                + "&to=" + now.minusSeconds(60)
                + "&page=0&size=1");
        assertEquals(200, events.statusCode(), events.body());
        assertEquals("2", events.headers().firstValue("X-Total-Count").orElse(null));
        assertEquals("1", events.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals(1, dataListOf(events.body()).size());
    }

    @Test
    void recordsUsageEvent() throws Exception {
        String meterId = createMeter(UUID.randomUUID(), "api-calls");
        UUID customerId = UUID.randomUUID();
        Instant occurredAt = Instant.now().minusSeconds(60);

        HttpResponse<String> response = post(BASE + "/events",
                eventBody(meterId, customerId, 42L, occurredAt,
                        "idem-" + UUID.randomUUID(), "{\"source\":\"api\"}"));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(meterId, data.get("meterId"));
        assertEquals(customerId.toString(), data.get("customerId"));
        assertEquals(42L, numberValue(data.get("quantity")));
        assertEquals(occurredAt.toString(), data.get("occurredAt"));
        assertTrue(((String) data.get("idempotencyKey")).startsWith("idem-"));
        assertEquals("{\"source\":\"api\"}", data.get("properties"));
        assertNotNull(data.get("createdAt"));
    }

    @Test
    void repeatedIdempotencyKeyReturnsSameEvent() throws Exception {
        String meterId = createMeter(UUID.randomUUID(), "api-calls");
        UUID customerId = UUID.randomUUID();
        String key = "idem-" + UUID.randomUUID();
        String body = eventBody(meterId, customerId, 7L,
                Instant.now().minusSeconds(120), key, null);

        HttpResponse<String> first = post(BASE + "/events", body);
        HttpResponse<String> second = post(BASE + "/events", body);

        assertEquals(200, first.statusCode(), first.body());
        assertEquals(200, second.statusCode(), second.body());
        Map<String, Object> firstData = dataOf(first.body());
        Map<String, Object> secondData = dataOf(second.body());
        assertEquals(firstData.get("id"), secondData.get("id"));
        assertEquals(key, secondData.get("idempotencyKey"));
        assertEquals(7L, numberValue(secondData.get("quantity")));
    }

    @Test
    void invalidQuantityReturnsInvalidArgument() throws Exception {
        String meterId = createMeter(UUID.randomUUID(), "api-calls");

        HttpResponse<String> tooSmall = post(BASE + "/events",
                eventBody(meterId, UUID.randomUUID(), 0L,
                        Instant.now().minusSeconds(60), "idem-" + UUID.randomUUID(), null));
        HttpResponse<String> tooLarge = post(BASE + "/events",
                eventBody(meterId, UUID.randomUUID(), 1_000_000_001L,
                        Instant.now().minusSeconds(60), "idem-" + UUID.randomUUID(), null));

        assertEquals(400, tooSmall.statusCode(), tooSmall.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(tooSmall.body()).get("code"));
        assertTrue(detailsOf(errorOf(tooSmall.body())).containsKey("quantity"));
        assertEquals(400, tooLarge.statusCode(), tooLarge.body());
        assertTrue(detailsOf(errorOf(tooLarge.body())).containsKey("quantity"));
    }

    @Test
    void futureOccurredAtReturnsInvalidArgument() throws Exception {
        String meterId = createMeter(UUID.randomUUID(), "api-calls");

        HttpResponse<String> response = post(BASE + "/events",
                eventBody(meterId, UUID.randomUUID(), 1L,
                        Instant.now().plus(Duration.ofMinutes(10)),
                        "idem-" + UUID.randomUUID(), null));

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("occurredAt"));
    }

    @Test
    void unknownMeterReturnsNotFound() throws Exception {
        HttpResponse<String> response = post(BASE + "/events",
                eventBody(UUID.randomUUID().toString(), UUID.randomUUID(), 1L,
                        Instant.now().minusSeconds(60),
                        "idem-" + UUID.randomUUID(), null));

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
    }

    @Test
    void listsEventsByConditionsInDescendingTimeOrder() throws Exception {
        String meterId = createMeter(UUID.randomUUID(), "api-calls");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        post(BASE + "/events", eventBody(meterId, customerId, 5L,
                now.minus(Duration.ofHours(3)), "idem-" + UUID.randomUUID(), null));
        post(BASE + "/events", eventBody(meterId, customerId, 7L,
                now.minus(Duration.ofHours(2)), "idem-" + UUID.randomUUID(), null));
        post(BASE + "/events", eventBody(meterId, UUID.randomUUID(), 9L,
                now.minus(Duration.ofHours(2)),
                "idem-" + UUID.randomUUID(), null));

        HttpResponse<String> response = get(BASE + "/events"
                + "?meterId=" + meterId
                + "&customerId=" + customerId
                + "&from=" + now.minus(Duration.ofDays(1))
                + "&to=" + now.minusSeconds(60));

        assertEquals(200, response.statusCode(), response.body());
        List<Map<String, Object>> events = dataListOf(response.body());
        assertEquals(2, events.size());
        assertEquals(7L, numberValue(events.get(0).get("quantity")));
        assertEquals(5L, numberValue(events.get(1).get("quantity")));
    }

    @Test
    void aggregatesTotalAndEventCountInDatabase() throws Exception {
        String meterId = createMeter(UUID.randomUUID(), "api-calls");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        post(BASE + "/events", eventBody(meterId, customerId, 5L,
                now.minus(Duration.ofHours(2)), "idem-" + UUID.randomUUID(), null));
        post(BASE + "/events", eventBody(meterId, customerId, 7L,
                now.minus(Duration.ofHours(1)), "idem-" + UUID.randomUUID(), null));
        post(BASE + "/events", eventBody(meterId, customerId, 100L,
                now.minus(Duration.ofDays(3)), "idem-" + UUID.randomUUID(), null));
        post(BASE + "/events", eventBody(meterId, UUID.randomUUID(), 50L,
                now.minus(Duration.ofHours(1)), "idem-" + UUID.randomUUID(), null));

        HttpResponse<String> response = get(BASE + "/aggregate"
                + "?meterId=" + meterId
                + "&customerId=" + customerId
                + "&from=" + now.minus(Duration.ofDays(1))
                + "&to=" + now.minusSeconds(60));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(12L, numberValue(data.get("total")));
        assertEquals(2L, numberValue(data.get("eventCount")));
    }

    @Test
    void missingEventQueryParameterReturnsInvalidArgument() throws Exception {
        HttpResponse<String> response = get(BASE + "/aggregate?meterId=" + UUID.randomUUID()
                + "&customerId=" + UUID.randomUUID());

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("from"));
    }

    @Test
    void voidingEventDropsItFromAggregateButKeepsItInList() throws Exception {
        String meterId = createMeter(UUID.randomUUID(), "void-calls");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        String voidedId = createEvent(meterId, customerId, 5L, now.minus(Duration.ofHours(2)));
        createEvent(meterId, customerId, 7L, now.minus(Duration.ofHours(1)));

        HttpResponse<String> voided = post(BASE + "/events/" + voidedId + "/void",
                MAPPER.writeValueAsString(Map.of("reason", "重复上报")));
        assertEquals(200, voided.statusCode(), voided.body());
        Map<String, Object> voidedRow = dataOf(voided.body());
        assertNotNull(voidedRow.get("voidedAt"));
        assertEquals("重复上报", voidedRow.get("voidReason"));

        String range = "&from=" + now.minus(Duration.ofDays(1))
                + "&to=" + now.minusSeconds(60);
        HttpResponse<String> aggregate = get(BASE + "/aggregate?meterId=" + meterId
                + "&customerId=" + customerId + range);
        Map<String, Object> aggregateData = dataOf(aggregate.body());
        assertEquals(7L, numberValue(aggregateData.get("total")));
        assertEquals(1L, numberValue(aggregateData.get("eventCount")));

        List<Map<String, Object>> events = dataListOf(get(BASE + "/events?meterId=" + meterId
                + "&customerId=" + customerId + range).body());
        assertEquals(2, events.size());
        Map<String, Object> listed = events.stream()
                .filter(item -> voidedId.equals(item.get("id")))
                .findFirst().orElseThrow();
        assertNotNull(listed.get("voidedAt"));
        assertEquals("重复上报", listed.get("voidReason"));
    }

    @Test
    void voidingTwiceIsIdempotent() throws Exception {
        String meterId = createMeter(UUID.randomUUID(), "void-twice");
        UUID customerId = UUID.randomUUID();
        String eventId = createEvent(meterId, customerId, 3L,
                Instant.now().minus(Duration.ofMinutes(10)));

        HttpResponse<String> first = post(BASE + "/events/" + eventId + "/void",
                MAPPER.writeValueAsString(Map.of("reason", "误报")));
        assertEquals(200, first.statusCode(), first.body());
        assertNotNull(dataOf(first.body()).get("voidedAt"));

        HttpResponse<String> second = post(BASE + "/events/" + eventId + "/void", "");
        assertEquals(200, second.statusCode(), second.body());
        Map<String, Object> secondData = dataOf(second.body());
        assertNotNull(secondData.get("voidedAt"));
        assertEquals("误报", secondData.get("voidReason"));
    }

    @Test
    void voidingUnknownEventReturnsNotFound() throws Exception {
        HttpResponse<String> response = post(BASE + "/events/" + UUID.randomUUID() + "/void", "");

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
    }

    @Test
    void reportingSameIdempotencyKeyAfterVoidReturnsConflict() throws Exception {
        String meterId = createMeter(UUID.randomUUID(), "void-repost");
        UUID customerId = UUID.randomUUID();
        String key = "idem-" + UUID.randomUUID();
        String body = eventBody(meterId, customerId, 5L,
                Instant.now().minus(Duration.ofHours(1)), key, null);
        String eventId = (String) dataOf(post(BASE + "/events", body).body()).get("id");
        assertEquals(200, post(BASE + "/events/" + eventId + "/void", "").statusCode());

        HttpResponse<String> again = post(BASE + "/events", body);
        assertEquals(409, again.statusCode(), again.body());
        assertEquals("COMMON_CONFLICT", errorOf(again.body()).get("code"));
    }

    @Test
    void sameIdempotencyKeyWithDifferentPayloadReturnsConflict() throws Exception {
        String meterId = createMeter(UUID.randomUUID(), "idem-diff");
        UUID customerId = UUID.randomUUID();
        String key = "idem-" + UUID.randomUUID();
        Instant occurredAt = Instant.now().minus(Duration.ofHours(1));
        String firstBody = eventBody(meterId, customerId, 5L, occurredAt, key, null);
        assertEquals(200, post(BASE + "/events", firstBody).statusCode());

        HttpResponse<String> differentQuantity = post(BASE + "/events",
                eventBody(meterId, customerId, 6L, occurredAt, key, null));
        HttpResponse<String> differentCustomer = post(BASE + "/events",
                eventBody(meterId, UUID.randomUUID(), 5L, occurredAt, key, null));

        assertEquals(409, differentQuantity.statusCode(), differentQuantity.body());
        assertEquals("COMMON_CONFLICT",
                errorOf(differentQuantity.body()).get("code"));
        assertTrue(detailsOf(errorOf(differentQuantity.body())).containsKey("idempotencyKey"));
        assertEquals(409, differentCustomer.statusCode(), differentCustomer.body());
        assertTrue(detailsOf(errorOf(differentCustomer.body())).containsKey("idempotencyKey"));
    }

    @Test
    void openAggregateReturnsAggregatedUsage() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String meterId = createMeter(tenantId, "open-agg");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        post(BASE + "/events", eventBody(meterId, customerId, 5L,
                now.minus(Duration.ofHours(2)), "idem-" + UUID.randomUUID(), null));
        post(BASE + "/events", eventBody(meterId, customerId, 7L,
                now.minus(Duration.ofHours(1)), "idem-" + UUID.randomUUID(), null));

        HttpResponse<String> response = getWithTenant(
                OPEN_BASE + "/aggregate?meterId=" + meterId
                        + "&customerId=" + customerId
                        + "&from=" + now.minus(Duration.ofDays(1))
                        + "&to=" + now.minusSeconds(60), tenantId);

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(12L, numberValue(data.get("total")));
        assertEquals(2L, numberValue(data.get("eventCount")));
    }

    @Test
    void openAggregateReturnsZeroForForeignCustomer() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID foreignTenant = UUID.randomUUID();
        String ownMeterId = createMeter(tenantId, "open-agg-own");
        String foreignMeterId = createMeter(foreignTenant, "open-agg-foreign");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        // 客户只有其他租户下的用量；聚合按本租户计量项过滤，只能得到 0，不能泄露存在性
        post(BASE + "/events", eventBody(foreignMeterId, customerId, 3L,
                now.minus(Duration.ofHours(1)), "idem-" + UUID.randomUUID(), null));

        HttpResponse<String> response = getWithTenant(
                OPEN_BASE + "/aggregate?meterId=" + ownMeterId
                        + "&customerId=" + customerId
                        + "&from=" + now.minus(Duration.ofDays(1))
                        + "&to=" + now.minusSeconds(60), tenantId);

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(0L, numberValue(data.get("total")));
        assertEquals(0L, numberValue(data.get("eventCount")));
    }

    @Test
    void openAggregateReturnsZeroForCustomerWithoutUsage() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String meterId = createMeter(tenantId, "open-agg-empty");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();

        // 教程 62 契约：该客户在本租户下没有任何用量记录时返回 0，不返回 404
        HttpResponse<String> response = getWithTenant(
                OPEN_BASE + "/aggregate?meterId=" + meterId
                        + "&customerId=" + customerId
                        + "&from=" + now.minus(Duration.ofDays(1))
                        + "&to=" + now.minusSeconds(60), tenantId);

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(0L, numberValue(data.get("total")));
        assertEquals(0L, numberValue(data.get("eventCount")));
    }

    @Test
    void openAggregateReturnsNotFoundWhenMeterIsNotInTenant() throws Exception {
        String meterId = createMeter(UUID.randomUUID(), "open-agg-other-tenant");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        post(BASE + "/events", eventBody(meterId, customerId, 3L,
                now.minus(Duration.ofHours(1)), "idem-" + UUID.randomUUID(), null));

        HttpResponse<String> response = getWithTenant(
                OPEN_BASE + "/aggregate?meterId=" + meterId
                        + "&customerId=" + customerId
                        + "&from=" + now.minus(Duration.ofDays(1))
                        + "&to=" + now.minusSeconds(60), UUID.randomUUID());

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
    }

    @Test
    void openApiRecordsUsageScopedToKeyTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String meterId = createMeter(tenantId, "open-record");
        UUID customerId = UUID.randomUUID();
        String idempotencyKey = "idem-" + UUID.randomUUID();
        String body = eventBody(meterId, customerId, 5L,
                Instant.now().minus(Duration.ofMinutes(5)), idempotencyKey, null);

        HttpResponse<String> created = postWithTenant(
                OPEN_BASE + "/records", tenantId, body);

        assertEquals(200, created.statusCode(), created.body());
        Map<String, Object> data = dataOf(created.body());
        assertEquals(meterId, data.get("meterId"));
        assertEquals(customerId.toString(), data.get("customerId"));
        assertEquals(5L, numberValue(data.get("quantity")));

        HttpResponse<String> replay = postWithTenant(
                OPEN_BASE + "/records", tenantId, body);
        assertEquals(200, replay.statusCode(), replay.body());
        assertEquals(data.get("id"), dataOf(replay.body()).get("id"));

        HttpResponse<String> otherTenant = postWithTenant(
                OPEN_BASE + "/records", UUID.randomUUID(), body);
        assertEquals(404, otherTenant.statusCode(), otherTenant.body());
    }

    private String createEvent(String meterId, UUID customerId, long quantity,
                               Instant occurredAt) throws Exception {
        HttpResponse<String> response = post(BASE + "/events",
                eventBody(meterId, customerId, quantity, occurredAt,
                        "idem-" + UUID.randomUUID(), null));
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private String createMeter(UUID tenantId, String code) throws Exception {
        HttpResponse<String> response = post(BASE + "/meters",
                meterBody(tenantId, code, "计量项", "requests"));
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> getWithTenant(String path, UUID tenantId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header(TENANT_HEADER, tenantId.toString())
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postWithTenant(String path, UUID tenantId, String body)
            throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header(TENANT_HEADER, tenantId.toString())
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String meterBody(UUID tenantId, String code, String name, String unit)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("code", code);
        body.put("name", name);
        body.put("unit", unit);
        return MAPPER.writeValueAsString(body);
    }

    private static String eventBody(String meterId, UUID customerId, long quantity,
                                    Instant occurredAt, String idempotencyKey,
                                    String properties) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("meterId", meterId);
        body.put("customerId", customerId.toString());
        body.put("quantity", quantity);
        body.put("occurredAt", occurredAt.toString());
        body.put("idempotencyKey", idempotencyKey);
        if (properties != null) {
            body.put("properties", properties);
        }
        return MAPPER.writeValueAsString(body);
    }

    private static long numberValue(Object value) {
        assertNotNull(value, "缺少数量字段");
        return ((Number) value).longValue();
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = parse(body);
        Map<String, Object> data = mapOf(root.get("data"));
        assertNotNull(data, "响应缺少 data: " + body);
        return data;
    }

    private static List<Map<String, Object>> dataListOf(String body) {
        Map<String, Object> root = parse(body);
        Object data = root.get("data");
        assertTrue(data instanceof List<?>, "期望列表: " + body);
        return mapListOf(data);
    }

    private static Map<String, Object> errorOf(String body) {
        Map<String, Object> root = parse(body);
        Map<String, Object> error = mapOf(root.get("error"));
        assertNotNull(error, "响应缺少 error: " + body);
        return error;
    }

    private static Map<String, Object> detailsOf(Map<String, Object> error) {
        Map<String, Object> details = mapOf(error.get("details"));
        assertNotNull(details, "错误缺少 details: " + error);
        return details;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOf(Object value) {
        return value instanceof Map<?, ?> ? (Map<String, Object>) value : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapListOf(Object value) {
        assertTrue(value instanceof List<?>, "期望列表: " + value);
        return (List<Map<String, Object>>) value;
    }

    private static Map<String, Object> parse(String body) {
        return MAPPER.readValue(body, new TypeReference<Map<String, Object>>() {
        });
    }
}