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

    @Test
    void signatureIsStable() {
        String signature = WebhookSignatures.sign("0123456789abcdef", "1700000000",
                "{\"event\":\"test\"}");

        assertEquals("b9005c057dcc1e213fabfcf201ebc5a9d7ec8f55d7e3df7434020c39c458beb3",
                signature);
        assertEquals(signature, signature.toLowerCase());
    }

    @Test
    void signatureChangesWithPayload() {
        String first = WebhookSignatures.sign("0123456789abcdef", "1700000000", "{\"a\":1}");
        String second = WebhookSignatures.sign("0123456789abcdef", "1700000000", "{\"a\":2}");

        assertNotEquals(first, second);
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
        assertEquals(1_000L, WebhookRules.backoffMillis(1));
        assertEquals(2_000L, WebhookRules.backoffMillis(2));
        assertEquals(4_000L, WebhookRules.backoffMillis(3));
        assertEquals(8_000L, WebhookRules.backoffMillis(4));
        assertEquals(16_000L, WebhookRules.backoffMillis(5));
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