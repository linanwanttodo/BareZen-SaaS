package com.barezen.saas.payment.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundStatus;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Stripe 渠道协议测试，使用本地 HTTP 桩，不访问真实 Stripe。
 */
class StripeProviderTest {

    private static final UUID LOCAL_REFUND_ID =
            UUID.fromString("00000000-0000-0000-0000-00000000b001");

    private HttpServer server;
    private StripeProvider provider;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/checkout/sessions", exchange -> {
            byte[] body;
            if ("POST".equals(exchange.getRequestMethod())) {
                String requestBody = new String(exchange.getRequestBody().readAllBytes(),
                        StandardCharsets.UTF_8);
                assertTrue(requestBody.contains("mode=payment"));
                assertTrue(requestBody.contains("1000"));
                body = "{\"id\":\"cs_test_1\",\"url\":\"https://checkout.stripe.com/c/pay/cs_test_1\"}"
                        .getBytes(StandardCharsets.UTF_8);
            } else {
                body = ("{\"id\":\"cs_test_1\",\"payment_status\":\"paid\","
                        + "\"payment_intent\":\"pi_test_1\"}")
                        .getBytes(StandardCharsets.UTF_8);
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/v1/refunds/re_test_1", exchange ->
                respond(exchange, "{\"id\":\"re_test_1\",\"status\":\"succeeded\"}"));
        server.createContext("/v1/refunds", exchange -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                String requestBody = new String(exchange.getRequestBody().readAllBytes(),
                        StandardCharsets.UTF_8);
                assertTrue(requestBody.contains("payment_intent=pi_test_1"));
                assertTrue(requestBody.contains("local_refund_id"));
                respond(exchange, "{\"id\":\"re_test_1\",\"status\":\"succeeded\"}");
            } else {
                respond(exchange, "{\"data\":[{\"id\":\"re_test_1\",\"status\":\"succeeded\","
                        + "\"metadata\":{\"local_refund_id\":\"" + LOCAL_REFUND_ID + "\"}}]}");
            }
        });
        server.start();
        provider = new StripeProvider("sk_test_local", "whsec_test_local",
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void createsCheckoutSessionAndReturnsRedirectUrl() {
        Optional<ProviderCheckout> checkout = provider.createCheckout(intent(),
                new PaymentInitiation("https://example.com/success",
                        "https://example.com/cancel"));

        assertTrue(checkout.isPresent());
        assertEquals("cs_test_1", checkout.get().providerReference());
        assertEquals("https://checkout.stripe.com/c/pay/cs_test_1",
                checkout.get().clientPayload());
    }

    @Test
    void queriesPaidStatus() {
        PaymentIntentEntity intent = intent();
        intent.setProviderReference("cs_test_1");

        assertEquals(Optional.of(true), provider.queryPaid(intent));
    }

    @Test
    void unconfiguredProviderFailsFast() {
        StripeProvider unconfigured = new StripeProvider("", "", "http://127.0.0.1:1");

        assertThrows(BareZenException.class, () -> unconfigured.createCheckout(intent(),
                new PaymentInitiation("https://example.com/s", "https://example.com/c")));
    }

    @Test
    void verifiesWebhookSignature() {
        String body = "{\"type\":\"checkout.session.completed\",\"data\":{\"object\":"
                + "{\"id\":\"cs_test_1\",\"payment_status\":\"paid\","
                + "\"amount_total\":1000,\"currency\":\"cny\"}}}";
        String timestamp = String.valueOf(java.time.Instant.now().getEpochSecond());

        assertEquals(Optional.of(new PaymentNotification("cs_test_1", 1000, "CNY")),
                provider.parseWebhook(webhookHeaders(body, timestamp), body));
    }

    @Test
    void rejectsStaleWebhookTimestamp() {
        String body = "{\"type\":\"checkout.session.completed\",\"data\":{\"object\":"
                + "{\"id\":\"cs_test_1\",\"payment_status\":\"paid\","
                + "\"amount_total\":1000,\"currency\":\"cny\"}}}";
        String timestamp = String.valueOf(
                java.time.Instant.now().getEpochSecond() - 3600);

        assertTrue(provider.parseWebhook(webhookHeaders(body, timestamp), body).isEmpty());
    }

    @Test
    void rejectsTamperedWebhookBody() {
        String body = "{\"type\":\"checkout.session.completed\",\"data\":{\"object\":"
                + "{\"id\":\"cs_test_1\",\"payment_status\":\"paid\","
                + "\"amount_total\":1000,\"currency\":\"cny\"}}}";
        String timestamp = String.valueOf(java.time.Instant.now().getEpochSecond());
        java.util.Map<String, String> headers = webhookHeaders(body, timestamp);

        assertTrue(provider.parseWebhook(headers, body.replace("1000", "1"))
                .isEmpty());
    }

    @Test
    void rejectsTamperedWebhookSignature() {
        String body = "{\"type\":\"checkout.session.completed\",\"data\":{\"object\":"
                + "{\"id\":\"cs_test_1\",\"payment_status\":\"paid\","
                + "\"amount_total\":1000,\"currency\":\"cny\"}}}";
        String timestamp = String.valueOf(java.time.Instant.now().getEpochSecond());
        java.util.Map<String, String> headers = webhookHeaders(timestamp, "deadbeef");

        assertTrue(provider.parseWebhook(headers, body).isEmpty());
    }

    @Test
    void rejectsUppercaseWebhookSignature() {
        String body = "{\"type\":\"checkout.session.completed\",\"data\":{\"object\":"
                + "{\"id\":\"cs_test_1\",\"payment_status\":\"paid\","
                + "\"amount_total\":1000,\"currency\":\"cny\"}}}";
        String timestamp = String.valueOf(java.time.Instant.now().getEpochSecond());
        String signature;
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    "whsec_test_local".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            signature = java.util.HexFormat.of().formatHex(mac.doFinal(
                    (timestamp + "." + body).getBytes(StandardCharsets.UTF_8))).toUpperCase();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
        java.util.Map<String, String> headers =
                java.util.Map.of("Stripe-Signature", "t=" + timestamp + ",v1=" + signature);

        assertTrue(provider.parseWebhook(headers, body).isEmpty());
    }

    @Test
    void rejectsEmptyWebhookSignature() {
        String body = "{\"type\":\"checkout.session.completed\",\"data\":{\"object\":"
                + "{\"id\":\"cs_test_1\",\"payment_status\":\"paid\","
                + "\"amount_total\":1000,\"currency\":\"cny\"}}}";
        String timestamp = String.valueOf(java.time.Instant.now().getEpochSecond());
        java.util.Map<String, String> headers =
                java.util.Map.of("Stripe-Signature", "t=" + timestamp + ",v1=");

        assertTrue(provider.parseWebhook(headers, body).isEmpty());
    }

    private static java.util.Map<String, String> webhookHeaders(String body, String timestamp) {
        String signature;
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    "whsec_test_local".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            signature = java.util.HexFormat.of().formatHex(mac.doFinal(
                    (timestamp + "." + body).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
        return java.util.Map.of("Stripe-Signature", "t=" + timestamp + ",v1=" + signature);
    }

    @Test
    void refundsThroughStripePaymentIntent() {
        PaymentIntentEntity intent = intent();
        intent.setProviderReference("cs_test_1");
        com.barezen.saas.payment.refund.RefundEntity refund =
                new com.barezen.saas.payment.refund.RefundEntity();
        refund.setId(UUID.randomUUID());
        refund.setAmount(500);

        RefundOutcome outcome = provider.refund(intent, refund);

        assertEquals(RefundStatus.SUCCEEDED, outcome.status());
        assertEquals("re_test_1", outcome.providerReference());
    }

    @Test
    void queriesRefundByProviderReferenceAndLocalMetadata() {
        PaymentIntentEntity intent = intent();
        intent.setProviderReference("cs_test_1");
        RefundEntity byReference = new RefundEntity();
        byReference.setId(LOCAL_REFUND_ID);
        byReference.setAmount(500);
        byReference.setProviderReference("re_test_1");

        Optional<RefundOutcome> queriedByReference =
                provider.queryRefund(intent, byReference);
        assertTrue(queriedByReference.isPresent());
        assertEquals(RefundStatus.SUCCEEDED, queriedByReference.get().status());

        RefundEntity byMetadata = new RefundEntity();
        byMetadata.setId(LOCAL_REFUND_ID);
        byMetadata.setAmount(500);
        Optional<RefundOutcome> queriedByMetadata = provider.queryRefund(intent, byMetadata);
        assertTrue(queriedByMetadata.isPresent());
        assertEquals("re_test_1", queriedByMetadata.get().providerReference());
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String json)
            throws java.io.IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    private static PaymentIntentEntity intent() {
        PaymentIntentEntity intent = new PaymentIntentEntity();
        intent.setId(UUID.randomUUID());
        intent.setAmount(1000);
        intent.setCurrency("CNY");
        intent.setDescription("BareZen 订阅");
        return intent;
    }
}
