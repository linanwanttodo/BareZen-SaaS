package com.barezen.saas.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.notification.service.NotificationRules;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Notification 领域规则单元测试。
 */
class NotificationRulesTest {

    @Test
    void acceptsValidTemplateFields() {
        assertEquals("welcome-email", NotificationRules.requireCode(" welcome-email "));
        assertEquals("EMAIL", NotificationRules.requireChannel(" EMAIL "));
        assertEquals("欢迎使用", NotificationRules.requireSubject(" 欢迎使用 "));
        assertEquals("正文内容", NotificationRules.requireBody("正文内容"));
    }

    @Test
    void rejectsInvalidTemplateCode() {
        assertThrows(BareZenException.class, () -> NotificationRules.requireCode(null));
        assertThrows(BareZenException.class, () -> NotificationRules.requireCode("a"));
        assertThrows(BareZenException.class, () -> NotificationRules.requireCode("Welcome"));
        assertThrows(BareZenException.class, () -> NotificationRules.requireCode("1welcome"));
        assertThrows(BareZenException.class, () -> NotificationRules.requireCode("bad_code"));
        assertThrows(BareZenException.class,
                () -> NotificationRules.requireCode("a" + "b".repeat(49)));
    }

    @Test
    void rejectsUnsupportedChannel() {
        assertThrows(BareZenException.class, () -> NotificationRules.requireChannel("SMS"));
        assertThrows(BareZenException.class, () -> NotificationRules.requireChannel("email"));
        assertThrows(BareZenException.class, () -> NotificationRules.requireChannel(null));
    }

    @Test
    void validatesSubjectAndBodyLength() {
        assertThrows(BareZenException.class, () -> NotificationRules.requireSubject(" "));
        assertThrows(BareZenException.class,
                () -> NotificationRules.requireSubject("a".repeat(201)));
        assertThrows(BareZenException.class, () -> NotificationRules.requireBody(null));
        assertThrows(BareZenException.class, () -> NotificationRules.requireBody("   "));
        assertThrows(BareZenException.class,
                () -> NotificationRules.requireBody("a".repeat(5001)));
        assertEquals("a".repeat(5000), NotificationRules.requireBody("a".repeat(5000)));
    }

    @Test
    void validatesRecipientEmail() {
        assertEquals("user@example.com",
                NotificationRules.requireRecipient(" user@example.com "));
        assertThrows(BareZenException.class,
                () -> NotificationRules.requireRecipient("not-an-email"));
        assertThrows(BareZenException.class, () -> NotificationRules.requireRecipient("a@b"));
        assertThrows(BareZenException.class, () -> NotificationRules.requireRecipient(null));
        String tooLong = "a".repeat(310) + "@example.com";
        assertThrows(BareZenException.class,
                () -> NotificationRules.requireRecipient(tooLong));
    }

    @Test
    void payloadIsOptionalOpaqueText() {
        assertNull(NotificationRules.optionalPayload(null));
        assertEquals("{\"raw\":true}", NotificationRules.optionalPayload("{\"raw\":true}"));
        assertEquals("a".repeat(2000),
                NotificationRules.optionalPayload("a".repeat(2000)));
        assertThrows(BareZenException.class,
                () -> NotificationRules.optionalPayload("a".repeat(2001)));
    }

    @Test
    void onlyPendingAndFailedMessagesCanSend() {
        assertTrue(NotificationRules.canSend(NotificationRules.MESSAGE_PENDING));
        assertTrue(NotificationRules.canSend(NotificationRules.MESSAGE_FAILED));
        assertFalse(NotificationRules.canSend(NotificationRules.MESSAGE_SENT));
        assertFalse(NotificationRules.canSend("UNKNOWN"));
    }

    @Test
    void masksRecipientWithoutLeakingFullEmail() {
        String recipient = "alice@example.com";
        String masked = NotificationRules.maskRecipient(recipient);

        assertTrue(masked.contains("*"));
        assertNotEquals(recipient, masked);
        assertFalse(masked.contains("alice"));
        assertEquals("***", NotificationRules.maskRecipient(null));
        assertEquals("***", NotificationRules.maskRecipient("broken"));
    }

    @Test
    void truncatesErrorToSafeLength() {
        assertEquals("通知发送失败", NotificationRules.truncateError(null));
        assertEquals("通知发送失败", NotificationRules.truncateError("  "));
        assertEquals("发送失败", NotificationRules.truncateError("发送失败"));
        String truncated = NotificationRules.truncateError("a".repeat(400));
        assertEquals(NotificationRules.MAX_LAST_ERROR_LENGTH, truncated.length());
    }

    @Test
    void rendersPayloadPlaceholders() {
        assertEquals("已收到 99.00 CNY",
                NotificationRules.render("已收到 {{amountFormatted}} {{currency}}",
                        "{\"amountFormatted\":\"99.00\",\"currency\":\"CNY\"}"));
        assertEquals("你好 ", NotificationRules.render("你好 {{missing}}", "{}"));
        assertEquals("无变量", NotificationRules.render("无变量", null));
        assertEquals("无变量", NotificationRules.render("无变量", "not-json"));
        assertEquals("无变量", NotificationRules.render("无变量", "null"));
    }

    @Test
    void formatsMinorAmountByCurrency() {
        assertEquals("99.00", NotificationRules.formatMinorAmount(9900L, "CNY"));
        assertEquals("100", NotificationRules.formatMinorAmount(100L, "JPY"));
        assertEquals("1.234", NotificationRules.formatMinorAmount(1234L, "KWD"));
        assertEquals("", NotificationRules.formatMinorAmount(null, "CNY"));
    }

    @Test
    void requiresId() {
        UUID id = UUID.randomUUID();
        assertEquals(id, NotificationRules.requireId(id, "tenantId", "租户 ID"));
        assertThrows(BareZenException.class,
                () -> NotificationRules.requireId(null, "tenantId", "租户 ID"));
    }
}