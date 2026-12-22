package com.barezen.saas.webhook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.webhook.delivery.DeliveryResult;
import com.barezen.saas.webhook.delivery.EndpointTarget;
import com.barezen.saas.webhook.delivery.WebhookSender;
import com.barezen.saas.webhook.endpoint.WebhookEndpointEntity;
import com.barezen.saas.webhook.endpoint.WebhookEndpointRepository;
import com.barezen.saas.webhook.service.WebhookSecretBackfill;
import com.barezen.saas.webhook.service.WebhookSecretCipher;
import com.barezen.saas.webhook.service.WebhookService;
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
import java.util.concurrent.CopyOnWriteArrayList;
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
 * Webhook 真实端口接口测试。
 *
 * <p>使用 H2 内存库并由 JPA 建表，Flyway 在测试中关闭；投递由 FakeWebhookSender
 * 完成，不发起网络请求。</p>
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
                "spring.datasource.url=jdbc:h2:mem:webhookapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.webhook.events-enabled=false",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "barezen.webhook.allow-private-targets=false",
                "barezen.webhook.secret-encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
        })
class WebhookApiTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/webhooks";
    private static final String SECRET = "0123456789abcdef";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private WebhookService webhookService;

    @Autowired
    private FakeWebhookSender fakeSender;

    @Autowired
    private WebhookEndpointRepository endpointRepository;

    @Autowired
    private WebhookSecretCipher secretCipher;

    @Autowired
    private WebhookSecretBackfill secretBackfill;

    @BeforeEach
    void resetSender() {
        fakeSender.reset();
    }

    @Test
    void registersEndpointAndMasksSecret() throws Exception {
        UUID tenantId = UUID.randomUUID();
        HttpResponse<String> response = post(BASE + "/endpoints",
                endpointBody(tenantId, "https://example.com/hooks/orders",
                        SECRET, List.of("order.created")));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(tenantId.toString(), data.get("tenantId"));
        assertEquals("https://example.com/hooks/orders", data.get("url"));
        assertEquals("ACTIVE", data.get("status"));
        assertNotEquals(SECRET, data.get("secret"));
        assertTrue(String.valueOf(data.get("secret")).contains("*"));
        assertFalse(response.body().contains(SECRET));
        assertEquals(List.of("order.created"), data.get("events"));
    }

    @Test
    void storesEndpointSecretEncryptedAndBackfillsLegacyPlaintext() throws Exception {
        UUID tenantId = UUID.randomUUID();
        HttpResponse<String> response = post(BASE + "/endpoints",
                endpointBody(tenantId, "https://example.com/hooks/" + UUID.randomUUID(),
                        SECRET, List.of("order.created")));
        assertEquals(200, response.statusCode(), response.body());
        UUID endpointId = UUID.fromString(String.valueOf(dataOf(response.body()).get("id")));

        WebhookEndpointEntity stored = endpointRepository.findById(endpointId).orElseThrow();
        assertTrue(stored.getSecret().startsWith("enc:v1:"), "数据库中应保存密文");
        assertNotEquals(SECRET, stored.getSecret());
        assertFalse(stored.getSecret().contains(SECRET));
        assertEquals(SECRET, secretCipher.decrypt(stored.getSecret()));

        UUID legacyId = UUID.randomUUID();
        Instant now = Instant.now();
        WebhookEndpointEntity legacy = new WebhookEndpointEntity();
        legacy.setId(legacyId);
        legacy.setTenantId(tenantId);
        legacy.setUrl("https://example.com/hooks/legacy");
        legacy.setSecret("legacy-plaintext-secret");
        legacy.setEvents("order.created");
        legacy.setStatus("ACTIVE");
        legacy.setCreatedAt(now);
        legacy.setUpdatedAt(now);
        endpointRepository.saveAndFlush(legacy);

        assertTrue(secretBackfill.backfillLegacySecrets() >= 1);
        WebhookEndpointEntity migrated = endpointRepository.findById(legacyId).orElseThrow();
        assertTrue(migrated.getSecret().startsWith("enc:v1:"));
        assertEquals("legacy-plaintext-secret", secretCipher.decrypt(migrated.getSecret()));
    }

    @Test
    void invalidUrlReturnsInvalidArgument() throws Exception {
        HttpResponse<String> response = post(BASE + "/endpoints",
                endpointBody(UUID.randomUUID(), "ftp://example.com/hook",
                        SECRET, List.of("order.created")));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("url"));
    }

    @Test
    void invalidEventsReturnsInvalidArgument() throws Exception {
        HttpResponse<String> response = post(BASE + "/endpoints",
                endpointBody(UUID.randomUUID(), "https://example.com/hook",
                        SECRET, List.of("Not An Event")));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("events"));
    }

    @Test
    void duplicateEventIdIsIdempotent() throws Exception {
        UUID endpointId = createEndpoint();
        String eventId = uniqueEventId();
        String body = deliveryBody(endpointId, eventId, "order.created",
                "{\"orderId\":\"A1\"}");

        HttpResponse<String> first = post(BASE + "/deliveries", body);
        HttpResponse<String> second = post(BASE + "/deliveries", body);

        assertEquals(200, first.statusCode(), first.body());
        assertEquals(200, second.statusCode(), second.body());
        assertEquals(dataOf(first.body()).get("id"), dataOf(second.body()).get("id"));
        assertEquals(1, fakeSender.sendCount());
    }

    @Test
    void deliverySucceeds() throws Exception {
        UUID endpointId = createEndpoint();

        HttpResponse<String> response = post(BASE + "/deliveries",
                deliveryBody(endpointId, uniqueEventId(), "order.created",
                        "{\"orderId\":\"A1\"}"));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("DELIVERED", data.get("status"));
        assertEquals(1, numberValue(data.get("attempts")));
        assertNull(data.get("nextAttemptAt"));
        assertNull(data.get("lastError"));
        assertEquals(1, fakeSender.sendCount());
        EndpointTarget target = fakeSender.lastTarget();
        assertEquals(SECRET, target.secret());
        assertEquals("order.created", target.eventType());
        assertEquals("{\"orderId\":\"A1\"}", target.payload());
    }

    @Test
    void deliveryFailureRecordsAttemptsAndNextAttempt() throws Exception {
        UUID endpointId = createEndpoint();
        fakeSender.failNext(1);

        HttpResponse<String> response = post(BASE + "/deliveries",
                deliveryBody(endpointId, uniqueEventId(), "order.created",
                        "{\"orderId\":\"A1\"}"));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("RETRYING", data.get("status"));
        assertEquals(1, numberValue(data.get("attempts")));
        assertNotNull(data.get("nextAttemptAt"));
        assertNotNull(data.get("lastError"));
    }

    @Test
    void retrySucceeds() throws Exception {
        UUID endpointId = createEndpoint();
        fakeSender.failNext(1);
        String deliveryId = createDelivery(endpointId);
        assertEquals("RETRYING", dataOf(get(BASE + "/deliveries/" + deliveryId).body())
                .get("status"));

        HttpResponse<String> response = post(BASE + "/deliveries/" + deliveryId + "/retry", "");

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertEquals("DELIVERED", data.get("status"));
        assertEquals(2, numberValue(data.get("attempts")));
        assertNull(data.get("nextAttemptAt"));
    }

    @Test
    void retryAfterMaxAttemptsReplaysFromPending() throws Exception {
        UUID endpointId = createEndpoint();
        fakeSender.failNext(100);
        String deliveryId = createDelivery(endpointId);
        assertEquals(1, numberValue(dataOf(get(BASE + "/deliveries/" + deliveryId).body())
                .get("attempts")));

        for (int attempt = 2; attempt <= 5; attempt++) {
            HttpResponse<String> retry = post(BASE + "/deliveries/" + deliveryId + "/retry", "");
            assertEquals(200, retry.statusCode(), retry.body());
            assertEquals(attempt, numberValue(dataOf(retry.body()).get("attempts")));
        }

        HttpResponse<String> replay = post(BASE + "/deliveries/" + deliveryId + "/retry", "");
        assertEquals(200, replay.statusCode(), replay.body());
        Map<String, Object> replayData = dataOf(replay.body());
        assertEquals(1, numberValue(replayData.get("attempts")));
        assertEquals("RETRYING", replayData.get("status"));
        assertEquals(6, fakeSender.sendCount());
    }

    @Test
    void replaysExhaustedDeliveryAfterCutoff() throws Exception {
        UUID endpointId = createEndpoint();
        fakeSender.failNext(100);
        String deliveryId = createDelivery(endpointId);
        for (int attempt = 2; attempt <= 5; attempt++) {
            assertEquals(200, post(BASE + "/deliveries/" + deliveryId + "/retry", "")
                    .statusCode());
        }
        assertEquals("EXHAUSTED", dataOf(get(BASE + "/deliveries/" + deliveryId).body())
                .get("status"));

        assertEquals(0, webhookService.replayExhaustedDeliveries(
                Instant.now().minusSeconds(60), 20), "未到截止时间的 EXHAUSTED 不应重放");
        assertEquals("EXHAUSTED", dataOf(get(BASE + "/deliveries/" + deliveryId).body())
                .get("status"));

        int replayed = webhookService.replayExhaustedDeliveries(
                Instant.now().plusSeconds(5), 20);
        assertTrue(replayed >= 1, "超过截止时间的 EXHAUSTED 应被重放");
        Map<String, Object> replayedData = dataOf(
                get(BASE + "/deliveries/" + deliveryId).body());
        assertEquals("RETRYING", replayedData.get("status"));
        assertEquals(0, numberValue(replayedData.get("attempts")));
        assertNull(replayedData.get("lastError"));
        assertNotNull(replayedData.get("nextAttemptAt"));
    }

    @Test
    void doesNotReplayExhaustedDeliveryOfDisabledEndpoint() throws Exception {
        UUID endpointId = createEndpoint();
        fakeSender.failNext(100);
        String deliveryId = createDelivery(endpointId);
        for (int attempt = 2; attempt <= 5; attempt++) {
            assertEquals(200, post(BASE + "/deliveries/" + deliveryId + "/retry", "")
                    .statusCode());
        }
        assertEquals("EXHAUSTED", dataOf(get(BASE + "/deliveries/" + deliveryId).body())
                .get("status"));
        assertEquals(200, post(BASE + "/endpoints/" + endpointId + "/disable", "").statusCode());

        webhookService.replayExhaustedDeliveries(Instant.now().plusSeconds(5), 20);

        assertEquals("EXHAUSTED", dataOf(get(BASE + "/deliveries/" + deliveryId).body())
                .get("status"), "停用端点的投递不应自动重放");
    }

    @Test
    void deliveryAfterDisableReturnsConflict() throws Exception {
        UUID endpointId = createEndpoint();

        HttpResponse<String> disabled = post(BASE + "/endpoints/" + endpointId + "/disable", "");
        assertEquals(200, disabled.statusCode(), disabled.body());
        assertEquals("DISABLED", dataOf(disabled.body()).get("status"));

        HttpResponse<String> response = post(BASE + "/deliveries",
                deliveryBody(endpointId, uniqueEventId(), "order.created",
                        "{\"orderId\":\"A1\"}"));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
        assertEquals(0, fakeSender.sendCount());
    }

    @Test
    void unknownEndpointReturnsNotFound() throws Exception {
        HttpResponse<String> response = post(
                BASE + "/endpoints/" + UUID.randomUUID() + "/disable", "");

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
    }

    @Test
    void unknownDeliveryReturnsNotFound() throws Exception {
        HttpResponse<String> response = get(BASE + "/deliveries/" + UUID.randomUUID());

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
    }

    @Test
    void listsDeliveriesInDescendingOrder() throws Exception {
        UUID endpointId = createEndpoint();
        createDelivery(endpointId);
        Thread.sleep(5);
        String latestEventId = uniqueEventId();
        post(BASE + "/deliveries", deliveryBody(endpointId, latestEventId, "order.created",
                "{\"orderId\":\"A2\"}"));

        HttpResponse<String> response = get(BASE + "/deliveries?endpointId=" + endpointId);

        assertEquals(200, response.statusCode(), response.body());
        List<Map<String, Object>> deliveries = dataListOf(response.body());
        assertEquals(2, deliveries.size());
        assertEquals(latestEventId, deliveries.get(0).get("eventId"));
        assertEquals("2", response.headers().firstValue("X-Total-Count").orElse(null));

        HttpResponse<String> page = get(BASE + "/deliveries?endpointId=" + endpointId
                + "&page=0&size=1");
        assertEquals(1, dataListOf(page.body()).size());
        assertEquals("1", page.headers().firstValue("X-Page-Size").orElse(null));
    }

    private UUID createEndpoint() throws Exception {
        return createEndpoint(UUID.randomUUID(), List.of("order.created"));
    }

    private UUID createEndpoint(UUID tenantId, List<String> events) throws Exception {
        HttpResponse<String> response = post(BASE + "/endpoints",
                endpointBody(tenantId, "https://example.com/hooks/" + UUID.randomUUID(),
                        SECRET, events));
        assertEquals(200, response.statusCode(), response.body());
        return UUID.fromString(String.valueOf(dataOf(response.body()).get("id")));
    }

    @Test
    void recordsEachDeliveryAttempt() throws Exception {
        UUID endpointId = createEndpoint();
        fakeSender.failNext(1);
        String deliveryId = createDelivery(endpointId);

        List<Map<String, Object>> first = dataListOf(
                get(BASE + "/deliveries/" + deliveryId + "/attempts").body());
        assertEquals(1, first.size());
        assertEquals(false, first.get(0).get("success"));
        assertEquals(500, ((Number) first.get(0).get("responseStatus")).intValue());

        assertEquals(200, post(BASE + "/deliveries/" + deliveryId + "/retry", "").statusCode());

        List<Map<String, Object>> afterRetry = dataListOf(
                get(BASE + "/deliveries/" + deliveryId + "/attempts").body());
        assertEquals(2, afterRetry.size());
        assertEquals(true, afterRetry.get(1).get("success"));
        assertEquals(200, ((Number) afterRetry.get(1).get("responseStatus")).intValue());
    }

    @Test
    void rotatesEndpointSecretAndReturnsPlaintextOnce() throws Exception {
        UUID endpointId = createEndpoint();

        HttpResponse<String> generated = post(BASE + "/endpoints/" + endpointId
                + "/rotate-secret", "");
        assertEquals(200, generated.statusCode(), generated.body());
        Map<String, Object> generatedData = dataOf(generated.body());
        String generatedSecret = (String) generatedData.get("secret");
        assertNotNull(generatedSecret);
        assertTrue(generatedSecret.length() >= 16);
        assertEquals(endpointId.toString(), generatedData.get("endpointId"));

        HttpResponse<String> explicit = post(BASE + "/endpoints/" + endpointId
                        + "/rotate-secret",
                MAPPER.writeValueAsString(Map.of("secret", "explicit-secret-1234")));
        assertEquals(200, explicit.statusCode(), explicit.body());
        assertEquals("explicit-secret-1234", dataOf(explicit.body()).get("secret"));
        assertNotEquals(generatedSecret, "explicit-secret-1234");
    }

    @Test
    void rotatingUnknownEndpointReturnsNotFound() throws Exception {
        HttpResponse<String> response = post(BASE + "/endpoints/" + UUID.randomUUID()
                + "/rotate-secret", "");

        assertEquals(404, response.statusCode(), response.body());
    }

    @Test
    void deliversDomainEventToSubscribedEndpointsOnlyOnce() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID subscribed = createEndpoint(tenantId, List.of("payment.intent.succeeded"));
        createEndpoint(tenantId, List.of("order.created"));
        EventEnvelope envelope = new EventEnvelope(UUID.randomUUID(),
                "payment.intent.succeeded", 1, Instant.now(), "test-service",
                tenantId.toString(), "payment_intent", UUID.randomUUID().toString(),
                null, null, Map.<String, Object>of("amount", 9900));

        int first = webhookService.deliverEvent(envelope);
        int second = webhookService.deliverEvent(envelope);

        assertEquals(1, first);
        assertEquals(0, second);
        HttpResponse<String> deliveries = get(BASE + "/deliveries?endpointId=" + subscribed);
        assertEquals(200, deliveries.statusCode(), deliveries.body());
        Map<String, Object> root = MAPPER.readValue(deliveries.body(),
                new TypeReference<Map<String, Object>>() {
                });
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> data = (List<Map<String, Object>>) root.get("data");
        assertEquals(1, data.size());
        assertEquals(envelope.eventId().toString(), data.get(0).get("eventId"));
        assertEquals("DELIVERED", data.get(0).get("status"));
    }

    private String createDelivery(UUID endpointId) throws Exception {
        HttpResponse<String> response = post(BASE + "/deliveries",
                deliveryBody(endpointId, uniqueEventId(), "order.created",
                        "{\"orderId\":\"A1\"}"));
        assertEquals(200, response.statusCode(), response.body());
        return String.valueOf(dataOf(response.body()).get("id"));
    }

    private static String uniqueEventId() {
        return "evt-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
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

    private static String endpointBody(UUID tenantId, String url, String secret,
                                       List<String> events) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("url", url);
        body.put("secret", secret);
        body.put("events", events);
        return MAPPER.writeValueAsString(body);
    }

    private static String deliveryBody(UUID endpointId, String eventId, String eventType,
                                       String payload) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("endpointId", endpointId.toString());
        body.put("eventId", eventId);
        body.put("eventType", eventType);
        body.put("payload", payload);
        return MAPPER.writeValueAsString(body);
    }

    private static int numberValue(Object value) {
        assertNotNull(value, "缺少数量字段");
        return ((Number) value).intValue();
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

    @TestConfiguration
    static class FakeSenderConfiguration {

        @Bean
        @Primary
        FakeWebhookSender fakeWebhookSender() {
            return new FakeWebhookSender();
        }
    }

    static class FakeWebhookSender implements WebhookSender {

        private final AtomicInteger failuresRemaining = new AtomicInteger();
        private final List<EndpointTarget> targets = new CopyOnWriteArrayList<>();

        void failNext(int count) {
            failuresRemaining.set(count);
        }

        void reset() {
            failuresRemaining.set(0);
            targets.clear();
        }

        int sendCount() {
            return targets.size();
        }

        EndpointTarget lastTarget() {
            assertFalse(targets.isEmpty(), "没有投递记录");
            return targets.get(targets.size() - 1);
        }

        @Override
        public DeliveryResult send(EndpointTarget target) {
            targets.add(target);
            int previous = failuresRemaining.getAndUpdate(
                    current -> current > 0 ? current - 1 : 0);
            if (previous > 0) {
                return DeliveryResult.failure(500, "模拟投递失败");
            }
            return DeliveryResult.success(200);
        }
    }
}