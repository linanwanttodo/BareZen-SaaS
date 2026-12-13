package com.barezen.saas.subscription;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.subscription.checkout.CheckoutSessionEntity;
import com.barezen.saas.subscription.checkout.CheckoutSessionRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 托管结账公开流程接口测试。
 *
 * <p>订阅服务使用真实端口与 H2 内存库；Catalog 与 Payment 用本机随机端口的
 * HttpServer 桩替代，覆盖成功、幂等、过期与依赖不可用。</p>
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
                "spring.datasource.url=jdbc:h2:mem:checkoutapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.subscription.events-enabled=false"
        })
class CheckoutApiTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String SUBSCRIPTION_BASE = "/internal-api/v1/subscriptions";
    private static final String CHECKOUT_BASE = "/internal-api/v1/checkout";
    private static final UUID UNAVAILABLE_PRICE_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID INACTIVE_PRICE_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final long CATALOG_AMOUNT = 9900L;
    private static final String CATALOG_CURRENCY = "CNY";

    private static final Map<String, Map<String, Object>> PAYMENT_INTENTS =
            new ConcurrentHashMap<>();
    private static final AtomicInteger CREATE_CALLS = new AtomicInteger();
    private static final AtomicInteger CONFIRM_CALLS = new AtomicInteger();
    private static final AtomicReference<Map<String, Object>> LAST_CREATE_BODY =
            new AtomicReference<>();
    private static final AtomicReference<String> LAST_LOOKUP_TENANT =
            new AtomicReference<>();

    private static final HttpServer CATALOG_SERVER = startCatalogServer();
    private static final HttpServer PAYMENT_SERVER = startPaymentServer();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private CheckoutSessionRepository checkoutSessionRepository;

    @DynamicPropertySource
    static void clientProperties(DynamicPropertyRegistry registry) {
        registry.add("barezen.clients.catalog.base-url",
                () -> "http://127.0.0.1:" + CATALOG_SERVER.getAddress().getPort());
        registry.add("barezen.clients.payment.base-url",
                () -> "http://127.0.0.1:" + PAYMENT_SERVER.getAddress().getPort());
    }

    @AfterAll
    static void stopStubs() {
        CATALOG_SERVER.stop(0);
        PAYMENT_SERVER.stop(0);
    }

    @BeforeEach
    void resetCounters() {
        CREATE_CALLS.set(0);
        CONFIRM_CALLS.set(0);
        LAST_CREATE_BODY.set(null);
        LAST_LOOKUP_TENANT.set(null);
    }

    @Test
    void getOpenSessionReturnsSafeView() throws Exception {
        Fixture fixture = newCheckoutSession(UUID.randomUUID(), UUID.randomUUID());

        HttpResponse<String> response = get(CHECKOUT_BASE + "/sessions/" + fixture.sessionId());

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals(fixture.sessionId(), data.get("sessionId"));
        assertEquals("OPEN", data.get("status"));
        assertEquals(fixture.email(), data.get("customerEmail"));
        assertEquals("专业版产品", data.get("productName"));
        assertEquals("专业版月付", data.get("planName"));
        assertEquals(CATALOG_AMOUNT, ((Number) data.get("amount")).longValue());
        assertEquals(CATALOG_CURRENCY, data.get("currency"));
        assertEquals("MONTH", data.get("billingInterval"));
        assertEquals(1, data.get("intervalCount"));
        assertEquals("https://example.com/success", data.get("successUrl"));
        assertEquals("https://example.com/cancel", data.get("cancelUrl"));
        assertNull(data.get("subscriptionId"));
        assertNull(data.get("completedAt"));
        assertFalse(response.body().contains("tenantId"));
        assertFalse(response.body().contains("customerId"));
        assertFalse(response.body().contains("planId"));
        assertFalse(response.body().contains("priceId"));
        assertFalse(response.body().contains("paymentReference"));
        assertFalse(response.body().contains(fixture.tenantId().toString()));
        assertFalse(response.body().contains(fixture.customerId()));
    }

    @Test
    void payCreatesActiveSubscriptionAndReturnsSuccessUrl() throws Exception {
        Fixture fixture = newCheckoutSession(UUID.randomUUID(), UUID.randomUUID());

        HttpResponse<String> response = post(
                CHECKOUT_BASE + "/sessions/" + fixture.sessionId() + "/pay",
                "{\"providerReference\":\"provider-123\"}");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("subscriptionId"));
        assertEquals("ACTIVE", data.get("status"));
        assertEquals("https://example.com/success", data.get("successUrl"));
        assertEquals(1, CREATE_CALLS.get());
        assertEquals(1, CONFIRM_CALLS.get());
        assertEquals(fixture.tenantId().toString(), LAST_LOOKUP_TENANT.get(),
                "按幂等键查询支付意图必须携带会话租户");

        HttpResponse<String> subscription = get(SUBSCRIPTION_BASE + "/subscriptions/"
                + data.get("subscriptionId"));
        assertEquals(200, subscription.statusCode(), subscription.body());
        assertEquals("ACTIVE", dataOf(subscription.body()).get("status"));
    }

    @Test
    void repeatedPayReturnsSameSubscriptionWithoutSecondConfirmation() throws Exception {
        Fixture fixture = newCheckoutSession(UUID.randomUUID(), UUID.randomUUID());

        Map<String, Object> first = dataOf(post(
                CHECKOUT_BASE + "/sessions/" + fixture.sessionId() + "/pay", "{}").body());
        Map<String, Object> second = dataOf(post(
                CHECKOUT_BASE + "/sessions/" + fixture.sessionId() + "/pay", "{}").body());

        assertEquals(first.get("subscriptionId"), second.get("subscriptionId"));
        assertEquals("ACTIVE", second.get("status"));
        assertEquals(1, CREATE_CALLS.get());
        assertEquals(1, CONFIRM_CALLS.get());
    }

    @Test
    void amountAndCurrencyComeFromCatalogNotRequest() throws Exception {
        Fixture fixture = newCheckoutSession(UUID.randomUUID(), UUID.randomUUID());

        HttpResponse<String> response = post(
                CHECKOUT_BASE + "/sessions/" + fixture.sessionId() + "/pay",
                "{\"providerReference\":\"provider-amount\",\"amount\":1,\"currency\":\"USD\"}");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> createBody = LAST_CREATE_BODY.get();
        assertNotNull(createBody, "支付服务没有收到创建支付意图请求");
        assertEquals(CATALOG_AMOUNT, ((Number) createBody.get("amount")).longValue());
        assertEquals(CATALOG_CURRENCY, createBody.get("currency"));
    }

    @Test
    void expiredOpenSessionReturnsConflict() throws Exception {
        Fixture fixture = newCheckoutSession(UUID.randomUUID(), UUID.randomUUID());
        CheckoutSessionEntity session = checkoutSessionRepository
                .findById(UUID.fromString(fixture.sessionId()))
                .orElseThrow();
        session.setExpiresAt(Instant.now().minusSeconds(60));
        checkoutSessionRepository.saveAndFlush(session);

        HttpResponse<String> fetched = get(CHECKOUT_BASE + "/sessions/" + fixture.sessionId());
        HttpResponse<String> paid = post(
                CHECKOUT_BASE + "/sessions/" + fixture.sessionId() + "/pay", "{}");

        assertEquals(409, fetched.statusCode(), fetched.body());
        assertEquals("COMMON_CONFLICT", errorOf(fetched.body()).get("code"));
        assertTrue(detailsOf(errorOf(fetched.body())).containsKey("status"));
        assertEquals(409, paid.statusCode(), paid.body());
        assertEquals("COMMON_CONFLICT", errorOf(paid.body()).get("code"));
        assertEquals(0, CREATE_CALLS.get());
    }

    @Test
    void catalogUnavailableReturnsServiceUnavailable() throws Exception {
        Fixture fixture = newCheckoutSession(UUID.randomUUID(), UNAVAILABLE_PRICE_ID);

        HttpResponse<String> fetched = get(CHECKOUT_BASE + "/sessions/" + fixture.sessionId());
        HttpResponse<String> paid = post(
                CHECKOUT_BASE + "/sessions/" + fixture.sessionId() + "/pay", "{}");

        assertEquals(503, fetched.statusCode(), fetched.body());
        assertEquals("COMMON_SERVICE_UNAVAILABLE", errorOf(fetched.body()).get("code"));
        assertEquals(503, paid.statusCode(), paid.body());
        assertEquals("COMMON_SERVICE_UNAVAILABLE", errorOf(paid.body()).get("code"));
        assertEquals(0, CREATE_CALLS.get());
    }

    @Test
    void inactiveCatalogCannotBePaid() throws Exception {
        Fixture fixture = newCheckoutSession(UUID.randomUUID(), INACTIVE_PRICE_ID);

        HttpResponse<String> response = post(
                CHECKOUT_BASE + "/sessions/" + fixture.sessionId() + "/pay", "{}");

        assertEquals(409, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_CONFLICT", error.get("code"));
        assertEquals("商品当前不可购买", error.get("message"));
        assertEquals(0, CREATE_CALLS.get());
    }

    @Test
    void completedSessionQueryReturnsSubscriptionId() throws Exception {
        Fixture fixture = newCheckoutSession(UUID.randomUUID(), UUID.randomUUID());
        Map<String, Object> paid = dataOf(post(
                CHECKOUT_BASE + "/sessions/" + fixture.sessionId() + "/pay", "{}").body());

        HttpResponse<String> response = get(CHECKOUT_BASE + "/sessions/" + fixture.sessionId());

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("COMPLETED", data.get("status"));
        assertEquals(paid.get("subscriptionId"), data.get("subscriptionId"));
        assertNotNull(data.get("completedAt"));
        assertFalse(response.body().contains("tenantId"));
        assertFalse(response.body().contains("customerId"));
        assertFalse(response.body().contains("planId"));
        assertFalse(response.body().contains("priceId"));
        assertFalse(response.body().contains("paymentReference"));
    }

    @Test
    void unknownAndMalformedSessionReturnNotFoundAndBadRequest() throws Exception {
        HttpResponse<String> unknown = get(CHECKOUT_BASE + "/sessions/" + UUID.randomUUID());
        HttpResponse<String> malformed = get(CHECKOUT_BASE + "/sessions/not-a-uuid");
        HttpResponse<String> unknownPay = post(
                CHECKOUT_BASE + "/sessions/" + UUID.randomUUID() + "/pay", "{}");

        assertEquals(404, unknown.statusCode(), unknown.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(unknown.body()).get("code"));
        assertEquals(400, malformed.statusCode(), malformed.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(malformed.body()).get("code"));
        assertEquals(404, unknownPay.statusCode(), unknownPay.body());
    }

    private record Fixture(String sessionId,
                           String customerId,
                           UUID tenantId,
                           String email) {
    }

    private Fixture newCheckoutSession(UUID planId, UUID priceId) throws Exception {
        UUID tenantId = UUID.randomUUID();
        String email = uniqueEmail();
        String customerId = createCustomer(tenantId, email);
        String sessionId = createCheckoutSession(tenantId, customerId, planId, priceId);
        return new Fixture(sessionId, customerId, tenantId, email);
    }

    private String createCustomer(UUID tenantId, String email) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("email", email);
        body.put("name", "结账客户");
        HttpResponse<String> response = post(SUBSCRIPTION_BASE + "/customers",
                MAPPER.writeValueAsString(body));
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private String createCheckoutSession(UUID tenantId, String customerId, UUID planId,
                                         UUID priceId) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("customerId", customerId);
        body.put("planId", planId.toString());
        body.put("priceId", priceId.toString());
        body.put("successUrl", "https://example.com/success");
        body.put("cancelUrl", "https://example.com/cancel");
        HttpResponse<String> response = post(SUBSCRIPTION_BASE + "/checkout-sessions",
                MAPPER.writeValueAsString(body));
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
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

    private static String uniqueEmail() {
        return "checkout-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12)
                + "@example.com";
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = parse(body);
        Map<String, Object> data = mapOf(root.get("data"));
        assertNotNull(data, "响应缺少 data: " + body);
        return data;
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

    private static Map<String, Object> parse(String body) {
        return MAPPER.readValue(body, new TypeReference<Map<String, Object>>() {
        });
    }

    private static HttpServer startCatalogServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/internal-api/v1/catalog/checkout-detail",
                    CheckoutApiTest::handleCatalogDetail);
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException("Catalog 桩启动失败", exception);
        }
    }

    private static void handleCatalogDetail(HttpExchange exchange) throws IOException {
        Map<String, String> query = queryOf(exchange.getRequestURI().getRawQuery());
        String planId = query.get("planId");
        String priceId = query.get("priceId");
        if (UNAVAILABLE_PRICE_ID.toString().equals(priceId)) {
            writeJson(exchange, 500, errorEnvelope("COMMON_INTERNAL_ERROR", "目录服务内部错误"));
            return;
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("productId", UUID.randomUUID().toString());
        detail.put("productName", "专业版产品");
        detail.put("planId", planId);
        detail.put("planName", "专业版月付");
        detail.put("billingInterval", "MONTH");
        detail.put("intervalCount", 1);
        detail.put("priceId", priceId);
        detail.put("unitAmount", CATALOG_AMOUNT);
        detail.put("currency", CATALOG_CURRENCY);
        detail.put("active", !INACTIVE_PRICE_ID.toString().equals(priceId));
        writeJson(exchange, 200, envelope(detail));
    }

    private static HttpServer startPaymentServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/internal-api/v1/payments/", CheckoutApiTest::handlePayment);
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException("Payment 桩启动失败", exception);
        }
    }

    private static void handlePayment(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        if ("GET".equals(method) && path.equals("/internal-api/v1/payments/intents")) {
            Map<String, String> query = queryOf(exchange.getRequestURI().getRawQuery());
            String tenantId = query.get("tenantId");
            if (tenantId == null || tenantId.isBlank()) {
                // 幂等键只在租户内唯一：缺少租户的查询必须被拒绝
                writeJson(exchange, 400, errorEnvelope("COMMON_INVALID_ARGUMENT",
                        "租户 ID 不能为空"));
                return;
            }
            LAST_LOOKUP_TENANT.set(tenantId);
            String idempotencyKey = query.get("idempotencyKey");
            Map<String, Object> intent = PAYMENT_INTENTS.get(idempotencyKey);
            if (intent == null) {
                writeJson(exchange, 404, errorEnvelope("COMMON_NOT_FOUND", "支付意图不存在"));
                return;
            }
            if (!tenantId.equals(String.valueOf(intent.get("tenantId")))) {
                writeJson(exchange, 404, errorEnvelope("COMMON_NOT_FOUND", "支付意图不存在"));
                return;
            }
            writeJson(exchange, 200, envelope(intent));
            return;
        }
        if ("POST".equals(method) && path.equals("/internal-api/v1/payments/intents")) {
            Map<String, Object> body = MAPPER.readValue(exchange.getRequestBody(),
                    new TypeReference<Map<String, Object>>() {
                    });
            LAST_CREATE_BODY.set(body);
            CREATE_CALLS.incrementAndGet();
            String idempotencyKey = (String) body.get("idempotencyKey");
            Map<String, Object> intent = PAYMENT_INTENTS.computeIfAbsent(idempotencyKey,
                    key -> newIntent(body));
            writeJson(exchange, 200, envelope(intent));
            return;
        }
        if ("POST".equals(method) && path.matches("/internal-api/v1/payments/intents/[^/]+/confirm")) {
            CONFIRM_CALLS.incrementAndGet();
            String intentId = path.split("/")[5];
            Map<String, Object> intent = PAYMENT_INTENTS.values().stream()
                    .filter(item -> intentId.equals(item.get("id")))
                    .findFirst()
                    .orElse(null);
            if (intent == null) {
                writeJson(exchange, 404, errorEnvelope("COMMON_NOT_FOUND", "支付意图不存在"));
                return;
            }
            intent.put("status", "SUCCEEDED");
            intent.put("updatedAt", Instant.now().toString());
            writeJson(exchange, 200, envelope(intent));
            return;
        }
        writeJson(exchange, 404, errorEnvelope("COMMON_NOT_FOUND", "接口不存在"));
    }

    private static Map<String, Object> newIntent(Map<String, Object> body) {
        Map<String, Object> intent = new LinkedHashMap<>();
        intent.put("id", UUID.randomUUID().toString());
        intent.put("tenantId", body.get("tenantId"));
        intent.put("customerId", body.get("customerId"));
        intent.put("subscriptionId", null);
        intent.put("amount", body.get("amount"));
        intent.put("currency", body.get("currency"));
        intent.put("status", "REQUIRES_CONFIRMATION");
        intent.put("provider", "manual");
        intent.put("description", body.get("description"));
        intent.put("createdAt", Instant.now().toString());
        intent.put("updatedAt", Instant.now().toString());
        return intent;
    }

    private static Map<String, String> queryOf(String rawQuery) {
        Map<String, String> query = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return query;
        }
        for (String pair : rawQuery.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = parts.length > 1
                    ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            query.put(key, value);
        }
        return query;
    }

    private static Map<String, Object> envelope(Object data) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("data", data);
        body.put("error", null);
        return body;
    }

    private static Map<String, Object> errorEnvelope(String code, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        error.put("traceId", null);
        error.put("timestamp", Instant.now().toString());
        error.put("details", Map.of());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("data", null);
        body.put("error", error);
        return body;
    }

    private static void writeJson(HttpExchange exchange, int status, Map<String, Object> body)
            throws IOException {
        byte[] bytes = MAPPER.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}