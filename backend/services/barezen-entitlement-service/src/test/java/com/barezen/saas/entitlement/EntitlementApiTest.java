package com.barezen.saas.entitlement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.barezen.saas.entitlement.grant.CustomerEntitlementEntity;
import com.barezen.saas.entitlement.grant.CustomerEntitlementRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Entitlement 真实端口接口测试。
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
                "spring.datasource.url=jdbc:h2:mem:entitlementapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.entitlement.events-enabled=false",
                "spring.rabbitmq.listener.simple.auto-startup=false"
        })
class EntitlementApiTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/entitlements";
    private static final String OPEN_BASE = "/internal-api/v1/open/entitlements";
    private static final String TENANT = "11111111-1111-4111-8111-111111111111";
    private static final UUID TEST_TENANT = UUID.fromString(TENANT);
    private static final String OTHER_TENANT = "22222222-2222-4222-8222-222222222222";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private CustomerEntitlementRepository entitlementRepository;

    @Test
    void createsFeature() throws Exception {
        String code = uniqueCode("feature");

        HttpResponse<String> response = post(BASE + "/features",
                featureBody(code, "接口调用", "QUOTA"));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(code, data.get("code"));
        assertEquals("接口调用", data.get("name"));
        assertEquals("QUOTA", data.get("type"));
        assertNotNull(data.get("createdAt"));

        HttpResponse<String> byCode = get(BASE + "/features/" + code);
        assertEquals(200, byCode.statusCode(), byCode.body());
        assertEquals(code, dataOf(byCode.body()).get("code"));
    }

    @Test
    void duplicateFeatureReturnsConflict() throws Exception {
        String code = uniqueCode("feature");
        assertEquals(200, post(BASE + "/features",
                featureBody(code, "接口调用", "QUOTA")).statusCode());

        HttpResponse<String> response = post(BASE + "/features",
                featureBody(code, "另一个名称", "BOOLEAN"));

        assertEquals(409, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_CONFLICT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("code"));
    }

    @Test
    void invalidCodeReturnsInvalidArgument() throws Exception {
        HttpResponse<String> response = post(BASE + "/features",
                featureBody("Api_Calls", "接口调用", "QUOTA"));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("code"));
    }

    @Test
    void missingFeatureReturnsNotFound() throws Exception {
        HttpResponse<String> response = get(BASE + "/features/" + uniqueCode("missing"));

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
    }

    @Test
    void bindsPlanFeature() throws Exception {
        String code = createFeature("QUOTA");
        UUID planId = UUID.randomUUID();

        HttpResponse<String> response = post(BASE + "/plans/" + planId + "/features",
                planFeatureBody(code, 100L));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(planId.toString(), data.get("planId"));
        assertEquals(code, data.get("featureCode"));
        assertEquals(100L, numberValue(data.get("limitValue")));

        HttpResponse<String> list = get(BASE + "/plans/" + planId + "/features");
        assertEquals(200, list.statusCode(), list.body());
        List<Map<String, Object>> planFeatures = dataListOf(list.body());
        assertEquals(1, planFeatures.size());
        assertEquals(code, planFeatures.get(0).get("featureCode"));
    }

    @Test
    void duplicatePlanFeatureReturnsConflict() throws Exception {
        String code = createFeature("QUOTA");
        UUID planId = UUID.randomUUID();
        assertEquals(200, post(BASE + "/plans/" + planId + "/features",
                planFeatureBody(code, 100L)).statusCode());

        HttpResponse<String> response = post(BASE + "/plans/" + planId + "/features",
                planFeatureBody(code, 200L));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("featureCode"));
    }

    @Test
    void grantsEntitlement() throws Exception {
        String code = createFeature("QUOTA");
        UUID customerId = UUID.randomUUID();
        Instant start = Instant.now().minus(Duration.ofHours(1));
        Instant end = Instant.now().plus(Duration.ofHours(1));

        HttpResponse<String> response = post(BASE + "/entitlements/grant"
                        + "?tenantId=" + TENANT,
                grantBody(TEST_TENANT, customerId, code, 100L, start, end));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(customerId.toString(), data.get("customerId"));
        assertEquals(code, data.get("featureCode"));
        assertEquals(100L, numberValue(data.get("limitValue")));
        assertEquals(0L, numberValue(data.get("usedValue")));
        assertEquals("ACTIVE", data.get("status"));
        assertEquals(start.truncatedTo(java.time.temporal.ChronoUnit.MICROS).toString(),
                data.get("periodStart"));
        assertEquals(end.truncatedTo(java.time.temporal.ChronoUnit.MICROS).toString(),
                data.get("periodEnd"));
    }

    @Test
    void duplicateGrantReturnsConflict() throws Exception {
        String code = createFeature("QUOTA");
        UUID customerId = UUID.randomUUID();
        Instant start = Instant.now().minus(Duration.ofHours(1));
        Instant end = Instant.now().plus(Duration.ofHours(1));
        String body = grantBody(TEST_TENANT, customerId, code, 100L, start, end);
        assertEquals(200, post(BASE + "/entitlements/grant?tenantId=" + TENANT,
                body).statusCode());

        HttpResponse<String> response = post(BASE + "/entitlements/grant?tenantId=" + TENANT,
                body);

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("periodStart"));
    }

    @Test
    void grantUnknownFeatureReturnsNotFound() throws Exception {
        HttpResponse<String> response = post(BASE + "/entitlements/grant"
                        + "?tenantId=" + TENANT,
                grantBody(TEST_TENANT, UUID.randomUUID(), uniqueCode("missing"), 10L,
                        Instant.now().minus(Duration.ofHours(1)),
                        Instant.now().plus(Duration.ofHours(1))));

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
    }

    @Test
    void grantTenantMustMatchQueryParameter() throws Exception {
        String code = createFeature("QUOTA");
        HttpResponse<String> response = post(BASE + "/entitlements/grant"
                        + "?tenantId=" + OTHER_TENANT,
                grantBody(TEST_TENANT, UUID.randomUUID(), code, 10L,
                        Instant.now().minus(Duration.ofHours(1)),
                        Instant.now().plus(Duration.ofHours(1))));

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
    }

    @Test
    void paginatesEntitlementsByCustomer() throws Exception {
        String firstCode = createFeature("QUOTA");
        String secondCode = createFeature("QUOTA");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        grant(TEST_TENANT, customerId, firstCode, 10L,
                now.minus(Duration.ofHours(2)), now.plus(Duration.ofHours(1)));
        grant(TEST_TENANT, customerId, secondCode, 20L,
                now.minus(Duration.ofHours(1)), now.plus(Duration.ofHours(1)));

        HttpResponse<String> response = get(BASE + "/entitlements?customerId=" + customerId
                + "&page=0&size=1");

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("2", response.headers().firstValue("X-Total-Count").orElse(null));
        assertEquals("1", response.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals(1, dataListOf(response.body()).size());
    }

    @Test
    void openEntitlementsReturnOnlyCurrentTenantRows() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        String codeA = createFeature(tenantA, "QUOTA");
        String codeB = createFeature(tenantB, "QUOTA");
        UUID customerId = UUID.randomUUID();
        Instant start = Instant.now().minus(Duration.ofHours(1));
        Instant end = Instant.now().plus(Duration.ofHours(1));
        assertEquals(200, post(BASE + "/entitlements/grant?tenantId=" + tenantA,
                grantBody(tenantA, customerId, codeA, 100L, start, end)).statusCode());
        assertEquals(200, post(BASE + "/entitlements/grant?tenantId=" + tenantB,
                grantBody(tenantB, customerId, codeB, 200L, start, end)).statusCode());

        HttpResponse<String> asTenantA = getWithTenant(
                OPEN_BASE + "?customerId=" + customerId, tenantA);
        HttpResponse<String> asTenantB = getWithTenant(
                OPEN_BASE + "?customerId=" + customerId, tenantB);

        assertEquals(200, asTenantA.statusCode(), asTenantA.body());
        assertEquals(1, dataListOf(asTenantA.body()).size());
        assertEquals(100L, numberValue(dataListOf(asTenantA.body()).get(0).get("limitValue")));
        assertEquals(200, asTenantB.statusCode(), asTenantB.body());
        assertEquals(1, dataListOf(asTenantB.body()).size());
        assertEquals(200L, numberValue(dataListOf(asTenantB.body()).get(0).get("limitValue")));
    }

    @Test
    void openEntitlementsExcludeExpiredRows() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String code = createFeature(tenantId, "QUOTA");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        assertEquals(200, post(BASE + "/entitlements/grant?tenantId=" + tenantId,
                grantBody(tenantId, customerId,
                code, 100L, now.minusSeconds(7200), now.minusSeconds(3600))).statusCode());
        assertEquals(200, post(BASE + "/entitlements/grant?tenantId=" + tenantId,
                grantBody(tenantId, customerId,
                code, 100L, now.minusSeconds(1800), now.plusSeconds(3600))).statusCode());

        HttpResponse<String> response = getWithTenant(
                OPEN_BASE + "?customerId=" + customerId, tenantId);

        assertEquals(200, response.statusCode(), response.body());
        // 同一功能码的过期行与有效行并存时，只返回有效行
        assertEquals(1, dataListOf(response.body()).size());
        assertEquals("1", response.headers().firstValue("X-Total-Count").orElse(null));
    }

    @Test
    void openEntitlementsPaginationIsStableForEqualPeriodStarts() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        String codeA = createFeature(tenantId, "QUOTA");
        String codeB = createFeature(tenantId, "QUOTA");
        Instant start = Instant.now().minus(Duration.ofHours(1)).truncatedTo(ChronoUnit.SECONDS);
        Instant end = Instant.now().plus(Duration.ofHours(1));
        assertEquals(200, post(BASE + "/entitlements/grant?tenantId=" + tenantId,
                grantBody(tenantId, customerId, codeA, 100L, start, end)).statusCode());
        assertEquals(200, post(BASE + "/entitlements/grant?tenantId=" + tenantId,
                grantBody(tenantId, customerId, codeB, 200L, start, end)).statusCode());

        // 两行 periodStart 相同，按 size=1 分成两次请求读取必须覆盖不同权益行
        HttpResponse<String> first = getWithTenant(
                OPEN_BASE + "?customerId=" + customerId + "&page=0&size=1", tenantId);
        HttpResponse<String> second = getWithTenant(
                OPEN_BASE + "?customerId=" + customerId + "&page=1&size=1", tenantId);

        assertEquals(200, first.statusCode(), first.body());
        assertEquals(200, second.statusCode(), second.body());
        assertEquals(1, dataListOf(first.body()).size(), first.body());
        assertEquals(1, dataListOf(second.body()).size(), second.body());
        assertNotEquals(dataListOf(first.body()).get(0).get("featureCode"),
                dataListOf(second.body()).get(0).get("featureCode"), first.body() + second.body());
    }

    @Test
    void checkWithEntitlementReturnsAllowed() throws Exception {
        String code = createFeature("QUOTA");
        UUID customerId = UUID.randomUUID();
        Instant end = Instant.now().plus(Duration.ofHours(1))
                .truncatedTo(ChronoUnit.MICROS);
        grant(TEST_TENANT, customerId, code, 100L,
                Instant.now().minus(Duration.ofHours(1)), end);

        HttpResponse<String> response = post(BASE + "/entitlements/check?tenantId=" + TENANT,
                checkBody(customerId, code));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(true, data.get("allowed"));
        assertEquals(100L, numberValue(data.get("limit")));
        assertEquals(0L, numberValue(data.get("used")));
        assertEquals(100L, numberValue(data.get("remaining")));
        assertEquals(end.toString(), data.get("periodEnd"));
    }

    @Test
    void checkWithoutEntitlementReturnsNotAllowed() throws Exception {
        String code = createFeature("QUOTA");

        HttpResponse<String> response = post(BASE + "/entitlements/check?tenantId=" + TENANT,
                checkBody(UUID.randomUUID(), code));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(false, data.get("allowed"));
        assertNull(data.get("limit"));
        assertNull(data.get("remaining"));
    }

    @Test
    void consumeSucceedsAndReturnsUpdatedCheck() throws Exception {
        String code = createFeature("QUOTA");
        UUID customerId = UUID.randomUUID();
        grant(TEST_TENANT, customerId, code, 100L,
                Instant.now().minus(Duration.ofHours(1)),
                Instant.now().plus(Duration.ofHours(1)));

        HttpResponse<String> response = post(BASE + "/entitlements/consume?tenantId=" + TENANT,
                consumeBody(customerId, code, 30L));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(true, data.get("allowed"));
        assertEquals(100L, numberValue(data.get("limit")));
        assertEquals(30L, numberValue(data.get("used")));
        assertEquals(70L, numberValue(data.get("remaining")));

        HttpResponse<String> second = post(BASE + "/entitlements/consume?tenantId=" + TENANT,
                consumeBody(customerId, code, 20L));
        assertEquals(200, second.statusCode(), second.body());
        assertEquals(50L, numberValue(dataOf(second.body()).get("used")));
        assertEquals(50L, numberValue(dataOf(second.body()).get("remaining")));
    }

    @Test
    void consumeUsesEarliestExpiringEntitlementByDefault() throws Exception {
        String code = createFeature("QUOTA");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        HttpResponse<String> first = grant(TEST_TENANT, customerId, code, 100L,
                now.minus(Duration.ofHours(1)), now.plus(Duration.ofHours(1)));
        HttpResponse<String> second = grant(TEST_TENANT, customerId, code, 100L,
                now.minus(Duration.ofHours(2)), now.plus(Duration.ofHours(2)));
        UUID firstId = UUID.fromString((String) dataOf(first.body()).get("id"));
        UUID secondId = UUID.fromString((String) dataOf(second.body()).get("id"));

        HttpResponse<String> response = post(BASE + "/entitlements/consume?tenantId=" + TENANT,
                consumeBody(customerId, code, 30L));

        assertEquals(200, response.statusCode(), response.body());
        assertEquals(30L, entitlementRepository.findById(firstId).orElseThrow().getUsedValue());
        assertEquals(0L, entitlementRepository.findById(secondId).orElseThrow().getUsedValue());
    }

    @Test
    void consumeTargetsRequestedSubscription() throws Exception {
        String code = createFeature("QUOTA");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        HttpResponse<String> first = grant(TEST_TENANT, customerId, code, 100L,
                now.minus(Duration.ofHours(1)), now.plus(Duration.ofHours(1)));
        HttpResponse<String> second = grant(TEST_TENANT, customerId, code, 100L,
                now.minus(Duration.ofHours(2)), now.plus(Duration.ofHours(2)));
        UUID firstId = UUID.fromString((String) dataOf(first.body()).get("id"));
        UUID secondId = UUID.fromString((String) dataOf(second.body()).get("id"));
        assignSubscription(firstId, UUID.randomUUID());
        UUID subscriptionB = UUID.randomUUID();
        assignSubscription(secondId, subscriptionB);

        HttpResponse<String> response = post(BASE + "/entitlements/consume?tenantId=" + TENANT,
                consumeBody(customerId, code, 30L, subscriptionB));

        assertEquals(200, response.statusCode(), response.body());
        assertEquals(0L, entitlementRepository.findById(firstId).orElseThrow().getUsedValue());
        assertEquals(30L, entitlementRepository.findById(secondId).orElseThrow().getUsedValue());

        HttpResponse<String> missing = post(BASE + "/entitlements/consume?tenantId=" + TENANT,
                consumeBody(customerId, code, 10L, UUID.randomUUID()));
        assertEquals(404, missing.statusCode(), missing.body());
    }

    @Test
    void consumeOverLimitReturnsConflict() throws Exception {
        String code = createFeature("QUOTA");
        UUID customerId = UUID.randomUUID();
        grant(TEST_TENANT, customerId, code, 10L,
                Instant.now().minus(Duration.ofHours(1)),
                Instant.now().plus(Duration.ofHours(1)));

        HttpResponse<String> response = post(BASE + "/entitlements/consume?tenantId=" + TENANT,
                consumeBody(customerId, code, 11L));

        assertEquals(409, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_CONFLICT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("amount"));
    }

    @Test
    void consumeBooleanFeatureReturnsInvalidArgument() throws Exception {
        String code = createFeature("BOOLEAN");
        UUID customerId = UUID.randomUUID();
        grant(TEST_TENANT, customerId, code, null,
                Instant.now().minus(Duration.ofHours(1)),
                Instant.now().plus(Duration.ofHours(1)));

        HttpResponse<String> response = post(BASE + "/entitlements/consume?tenantId=" + TENANT,
                consumeBody(customerId, code, 1L));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("featureCode"));
    }

    @Test
    void expiredPeriodCheckIsNotAllowed() throws Exception {
        String code = createFeature("QUOTA");
        UUID customerId = UUID.randomUUID();
        HttpResponse<String> granted = grant(TEST_TENANT, customerId, code, 10L,
                Instant.now().minus(Duration.ofHours(2)),
                Instant.now().minus(Duration.ofHours(1)));
        assertEquals("EXPIRED", dataOf(granted.body()).get("status"));

        HttpResponse<String> response = post(BASE + "/entitlements/check?tenantId=" + TENANT,
                checkBody(customerId, code));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(false, data.get("allowed"));
        assertNull(data.get("limit"));
        assertNull(data.get("remaining"));
    }

    @Test
    void listsEntitlementsByCustomerInDescendingPeriodStart() throws Exception {
        String firstCode = createFeature("QUOTA");
        String secondCode = createFeature("QUOTA");
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        grant(TEST_TENANT, customerId, firstCode, 10L,
                now.minus(Duration.ofHours(2)), now.plus(Duration.ofHours(1)));
        grant(TEST_TENANT, customerId, secondCode, 20L,
                now.minus(Duration.ofHours(1)), now.plus(Duration.ofHours(1)));

        HttpResponse<String> response = get(BASE + "/entitlements?customerId=" + customerId);

        assertEquals(200, response.statusCode(), response.body());
        List<Map<String, Object>> entitlements = dataListOf(response.body());
        assertEquals(2, entitlements.size());
        assertEquals(secondCode, entitlements.get(0).get("featureCode"));
        assertEquals(firstCode, entitlements.get(1).get("featureCode"));
    }

    private String createFeature(String type) throws Exception {
        return createFeature(TEST_TENANT, type);
    }

    private String createFeature(UUID tenantId, String type) throws Exception {
        String code = uniqueCode("feature");
        HttpResponse<String> response = post(BASE + "/features"
                        + "?tenantId=" + tenantId,
                featureBody(code, "功能", type));
        assertEquals(200, response.statusCode(), response.body());
        return code;
    }

    private HttpResponse<String> grant(UUID tenantId, UUID customerId, String featureCode,
                                       Long limitValue, Instant start, Instant end)
            throws Exception {
        HttpResponse<String> response = post(BASE + "/entitlements/grant"
                        + "?tenantId=" + tenantId,
                grantBody(tenantId, customerId, featureCode, limitValue, start, end));
        assertEquals(200, response.statusCode(), response.body());
        return response;
    }

    private static String uniqueCode(String prefix) {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        return prefix + "_" + suffix;
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + withTenant(path)))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + withTenant(path)))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> getWithTenant(String path, UUID tenantId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-Tenant-Id", tenantId.toString())
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /**
     * 权益接口按租户隔离，请求统一带上当前租户。
     */
    private static String withTenant(String path) {
        if (path.contains("tenantId=")) {
            return path;
        }
        return path.contains("?") ? path + "&tenantId=" + TENANT : path + "?tenantId=" + TENANT;
    }

    private static String featureBody(String code, String name, String type) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("name", name);
        body.put("type", type);
        return MAPPER.writeValueAsString(body);
    }

    private static String planFeatureBody(String featureCode, Long limitValue) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("featureCode", featureCode);
        body.put("limitValue", limitValue);
        return MAPPER.writeValueAsString(body);
    }

    private static String grantBody(UUID tenantId, UUID customerId, String featureCode,
                                    Long limitValue, Instant start, Instant end)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("customerId", customerId.toString());
        body.put("featureCode", featureCode);
        body.put("limitValue", limitValue);
        body.put("periodStart", start.toString());
        body.put("periodEnd", end.toString());
        return MAPPER.writeValueAsString(body);
    }

    private static String checkBody(UUID customerId, String featureCode) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customerId", customerId.toString());
        body.put("featureCode", featureCode);
        return MAPPER.writeValueAsString(body);
    }

    private static String consumeBody(UUID customerId, String featureCode, Long amount)
            throws Exception {
        return consumeBody(customerId, featureCode, amount, null);
    }

    private static String consumeBody(UUID customerId, String featureCode, Long amount,
                                      UUID subscriptionId) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customerId", customerId.toString());
        body.put("featureCode", featureCode);
        body.put("amount", amount);
        if (subscriptionId != null) {
            body.put("subscriptionId", subscriptionId.toString());
        }
        return MAPPER.writeValueAsString(body);
    }

    private void assignSubscription(UUID entitlementId, UUID subscriptionId) {
        CustomerEntitlementEntity entity = entitlementRepository.findById(entitlementId)
                .orElseThrow();
        entity.setSubscriptionId(subscriptionId);
        entitlementRepository.saveAndFlush(entity);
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