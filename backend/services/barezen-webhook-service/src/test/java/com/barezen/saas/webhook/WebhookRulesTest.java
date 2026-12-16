package com.barezen.saas.webhook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.webhook.delivery.WebhookSignatures;
import com.barezen.saas.webhook.service.WebhookRules;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Webhook 领域规则与签名单元测试。
 */
class WebhookRulesTest {

    private static final String TEST_SECRET = "0123456789abcdef";

    @Test
    void signatureIsStable() {
        String signature = WebhookSignatures.sign(TEST_SECRET, "1700000000",
                "evt-00000001", "order.created", "{\"event\":\"test\"}");

        assertEquals(64, signature.length());
        assertEquals(signature, signature.toLowerCase());
        assertEquals(signature, WebhookSignatures.sign(TEST_SECRET, "1700000000",
                "evt-00000001", "order.created", "{\"event\":\"test\"}"));
    }

    @Test
    void signatureChangesWithPayload() {
        String first = WebhookSignatures.sign(TEST_SECRET, "1700000000",
                "evt-00000001", "order.created", "{\"a\":1}");
        String second = WebhookSignatures.sign(TEST_SECRET, "1700000000",
                "evt-00000001", "order.created", "{\"a\":2}");

        assertNotEquals(first, second);
    }

    @Test
    void signatureCoversEventHeaders() {
        String base = WebhookSignatures.sign(TEST_SECRET, "1700000000",
                "evt-00000001", "order.created", "{}");
        String changedId = WebhookSignatures.sign(TEST_SECRET, "1700000000",
                "evt-00000002", "order.created", "{}");
        String changedType = WebhookSignatures.sign(TEST_SECRET, "1700000000",
                "evt-00000001", "order.paid", "{}");

        assertNotEquals(base, changedId);
        assertNotEquals(base, changedType);
    }

    @Test
    void acceptsHttpAndHttpsUrls() {
        assertEquals("https://example.com/hook",
                WebhookRules.requireUrl(" https://example.com/hook "));
        assertEquals("http://example.com/hook",
                WebhookRules.requireUrl("http://example.com/hook"));
    }

    @Test
    void rejectsInvalidSchemeAndLongUrl() {
        assertThrows(BareZenException.class, () -> WebhookRules.requireUrl("ftp://example.com"));
        assertThrows(BareZenException.class,
                () -> WebhookRules.requireUrl("https://example.com/" + "a".repeat(500)));
        assertThrows(BareZenException.class, () -> WebhookRules.requireUrl(" "));
    }

    @Test
    void validatesEvents() {
        String stored = WebhookRules.requireEvents(
                List.of("order.created", "order.created", "invoice.paid"));
        assertEquals("order.created,invoice.paid", stored);
        assertEquals(List.of("order.created", "invoice.paid"),
                WebhookRules.splitEvents(stored));

        assertThrows(BareZenException.class, () -> WebhookRules.requireEvents(List.of()));
        assertThrows(BareZenException.class,
                () -> WebhookRules.requireEvents(List.of("Order.Created")));
        assertThrows(BareZenException.class,
                () -> WebhookRules.requireEvents(List.of("ab")));
    }

    @Test
    void validatesPayloadAsJson() {
        assertEquals("{\"orderId\":\"A1\"}",
                WebhookRules.requirePayload("{\"orderId\":\"A1\"}"));
        assertThrows(BareZenException.class, () -> WebhookRules.requirePayload("not-json"));
        assertThrows(BareZenException.class,
                () -> WebhookRules.requirePayload("{\"a\":\"" + "a".repeat(10_000) + "\"}"));
    }

    @Test
    void backoffFollowsScheduleAndStopsAfterMaxAttempts() {
        assertEquals(30_000L, WebhookRules.backoffMillis(1));
        assertEquals(120_000L, WebhookRules.backoffMillis(2));
        assertEquals(600_000L, WebhookRules.backoffMillis(3));
        assertEquals(3_600_000L, WebhookRules.backoffMillis(4));
        assertEquals(21_600_000L, WebhookRules.backoffMillis(5));
        assertEquals(-1L, WebhookRules.backoffMillis(6));
        assertThrows(IllegalArgumentException.class, () -> WebhookRules.backoffMillis(0));
        assertEquals(5, WebhookRules.MAX_ATTEMPTS);
    }

    @Test
    void masksSecretWithoutLeakingOriginal() {
        String secret = "0123456789abcdef";
        String masked = WebhookRules.maskSecret(secret);

        assertTrue(masked.contains("*"));
        assertNotEquals(secret, masked);
        assertFalse(masked.contains(secret));
    }
}