package com.barezen.saas.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundStatus;
import com.barezen.saas.payment.service.PaymentService;
import com.barezen.saas.payment.service.RefundReconciliationService;
import com.barezen.saas.payment.service.RefundRetryService;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Payment 真实端口接口测试。
 *
 * <p>使用 H2 内存库并由 JPA 建表，Flyway 在测试中关闭。
 * 支付事件开关关闭，测试不依赖真实 RabbitMQ。</p>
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
                "spring.datasource.url=jdbc:h2:mem:paymentapi;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "management.health.rabbit.enabled=false",
                "management.endpoint.health.group.readiness.include=readinessState,db",
                "management.server.port=0",
                "barezen.payment.events-enabled=false",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.payments.stripe.webhook-secret=whsec_test_local"
        })
class PaymentApiTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE = "/internal-api/v1/payments";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private RefundRepository refundRepository;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private RefundReconciliationService reconciliationService;

    @Autowired
    private RefundRetryService refundRetryService;

    @Autowired
    private com.barezen.saas.payment.intent.PaymentIntentRepository paymentIntentRepository;

    @Autowired
    private org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    @Test
    void confirmRejectsExpiredIntent() throws Exception {
        String reference = "cs_test_" + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 16);
        String intentId = seedStripeIntent(1500L, "USD", reference,
                Instant.now().minusSeconds(60));

        HttpResponse<String> response = post(BASE + "/intents/" + intentId + "/confirm",
                confirmBody("pay_ref_expired"));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
        assertEquals("REQUIRES_CONFIRMATION",
                dataOf(get(BASE + "/intents/" + intentId).body()).get("status"));
    }

    @Test
    void cancelIntentIsIdempotent() throws Exception {
        String intentId = createIntent(UUID.randomUUID(), UUID.randomUUID(), 1500L);

        HttpResponse<String> canceled = post(BASE + "/intents/" + intentId + "/cancel", "");
        HttpResponse<String> again = post(BASE + "/intents/" + intentId + "/cancel", "");

        assertEquals(200, canceled.statusCode(), canceled.body());
        assertEquals("CANCELED", dataOf(canceled.body()).get("status"));
        assertEquals(200, again.statusCode(), again.body());
        assertEquals("CANCELED", dataOf(again.body()).get("status"));
    }

    @Test
    void cancelRejectsSucceededIntent() throws Exception {
        String intentId = createConfirmedIntent(1000L);

        HttpResponse<String> response = post(BASE + "/intents/" + intentId + "/cancel", "");

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
    }

    @Test
    void expireDueIntentsCancelsOnlyOverdue() throws Exception {
        String reference = "cs_test_" + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 16);
        String overdueId = seedStripeIntent(1500L, "USD", reference,
                Instant.now().minusSeconds(60));
        String freshId = createIntent(UUID.randomUUID(), UUID.randomUUID(), 1500L);

        int expired = paymentService.expireDueIntents();

        assertTrue(expired >= 1);
        assertEquals("CANCELED",
                dataOf(get(BASE + "/intents/" + overdueId).body()).get("status"));
        assertEquals("REQUIRES_CONFIRMATION",
                dataOf(get(BASE + "/intents/" + freshId).body()).get("status"));
    }

    @Test
    void expiryUpdateDoesNotOverwriteConfirmedIntent() throws Exception {
        String reference = "cs_test_" + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 16);
        String intentId = seedStripeIntent(1500L, "USD", reference,
                Instant.now().minusSeconds(60));
        HttpResponse<String> callback = postWithStripeSignature(
                stripeSessionBody(reference, 1500L, "usd"));
        assertEquals(200, callback.statusCode(), callback.body());

        // 模拟扫描之后、取消之前渠道回调已确认：条件更新必须影响 0 行
        Integer affected = transactionTemplate.execute(status ->
                paymentIntentRepository.cancelExpiredIntent(
                        UUID.fromString(intentId),
                        com.barezen.saas.payment.intent.PaymentIntentStatus.REQUIRES_CONFIRMATION,
                        com.barezen.saas.payment.intent.PaymentIntentStatus.CANCELED,
                        Instant.now()));

        assertEquals(0, affected);
        assertEquals("SUCCEEDED",
                dataOf(get(BASE + "/intents/" + intentId).body()).get("status"));
    }

    @Test
    void stripeCallbackRevivesIntentCanceledByExpiry() throws Exception {
        String reference = "cs_test_" + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 16);
        String intentId = seedStripeIntent(1500L, "USD", reference,
                Instant.now().minusSeconds(60));
        assertTrue(paymentService.expireDueIntents() >= 1);
        assertEquals("CANCELED",
                dataOf(get(BASE + "/intents/" + intentId).body()).get("status"));

        // 渠道会话在本地确认窗口之后仍可支付：回调必须把已收款的支付记回成功
        HttpResponse<String> response = postWithStripeSignature(
                stripeSessionBody(reference, 1500L, "usd"));

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("SUCCEEDED",
                dataOf(get(BASE + "/intents/" + intentId).body()).get("status"));
    }

    @Test
    void duplicateSucceededCallbackIsIdempotent() throws Exception {
        String reference = "cs_test_" + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 16);
        String intentId = seedStripeIntent(1500L, "USD", reference);

        HttpResponse<String> first = postWithStripeSignature(
                stripeSessionBody(reference, 1500L, "usd"));
        HttpResponse<String> second = postWithStripeSignature(
                stripeSessionBody(reference, 1500L, "usd"));

        assertEquals(200, first.statusCode(), first.body());
        assertEquals(200, second.statusCode(), second.body());
        assertEquals("SUCCEEDED",
                dataOf(get(BASE + "/intents/" + intentId).body()).get("status"));
    }

    @Test
    void stripeCallbackStillConfirmsExpiredIntent() throws Exception {
        String reference = "cs_test_" + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 16);
        String intentId = seedStripeIntent(1500L, "USD", reference,
                Instant.now().minusSeconds(60));

        HttpResponse<String> response = postWithStripeSignature(
                stripeSessionBody(reference, 1500L, "usd"));

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("SUCCEEDED",
                dataOf(get(BASE + "/intents/" + intentId).body()).get("status"));
    }

    @Test
    void initiateRejectsHostedPageForManualChannel() throws Exception {
        String intentId = createIntent(UUID.randomUUID(), UUID.randomUUID(), 1500L);

        HttpResponse<String> response = post(BASE + "/intents/" + intentId + "/initiate",
                MAPPER.writeValueAsString(Map.of(
                        "successUrl", "https://example.com/success",
                        "cancelUrl", "https://example.com/cancel")));

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("provider"));
    }

    @Test
    void syncKeepsManualIntentInRequiresConfirmation() throws Exception {
        String intentId = createIntent(UUID.randomUUID(), UUID.randomUUID(), 1500L);

        HttpResponse<String> response = post(BASE + "/intents/" + intentId + "/sync", "");

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("REQUIRES_CONFIRMATION", dataOf(response.body()).get("status"));
    }

    @Test
    void callbacksRejectMissingSignatureAndUnconfiguredChannels() throws Exception {
        // 本上下文未配置 alipay/wechat 密钥，回调直接拒绝；
        // 配置正确但签名被篡改的验签路径由 ChannelProviderTest 覆盖

        String intentId = createIntent(UUID.randomUUID(), UUID.randomUUID(), 1500L);

        HttpResponse<String> alipay = postForm("/internal-api/v1/payments/callbacks/alipay",
                "out_trade_no=" + intentId + "&total_amount=15.00&sign=forged");
        HttpResponse<String> wechat = postJson("/internal-api/v1/payments/callbacks/wechat",
                "{\"id\":\"evt_forged\",\"resource\":{}}");
        HttpResponse<String> stripe = postJson("/internal-api/v1/payments/callbacks/stripe",
                "{\"type\":\"checkout.session.completed\",\"data\":{\"object\":"
                        + "{\"id\":\"cs_forged\",\"payment_status\":\"paid\","
                        + "\"amount_total\":1500,\"currency\":\"usd\"}}}");

        assertEquals(400, alipay.statusCode(), alipay.body());
        assertEquals("failure", alipay.body());
        assertEquals(401, wechat.statusCode(), wechat.body());
        assertTrue(wechat.body().contains("FAIL"), wechat.body());
        assertEquals(400, stripe.statusCode(), stripe.body());
        assertEquals("invalid signature", stripe.body());
        assertEquals("REQUIRES_CONFIRMATION",
                dataOf(get(BASE + "/intents/" + intentId).body()).get("status"));
    }

    @Test
    void stripeCallbackWithValidSignatureConfirmsIntent() throws Exception {
        String reference = "cs_test_" + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 16);
        String intentId = seedStripeIntent(1500L, "USD", reference);

        HttpResponse<String> response = postWithStripeSignature(
                stripeSessionBody(reference, 1500L, "usd"));

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("ok", response.body());
        assertEquals("SUCCEEDED",
                dataOf(get(BASE + "/intents/" + intentId).body()).get("status"));
    }

    @Test
    void stripeCallbackWithMismatchedAmountIsRejected() throws Exception {
        String reference = "cs_test_" + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 16);
        String intentId = seedStripeIntent(1500L, "USD", reference);

        HttpResponse<String> response = postWithStripeSignature(
                stripeSessionBody(reference, 2000L, "usd"));

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("COMMON_CONFLICT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("amount"));
        assertEquals("REQUIRES_CONFIRMATION",
                dataOf(get(BASE + "/intents/" + intentId).body()).get("status"));
    }

    private String seedStripeIntent(long amount, String currency, String reference) {
        return seedStripeIntent(amount, currency, reference,
                Instant.now().plus(Duration.ofMinutes(30)));
    }

    private String seedStripeIntent(long amount, String currency, String reference,
                                    Instant expiresAt) {
        com.barezen.saas.payment.intent.PaymentIntentEntity intent =
                new com.barezen.saas.payment.intent.PaymentIntentEntity();
        intent.setId(UUID.randomUUID());
        intent.setTenantId(UUID.randomUUID());
        intent.setCustomerId(UUID.randomUUID());
        intent.setAmount(amount);
        intent.setCurrency(currency);
        intent.setStatus(com.barezen.saas.payment.intent.PaymentIntentStatus.REQUIRES_CONFIRMATION);
        intent.setProvider("stripe");
        intent.setProviderReference(reference);
        intent.setDescription("集成测试");
        intent.setIdempotencyKey(uniqueKey());
        intent.setCreatedAt(Instant.now());
        intent.setExpiresAt(expiresAt);
        intent.setUpdatedAt(Instant.now());
        return paymentIntentRepository.save(intent).getId().toString();
    }

    private static String stripeSessionBody(String reference, long amountTotal, String currency) {
        return "{\"type\":\"checkout.session.completed\",\"data\":{\"object\":"
                + "{\"id\":\"" + reference + "\",\"payment_status\":\"paid\","
                + "\"amount_total\":" + amountTotal + ",\"currency\":\"" + currency + "\"}}}";
    }

    private HttpResponse<String> postWithStripeSignature(String body) throws Exception {
        String timestamp = String.valueOf(java.time.Instant.now().getEpochSecond());
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(
                "whsec_test_local".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "HmacSHA256"));
        String signature = java.util.HexFormat.of().formatHex(mac.doFinal(
                (timestamp + "." + body).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort
                        + "/internal-api/v1/payments/callbacks/stripe"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("Stripe-Signature", "t=" + timestamp + ",v1=" + signature)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postForm(String path, String form) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postJson(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void createsIntentWithRequiresConfirmationStatus() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        String key = uniqueKey();

        HttpResponse<String> response = post(BASE + "/intents",
                intentBody(tenantId, customerId, 1500L, "usd", key));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> data = dataOf(response.body());
        assertNotNull(data.get("id"));
        assertEquals(tenantId.toString(), data.get("tenantId"));
        assertEquals(customerId.toString(), data.get("customerId"));
        assertNull(data.get("subscriptionId"));
        assertEquals(1500, data.get("amount"));
        assertEquals("USD", data.get("currency"));
        assertEquals("REQUIRES_CONFIRMATION", data.get("status"));
        assertEquals("manual", data.get("provider"));
        assertNotNull(data.get("createdAt"));
        assertNotNull(data.get("updatedAt"));
        assertFalse(response.body().contains("providerReference"));
        assertFalse(response.body().contains("idempotencyKey"));
    }

    @Test
    void sameIdempotencyKeyReturnsExistingIntent() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        String key = uniqueKey();
        String body = intentBody(tenantId, customerId, 900L, "USD", key);

        HttpResponse<String> first = post(BASE + "/intents", body);
        HttpResponse<String> second = post(BASE + "/intents", body);

        assertEquals(200, first.statusCode(), first.body());
        assertEquals(200, second.statusCode(), second.body());
        assertEquals(dataOf(first.body()).get("id"), dataOf(second.body()).get("id"));

        HttpResponse<String> listed = get(BASE + "/intents?customerId=" + customerId);
        assertEquals(1, dataListOf(listed.body()).size());
    }

    @Test
    void sameIdempotencyKeyWithDifferentAmountReturnsConflict() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        String key = uniqueKey();
        assertEquals(200, post(BASE + "/intents",
                intentBody(tenantId, customerId, 1000L, "USD", key)).statusCode());

        HttpResponse<String> response = post(BASE + "/intents",
                intentBody(tenantId, customerId, 2000L, "USD", key));

        assertEquals(409, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_CONFLICT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("idempotencyKey"));
    }

    @Test
    void invalidAmountReturnsInvalidArgument() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();

        HttpResponse<String> zero = post(BASE + "/intents",
                intentBody(tenantId, customerId, 0L, "USD", uniqueKey()));
        HttpResponse<String> tooLarge = post(BASE + "/intents",
                intentBody(tenantId, customerId, 100_000_001L, "USD", uniqueKey()));

        assertEquals(400, zero.statusCode(), zero.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(zero.body()).get("code"));
        assertTrue(detailsOf(errorOf(zero.body())).containsKey("amount"));

        assertEquals(400, tooLarge.statusCode(), tooLarge.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(tooLarge.body()).get("code"));
        assertTrue(detailsOf(errorOf(tooLarge.body())).containsKey("amount"));
    }

    @Test
    void confirmsIntentAndRejectsSecondConfirmation() throws Exception {
        String intentId = createIntent(UUID.randomUUID(), UUID.randomUUID(), 1200L);

        HttpResponse<String> confirmed = post(BASE + "/intents/" + intentId + "/confirm",
                confirmBody("pay_ref_1"));

        assertEquals(200, confirmed.statusCode(), confirmed.body());
        Map<String, Object> data = dataOf(confirmed.body());
        assertEquals("SUCCEEDED", data.get("status"));
        assertNotNull(data.get("updatedAt"));
        assertFalse(confirmed.body().contains("pay_ref_1"));

        HttpResponse<String> repeated = post(BASE + "/intents/" + intentId + "/confirm",
                confirmBody("pay_ref_2"));

        assertEquals(400, repeated.statusCode(), repeated.body());
        Map<String, Object> error = errorOf(repeated.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("status"));
    }

    @Test
    void findsIntentByIdCustomerAndIdempotencyKey() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        String key = uniqueKey();
        HttpResponse<String> created = post(BASE + "/intents",
                intentBody(tenantId, customerId, 700L, "EUR", key));
        assertEquals(200, created.statusCode(), created.body());
        String intentId = (String) dataOf(created.body()).get("id");

        HttpResponse<String> byId = get(BASE + "/intents/" + intentId);
        HttpResponse<String> byKey = get(BASE + "/intents?idempotencyKey=" + key
                + "&tenantId=" + tenantId);
        HttpResponse<String> byCustomer = get(BASE + "/intents?customerId=" + customerId);

        assertEquals(200, byId.statusCode(), byId.body());
        assertEquals(intentId, dataOf(byId.body()).get("id"));
        assertEquals(200, byKey.statusCode(), byKey.body());
        assertEquals(intentId, dataOf(byKey.body()).get("id"));
        assertEquals(200, byCustomer.statusCode(), byCustomer.body());
        List<Map<String, Object>> listed = dataListOf(byCustomer.body());
        assertEquals(1, listed.size());
        assertEquals(intentId, listed.get(0).get("id"));
    }

    @Test
    void sameIdempotencyKeyAllowedAcrossTenants() throws Exception {
        String key = uniqueKey();
        UUID firstTenant = UUID.randomUUID();
        UUID secondTenant = UUID.randomUUID();

        HttpResponse<String> first = post(BASE + "/intents",
                intentBody(firstTenant, UUID.randomUUID(), 500L, "USD", key));
        HttpResponse<String> second = post(BASE + "/intents",
                intentBody(secondTenant, UUID.randomUUID(), 800L, "EUR", key));

        assertEquals(200, first.statusCode(), first.body());
        assertEquals(200, second.statusCode(), second.body());
        assertEquals(firstTenant.toString(), dataOf(first.body()).get("tenantId"));
        assertEquals(secondTenant.toString(), dataOf(second.body()).get("tenantId"));
        assertFalse(dataOf(first.body()).get("id").equals(dataOf(second.body()).get("id")));
    }

    @Test
    void paginatesIntentsByCustomer() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        createIntent(tenantId, customerId, 100L);
        createIntent(tenantId, customerId, 200L);

        HttpResponse<String> response = get(BASE + "/intents?customerId=" + customerId
                + "&page=0&size=1");

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("2", response.headers().firstValue("X-Total-Count").orElse(null));
        assertEquals("1", response.headers().firstValue("X-Page-Size").orElse(null));
        assertEquals("0", response.headers().firstValue("X-Page").orElse(null));
        assertEquals(1, dataListOf(response.body()).size());
    }

    @Test
    void partialRefundMarksIntentPartiallyRefunded() throws Exception {
        String intentId = createConfirmedIntent(1000L);

        HttpResponse<String> response = post(BASE + "/intents/" + intentId + "/refunds",
                refundBody(400L, "partial", uniqueKey()));

        assertEquals(200, response.statusCode(), response.body());
        Map<String, Object> refund = dataOf(response.body());
        assertNotNull(refund.get("id"));
        assertEquals(intentId, refund.get("paymentIntentId"));
        assertEquals(400, refund.get("amount"));
        assertEquals("SUCCEEDED", refund.get("status"));
        assertEquals("partial", refund.get("reason"));

        HttpResponse<String> fetchedRefund = get(BASE + "/refunds/" + refund.get("id"));
        assertEquals(200, fetchedRefund.statusCode(), fetchedRefund.body());
        assertEquals(refund.get("id"), dataOf(fetchedRefund.body()).get("id"));

        HttpResponse<String> intent = get(BASE + "/intents/" + intentId);
        Map<String, Object> intentData = dataOf(intent.body());
        assertEquals("PARTIALLY_REFUNDED", intentData.get("status"));
        assertEquals(400L, ((Number) intentData.get("refundedAmount")).longValue());

        HttpResponse<String> remaining = post(BASE + "/intents/" + intentId + "/refunds",
                refundBody(600L, "remaining", uniqueKey()));
        assertEquals(200, remaining.statusCode(), remaining.body());

        Map<String, Object> refundedIntent = dataOf(get(BASE + "/intents/" + intentId).body());
        assertEquals("REFUNDED", refundedIntent.get("status"));
        assertEquals(1000L, ((Number) refundedIntent.get("refundedAmount")).longValue());
    }

    @Test
    void linksIntentToSubscriptionIdempotently() throws Exception {
        String intentId = createConfirmedIntent(1000L);
        UUID subscriptionId = UUID.randomUUID();

        HttpResponse<String> linked = post(BASE + "/intents/" + intentId + "/subscription",
                MAPPER.writeValueAsString(Map.of(
                        "subscriptionId", subscriptionId.toString())));
        assertEquals(200, linked.statusCode(), linked.body());
        assertEquals(subscriptionId.toString(), dataOf(linked.body()).get("subscriptionId"));

        HttpResponse<String> again = post(BASE + "/intents/" + intentId + "/subscription",
                MAPPER.writeValueAsString(Map.of(
                        "subscriptionId", subscriptionId.toString())));
        assertEquals(200, again.statusCode(), again.body());

        HttpResponse<String> conflict = post(BASE + "/intents/" + intentId + "/subscription",
                MAPPER.writeValueAsString(Map.of(
                        "subscriptionId", UUID.randomUUID().toString())));
        assertEquals(409, conflict.statusCode(), conflict.body());
    }

    @Test
    void renewalClaimConsumesIntentOnlyOnce() throws Exception {
        String intentId = createConfirmedIntent(1000L);
        UUID subscriptionId = UUID.randomUUID();

        HttpResponse<String> claimed = post(BASE + "/intents/" + intentId + "/renewal-claim",
                MAPPER.writeValueAsString(Map.of(
                        "subscriptionId", subscriptionId.toString())));
        assertEquals(200, claimed.statusCode(), claimed.body());

        HttpResponse<String> again = post(BASE + "/intents/" + intentId + "/renewal-claim",
                MAPPER.writeValueAsString(Map.of(
                        "subscriptionId", subscriptionId.toString())));
        assertEquals(409, again.statusCode(), again.body());

        HttpResponse<String> otherSubscription = post(BASE + "/intents/" + intentId + "/renewal-claim",
                MAPPER.writeValueAsString(Map.of(
                        "subscriptionId", UUID.randomUUID().toString())));
        assertEquals(409, otherSubscription.statusCode(), otherSubscription.body());
    }

    @Test
    void pendingReservationCountsTowardRefundableAmount() throws Exception {
        String intentId = createConfirmedIntent(1000L);
        insertPendingRefund(intentId, 400L);

        HttpResponse<String> tooMuch = post(BASE + "/intents/" + intentId + "/refunds",
                refundBody(700L, "too-much", uniqueKey()));
        assertEquals(400, tooMuch.statusCode(), tooMuch.body());

        HttpResponse<String> allowed = post(BASE + "/intents/" + intentId + "/refunds",
                refundBody(600L, "remaining", uniqueKey()));
        assertEquals(200, allowed.statusCode(), allowed.body());
    }

    @Test
    void sameRefundIdempotencyKeyIsScopedByTenant() throws Exception {
        String intentA = createConfirmedIntent(1000L);
        String intentB = createConfirmedIntent(1000L);
        UUID tenantA = paymentIntentRepository.findById(UUID.fromString(intentA))
                .orElseThrow().getTenantId();
        UUID tenantB = paymentIntentRepository.findById(UUID.fromString(intentB))
                .orElseThrow().getTenantId();
        assertFalse(tenantA.equals(tenantB), "两个意图应属于不同租户");
        String key = uniqueKey();

        HttpResponse<String> first = post(BASE + "/intents/" + intentA + "/refunds",
                refundBody(400L, "tenant-a", key));
        HttpResponse<String> second = post(BASE + "/intents/" + intentB + "/refunds",
                refundBody(400L, "tenant-b", key));

        assertEquals(200, first.statusCode(), first.body());
        assertEquals(200, second.statusCode(), second.body());
        assertFalse(dataOf(first.body()).get("id").equals(dataOf(second.body()).get("id")),
                "不同租户使用相同幂等键应各自创建退款");
    }

    @Test
    void replaysSucceededRefundIdempotently() throws Exception {
        String intentId = createConfirmedIntent(1000L);
        String key = uniqueKey();
        String body = refundBody(400L, "idem", key);

        HttpResponse<String> first = post(BASE + "/intents/" + intentId + "/refunds", body);
        HttpResponse<String> second = post(BASE + "/intents/" + intentId + "/refunds", body);

        assertEquals(200, first.statusCode(), first.body());
        assertEquals(200, second.statusCode(), second.body());
        assertEquals(dataOf(first.body()).get("id"), dataOf(second.body()).get("id"));
        assertEquals(400L, ((Number) dataOf(get(BASE + "/intents/" + intentId).body())
                .get("refundedAmount")).longValue());
    }

    @Test
    void retriesFailedRefundThroughProviderQuery() throws Exception {
        String intentId = createConfirmedIntent(1000L);
        String refundId = insertRefund(intentId, 400L, RefundStatus.FAILED, 1);

        assertEquals(1, refundRetryService.retryDueRefunds());

        assertEquals(RefundStatus.SUCCEEDED,
                refundRepository.findById(UUID.fromString(refundId)).orElseThrow().getStatus());
        assertEquals("PARTIALLY_REFUNDED",
                dataOf(get(BASE + "/intents/" + intentId).body()).get("status"));
    }

    @Test
    void reconcilesPendingRefundThroughChannelQuery() throws Exception {
        String intentId = createConfirmedIntent(1000L);
        String refundId = insertPendingRefund(intentId, 400L);

        assertEquals(1, reconciliationService.reconcilePending());

        assertEquals(RefundStatus.SUCCEEDED,
                refundRepository.findById(UUID.fromString(refundId)).orElseThrow().getStatus());
        Map<String, Object> intent = dataOf(get(BASE + "/intents/" + intentId).body());
        assertEquals("PARTIALLY_REFUNDED", intent.get("status"));
        assertEquals(400L, ((Number) intent.get("refundedAmount")).longValue());
    }

    @Test
    void refundExceedingAmountReturnsInvalidArgument() throws Exception {
        String intentId = createConfirmedIntent(1000L);

        HttpResponse<String> response = post(BASE + "/intents/" + intentId + "/refunds",
                refundBody(1001L, null, uniqueKey()));

        assertEquals(400, response.statusCode(), response.body());
        Map<String, Object> error = errorOf(response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", error.get("code"));
        assertTrue(detailsOf(error).containsKey("amount"));
    }

    @Test
    void refundIsIdempotent() throws Exception {
        String intentId = createConfirmedIntent(1000L);
        String key = uniqueKey();
        String body = refundBody(400L, "repeat", key);

        HttpResponse<String> first = post(BASE + "/intents/" + intentId + "/refunds", body);
        HttpResponse<String> second = post(BASE + "/intents/" + intentId + "/refunds", body);

        assertEquals(200, first.statusCode(), first.body());
        assertEquals(200, second.statusCode(), second.body());
        assertEquals(dataOf(first.body()).get("id"), dataOf(second.body()).get("id"));

        HttpResponse<String> intent = get(BASE + "/intents/" + intentId);
        assertEquals("PARTIALLY_REFUNDED", dataOf(intent.body()).get("status"));
    }

    @Test
    void fullRefundMarksIntentRefunded() throws Exception {
        String intentId = createConfirmedIntent(1000L);

        HttpResponse<String> response = post(BASE + "/intents/" + intentId + "/refunds",
                refundBody(1000L, "full", uniqueKey()));

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("SUCCEEDED", dataOf(response.body()).get("status"));

        HttpResponse<String> intent = get(BASE + "/intents/" + intentId);
        assertEquals("REFUNDED", dataOf(intent.body()).get("status"));
    }

    @Test
    void unknownRefundReturnsNotFound() throws Exception {
        HttpResponse<String> response = get(BASE + "/refunds/" + UUID.randomUUID());

        assertEquals(404, response.statusCode(), response.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(response.body()).get("code"));
    }

    @Test
    void unknownIntentReturnsNotFound() throws Exception {
        String missingId = UUID.randomUUID().toString();

        HttpResponse<String> byId = get(BASE + "/intents/" + missingId);
        HttpResponse<String> confirm = post(BASE + "/intents/" + missingId + "/confirm",
                confirmBody("pay_missing"));
        HttpResponse<String> refund = post(BASE + "/intents/" + missingId + "/refunds",
                refundBody(100L, null, uniqueKey()));

        assertEquals(404, byId.statusCode(), byId.body());
        assertEquals(404, confirm.statusCode(), confirm.body());
        assertEquals(404, refund.statusCode(), refund.body());
        assertEquals("COMMON_NOT_FOUND", errorOf(byId.body()).get("code"));
    }

    private String insertPendingRefund(String intentId, long amount) {
        return insertRefund(intentId, amount, RefundStatus.PENDING, 0);
    }

    private String insertRefund(String intentId, long amount, RefundStatus status,
                                int retryCount) {
        UUID intentUuid = UUID.fromString(intentId);
        RefundEntity refund = new RefundEntity();
        refund.setId(UUID.randomUUID());
        refund.setTenantId(paymentIntentRepository.findById(intentUuid)
                .map(intent -> intent.getTenantId()).orElse(UUID.randomUUID()));
        refund.setPaymentIntentId(intentUuid);
        refund.setAmount(amount);
        refund.setReason("test-" + status.name().toLowerCase());
        refund.setIdempotencyKey(uniqueKey());
        refund.setStatus(status);
        refund.setRetryCount(retryCount);
        refund.setNextRetryAt(Instant.now().minusSeconds(1));
        refund.setCreatedAt(Instant.now());
        refundRepository.saveAndFlush(refund);
        return refund.getId().toString();
    }

    private String createIntent(UUID tenantId, UUID customerId, long amount) throws Exception {
        HttpResponse<String> response = post(BASE + "/intents",
                intentBody(tenantId, customerId, amount, "USD", uniqueKey()));
        assertEquals(200, response.statusCode(), response.body());
        return (String) dataOf(response.body()).get("id");
    }

    private String createConfirmedIntent(long amount) throws Exception {
        String intentId = createIntent(UUID.randomUUID(), UUID.randomUUID(), amount);
        HttpResponse<String> confirmed = post(BASE + "/intents/" + intentId + "/confirm",
                confirmBody("pay_" + UUID.randomUUID()));
        assertEquals(200, confirmed.statusCode(), confirmed.body());
        return intentId;
    }

    @Test
    void retryRejectsSucceededOrUnknownRefund() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        String intentId = createIntent(tenantId, customerId, 1000L);
        assertEquals(200, post(BASE + "/intents/" + intentId + "/confirm",
                confirmBody("pay_retry")).statusCode());
        Map<String, Object> refund = dataOf(post(BASE + "/intents/" + intentId + "/refunds",
                refundBody(300L, "retry", uniqueKey())).body());

        HttpResponse<String> retry = post(BASE + "/refunds/" + refund.get("id") + "/retry", "");
        HttpResponse<String> missing = post(BASE + "/refunds/" + UUID.randomUUID() + "/retry", "");

        assertEquals(409, retry.statusCode(), retry.body());
        assertEquals(404, missing.statusCode(), missing.body());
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

    private static String uniqueKey() {
        return "key-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    private static String intentBody(UUID tenantId, UUID customerId, long amount,
                                     String currency, String idempotencyKey) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId.toString());
        body.put("customerId", customerId.toString());
        body.put("amount", amount);
        body.put("currency", currency);
        body.put("idempotencyKey", idempotencyKey);
        return MAPPER.writeValueAsString(body);
    }

    private static String confirmBody(String providerReference) throws Exception {
        return MAPPER.writeValueAsString(Map.of("providerReference", providerReference));
    }

    @Test
    void refundRequiresSucceededIntent() throws Exception {
        String intentId = createIntent(UUID.randomUUID(), UUID.randomUUID(), 1000L);

        HttpResponse<String> response = post(BASE + "/intents/" + intentId + "/refunds",
                refundBody(400L, "not-paid", uniqueKey()));

        assertEquals(400, response.statusCode(), response.body());
        assertEquals("COMMON_INVALID_ARGUMENT", errorOf(response.body()).get("code"));
        assertTrue(detailsOf(errorOf(response.body())).containsKey("status"));
        assertEquals("REQUIRES_CONFIRMATION",
                dataOf(get(BASE + "/intents/" + intentId).body()).get("status"));
    }

    private static String refundBody(long amount, String reason, String idempotencyKey)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", amount);
        body.put("idempotencyKey", idempotencyKey);
        if (reason != null) {
            body.put("reason", reason);
        }
        return MAPPER.writeValueAsString(body);
    }

    private static Map<String, Object> dataOf(String body) {
        Map<String, Object> root = parse(body);
        Map<String, Object> data = mapOf(root.get("data"));
        assertNotNull(data, "响应缺少 data: " + body);
        return data;
    }

    private static List<Map<String, Object>> dataListOf(String body) {
        Map<String, Object> root = parse(body);
        return mapListOf(root.get("data"));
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