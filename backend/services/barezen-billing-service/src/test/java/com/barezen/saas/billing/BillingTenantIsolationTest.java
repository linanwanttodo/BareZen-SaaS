package com.barezen.saas.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.billing.invoice.InvoiceRepository;
import com.barezen.saas.common.web.security.TenantMembershipResolver;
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
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 账单资源租户归属校验：非成员不能读取或操作其他租户账单，
 * 列表按调用者可访问的租户过滤，管理员放行。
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
                "spring.datasource.url=jdbc:h2:mem:billingtenant;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "management.health.rabbit.enabled=false",
                "management.endpoint.health.group.readiness.include=readinessState,db",
                "barezen.billing.events-enabled=false",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.tenant-scope.enforcement-enabled=true"
        })
class BillingTenantIsolationTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/billing";
    private static final Map<String, Set<String>> MEMBERSHIPS = new ConcurrentHashMap<>();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private InvoiceRepository invoiceRepository;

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
    void nonMemberCannotCreateInvoiceForOtherTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        HttpResponse<String> response = postJson(BASE + "/invoices",
                invoiceBody(tenantId, customerId), userId.toString());

        assertEquals(404, response.statusCode(), response.body());
        assertTrue(response.body().contains("COMMON_NOT_FOUND"));
        assertEquals(0, invoiceRepository.findByCustomerIdOrderByCreatedAtDesc(customerId).size(),
                "被拒绝的请求不应创建账单");
    }

    @Test
    void nonMemberCannotReadOrMutateOtherTenantInvoice() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String invoiceId = createInvoice(tenantId, customerId);
        addLine(invoiceId, "基础订阅", 1000L);
        String number = finalizeInvoice(invoiceId);

        assertEquals(404, get(BASE + "/invoices/" + invoiceId, userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/invoices?number=" + number, userId.toString()).statusCode());

        HttpResponse<String> add = postJson(BASE + "/invoices/" + invoiceId + "/lines",
                lineBody("越权追加", 1, 100L), userId.toString());
        assertEquals(404, add.statusCode(), add.body());
        assertEquals(1, linesOf(invoiceId).size(), "被拒绝的请求不应添加明细");

        String lineId = (String) linesOf(invoiceId).get(0).get("id");
        HttpResponse<String> delete = send("DELETE",
                BASE + "/invoices/" + invoiceId + "/lines/" + lineId, null, userId.toString());
        assertEquals(404, delete.statusCode(), delete.body());
        assertEquals(1, linesOf(invoiceId).size(), "被拒绝的请求不应删除明细");

        HttpResponse<String> pay = postJson(BASE + "/invoices/" + invoiceId + "/mark-paid",
                MAPPER.writeValueAsString(Map.of("amount", 100L)), userId.toString());
        assertEquals(404, pay.statusCode(), pay.body());
        assertEquals(0, ((Number) dataOf(get(BASE + "/invoices/" + invoiceId, null).body())
                .get("amountPaid")).longValue());

        HttpResponse<String> voidResponse = postJson(BASE + "/invoices/" + invoiceId + "/void",
                "", userId.toString());
        assertEquals(404, voidResponse.statusCode(), voidResponse.body());
        assertEquals("OPEN", dataOf(get(BASE + "/invoices/" + invoiceId, null).body())
                .get("status"));
    }

    @Test
    void nonMemberCannotFinalizeOtherTenantInvoice() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String invoiceId = createInvoice(tenantId, customerId);
        addLine(invoiceId, "基础订阅", 1000L);

        HttpResponse<String> response = postJson(BASE + "/invoices/" + invoiceId + "/finalize",
                "", userId.toString());

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("DRAFT", dataOf(get(BASE + "/invoices/" + invoiceId, null).body())
                .get("status"));
    }

    @Test
    void memberCanReadAndMutateOwnTenantInvoice() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        MEMBERSHIPS.put(tenantId.toString(), Set.of(userId.toString()));
        String invoiceId = createInvoice(tenantId, customerId);

        HttpResponse<String> add = postJson(BASE + "/invoices/" + invoiceId + "/lines",
                lineBody("基础订阅", 2, 500L), userId.toString());
        assertEquals(200, add.statusCode(), add.body());
        HttpResponse<String> finalizeResponse = postJson(
                BASE + "/invoices/" + invoiceId + "/finalize", "", userId.toString());
        assertEquals(200, finalizeResponse.statusCode(), finalizeResponse.body());
        assertEquals(200, get(BASE + "/invoices/" + invoiceId, userId.toString()).statusCode());
    }

    @Test
    void listInvoicesByCustomerFiltersOutOtherTenantRecords() throws Exception {
        UUID allowedTenant = UUID.randomUUID();
        UUID otherTenant = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        MEMBERSHIPS.put(allowedTenant.toString(), Set.of(userId.toString()));
        String visibleId = createInvoice(allowedTenant, customerId);
        createInvoice(otherTenant, customerId);

        HttpResponse<String> response = get(BASE + "/invoices?customerId=" + customerId,
                userId.toString());

        assertEquals(200, response.statusCode(), response.body());
        List<Map<String, Object>> items = dataListOf(response.body());
        assertEquals(1, items.size(), "列表只能包含调用者可访问租户的记录");
        assertEquals(visibleId, items.get(0).get("id"));
        assertEquals("1", response.headers().firstValue("X-Total-Count").orElse(null));
    }

    @Test
    void platformAdminCanAccessOtherTenantInvoice() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String invoiceId = createInvoice(tenantId, UUID.randomUUID());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + BASE
                        + "/invoices/" + invoiceId))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-User-Id", UUID.randomUUID().toString())
                .header("X-BareZen-Roles", "PLATFORM_ADMIN")
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode(), response.body());
    }

    private String createInvoice(UUID tenantId, UUID customerId) throws Exception {
        HttpResponse<String> response = postJson(BASE + "/invoices",
                invoiceBody(tenantId, customerId), null);
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private void addLine(String invoiceId, String description, long unitAmount) throws Exception {
        HttpResponse<String> response = postJson(BASE + "/invoices/" + invoiceId + "/lines",
                lineBody(description, 1, unitAmount), null);
        assertEquals(200, response.statusCode(), response.body());
    }

    private String finalizeInvoice(String invoiceId) throws Exception {
        HttpResponse<String> response = postJson(BASE + "/invoices/" + invoiceId + "/finalize",
                "", null);
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("number");
    }

    private List<Map<String, Object>> linesOf(String invoiceId) throws Exception {
        HttpResponse<String> response = get(BASE + "/invoices/" + invoiceId, null);
        return mapListValue(dataOf(response.body()).get("lines"));
    }

    private String invoiceBody(UUID tenantId, UUID customerId) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("customerId", customerId.toString());
        body.put("currency", "CNY");
        body.put("periodStart", "2026-03-01T00:00:00Z");
        body.put("periodEnd", "2026-04-01T00:00:00Z");
        body.put("dueAt", "2026-03-15T00:00:00Z");
        return MAPPER.writeValueAsString(body);
    }

    private static String lineBody(String description, int quantity, long unitAmount)
            throws Exception {
        return MAPPER.writeValueAsString(Map.of(
                "description", description,
                "quantity", quantity,
                "unitAmount", unitAmount));
    }

    private HttpResponse<String> get(String path, String userId) throws Exception {
        return send("GET", path, null, userId);
    }

    private HttpResponse<String> postJson(String path, String body, String userId)
            throws Exception {
        return send("POST", path, body, userId);
    }

    private HttpResponse<String> send(String method, String path, String body, String userId)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json");
        if (userId != null) {
            builder.header("X-BareZen-User-Id", userId);
        }
        if ("GET".equals(method)) {
            builder.GET();
        } else if ("DELETE".equals(method)) {
            builder.DELETE();
        } else {
            builder.method(method, HttpRequest.BodyPublishers.ofString(
                    body == null ? "" : body));
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = MAPPER.readValue(body,
                MAPPER.getTypeFactory().constructMapType(LinkedHashMap.class,
                        String.class, Object.class));
        return mapValue(root, "data");
    }

    private static List<Map<String, Object>> dataListOf(String body) {
        Map<String, Object> root = MAPPER.readValue(body,
                MAPPER.getTypeFactory().constructMapType(LinkedHashMap.class,
                        String.class, Object.class));
        return mapListValue(root.get("data"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapValue(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value instanceof Map<?, ?> ? (Map<String, Object>) value : Map.of();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapListValue(Object value) {
        return value instanceof List<?> ? (List<Map<String, Object>>) value : List.of();
    }
}
