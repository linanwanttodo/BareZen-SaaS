package com.barezen.saas.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.web.security.TenantMembershipResolver;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.intent.PaymentIntentRepository;
import com.barezen.saas.payment.intent.PaymentIntentStatus;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundStatus;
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
 * 支付资源租户归属校验：非成员不能读取或操作其他租户的支付意图与退款，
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
                "spring.datasource.url=jdbc:h2:mem:paymenttenant;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "management.health.rabbit.enabled=false",
                "management.endpoint.health.group.readiness.include=readinessState,db",
                "management.server.port=0",
                "barezen.payment.events-enabled=false",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.tenant-scope.enforcement-enabled=true",
                "barezen.payments.stripe.webhook-secret=whsec_test_local"
        })
class PaymentTenantIsolationTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/payments";
    private static final Map<String, Set<String>> MEMBERSHIPS = new ConcurrentHashMap<>();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private PaymentIntentRepository intentRepository;

    @Autowired
    private RefundRepository refundRepository;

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
    void nonMemberCannotCreateIntentForOtherTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String key = uniqueKey();

        HttpResponse<String> response = postJson(BASE + "/intents",
                intentBody(tenantId, UUID.randomUUID(), key), userId.toString());

        assertEquals(404, response.statusCode(), response.body());
        assertTrue(response.body().contains("COMMON_NOT_FOUND"));
        assertTrue(intentRepository.findByTenantIdAndIdempotencyKey(tenantId, key).isEmpty(),
                "被拒绝的请求不应创建支付意图");
    }

    @Test
    void memberCanCreateIntentForOwnTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        MEMBERSHIPS.put(tenantId.toString(), Set.of(userId.toString()));

        HttpResponse<String> response = postJson(BASE + "/intents",
                intentBody(tenantId, UUID.randomUUID(), uniqueKey()), userId.toString());

        assertEquals(200, response.statusCode(), response.body());
    }

    @Test
    void nonMemberCannotReadOrRefundIntent() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        PaymentIntentEntity intent = seedIntent(tenantId, PaymentIntentStatus.SUCCEEDED, 1000);

        HttpResponse<String> read = get(BASE + "/intents/" + intent.getId(), userId.toString());
        assertEquals(404, read.statusCode(), read.body());

        Map<String, Object> refund = new LinkedHashMap<>();
        refund.put("amount", 100);
        refund.put("reason", "越权退款");
        refund.put("idempotencyKey", uniqueKey());
        HttpResponse<String> refundResponse = postJson(BASE + "/intents/" + intent.getId()
                + "/refunds", MAPPER.writeValueAsString(refund), userId.toString());

        assertEquals(404, refundResponse.statusCode(), refundResponse.body());
        assertEquals(0, refundRepository.findAll().stream()
                .filter(item -> intent.getId().equals(item.getPaymentIntentId()))
                .count(), "被拒绝的请求不应创建退款记录");
    }

    @Test
    void nonMemberCannotReadOrRetryOtherTenantRefund() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        PaymentIntentEntity intent = seedIntent(tenantId, PaymentIntentStatus.SUCCEEDED, 1000);
        RefundEntity refund = seedRefund(tenantId, intent.getId(), RefundStatus.FAILED);

        HttpResponse<String> read = get(BASE + "/refunds/" + refund.getId(), userId.toString());
        assertEquals(404, read.statusCode(), read.body());

        HttpResponse<String> retry = postJson(BASE + "/refunds/" + refund.getId() + "/retry",
                "", userId.toString());
        assertEquals(404, retry.statusCode(), retry.body());
        assertEquals(RefundStatus.FAILED, refundRepository.findById(refund.getId())
                .orElseThrow().getStatus(), "被拒绝的重试不应改变退款状态");
    }

    @Test
    void memberCanReadRefundAndIntent() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        MEMBERSHIPS.put(tenantId.toString(), Set.of(userId.toString()));
        PaymentIntentEntity intent = seedIntent(tenantId, PaymentIntentStatus.SUCCEEDED, 1000);
        RefundEntity refund = seedRefund(tenantId, intent.getId(), RefundStatus.FAILED);

        assertEquals(200, get(BASE + "/intents/" + intent.getId(), userId.toString()).statusCode());
        assertEquals(200, get(BASE + "/refunds/" + refund.getId(), userId.toString()).statusCode());
    }

    @Test
    void listIntentsFiltersOutOtherTenantRecords() throws Exception {
        UUID allowedTenant = UUID.randomUUID();
        UUID otherTenant = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        MEMBERSHIPS.put(allowedTenant.toString(), Set.of(userId.toString()));
        PaymentIntentEntity visible = seedIntent(allowedTenant, customerId,
                PaymentIntentStatus.SUCCEEDED, 1000);
        seedIntent(otherTenant, customerId, PaymentIntentStatus.SUCCEEDED, 2000);

        HttpResponse<String> response = get(BASE + "/intents?customerId=" + customerId,
                userId.toString());

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> envelope = MAPPER.readValue(response.body(),
                MAPPER.getTypeFactory().constructType(Map.class));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) envelope.get("data");
        assertEquals(1, items.size(), "列表只能包含调用者可访问租户的记录");
        assertEquals(visible.getId().toString(), items.get(0).get("id"));
        assertEquals("1", response.headers().firstValue("X-Total-Count").orElse(null));
    }

    @Test
    void nonMemberCannotReadTenantPaymentStatsOrTrends() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        assertEquals(404, get(BASE + "/tenants/" + tenantId + "/stats",
                userId.toString()).statusCode());
        assertEquals(404, get(BASE + "/tenants/" + tenantId + "/trends",
                userId.toString()).statusCode());
    }

    @Test
    void memberCanReadTenantPaymentStatsAndTrends() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        MEMBERSHIPS.put(tenantId.toString(), Set.of(userId.toString()));

        assertEquals(200, get(BASE + "/tenants/" + tenantId + "/stats",
                userId.toString()).statusCode());
        assertEquals(200, get(BASE + "/tenants/" + tenantId + "/trends",
                userId.toString()).statusCode());
    }

    @Test
    void platformAdminCanAccessOtherTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        PaymentIntentEntity intent = seedIntent(tenantId, PaymentIntentStatus.SUCCEEDED, 1000);
        UUID adminId = UUID.randomUUID();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort
                        + BASE + "/intents/" + intent.getId()))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-User-Id", adminId.toString())
                .header("X-BareZen-Roles", "PLATFORM_ADMIN")
                .GET()
                .build();
        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode(), response.body());
    }

    private PaymentIntentEntity seedIntent(UUID tenantId, PaymentIntentStatus status, long amount) {
        return seedIntent(tenantId, UUID.randomUUID(), status, amount);
    }

    private PaymentIntentEntity seedIntent(UUID tenantId, UUID customerId,
                                           PaymentIntentStatus status, long amount) {
        Instant now = Instant.now();
        PaymentIntentEntity intent = new PaymentIntentEntity();
        intent.setId(UUID.randomUUID());
        intent.setTenantId(tenantId);
        intent.setCustomerId(customerId);
        intent.setAmount(amount);
        intent.setCurrency("CNY");
        intent.setStatus(status);
        intent.setProvider("manual");
        intent.setIdempotencyKey(uniqueKey());
        intent.setCreatedAt(now);
        intent.setUpdatedAt(now);
        return intentRepository.saveAndFlush(intent);
    }

    private RefundEntity seedRefund(UUID tenantId, UUID intentId, RefundStatus status) {
        Instant now = Instant.now();
        RefundEntity refund = new RefundEntity();
        refund.setId(UUID.randomUUID());
        refund.setTenantId(tenantId);
        refund.setPaymentIntentId(intentId);
        refund.setAmount(100);
        refund.setReason("测试退款");
        refund.setIdempotencyKey(uniqueKey());
        refund.setStatus(status);
        refund.setRetryCount(0);
        refund.setLastError(status == RefundStatus.FAILED ? "渠道失败" : null);
        refund.setCreatedAt(now);
        return refundRepository.saveAndFlush(refund);
    }

    private String intentBody(UUID tenantId, UUID customerId, String key) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("customerId", customerId.toString());
        body.put("amount", 1000);
        body.put("currency", "CNY");
        body.put("idempotencyKey", key);
        return MAPPER.writeValueAsString(body);
    }

    private HttpResponse<String> postJson(String path, String body, String userId)
            throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-BareZen-User-Id", userId)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path, String userId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("X-BareZen-User-Id", userId)
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String uniqueKey() {
        return "key-" + UUID.randomUUID();
    }
}
