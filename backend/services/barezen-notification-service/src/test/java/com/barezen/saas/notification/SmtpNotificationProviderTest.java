package com.barezen.saas.notification;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.notification.delivery.DeliveryResult;
import com.barezen.saas.notification.delivery.NotificationRequest;
import com.barezen.saas.notification.delivery.SmtpNotificationProvider;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.env.MockEnvironment;

/**
 * SMTP 渠道单元测试，不连接真实邮件服务器。
 */
class SmtpNotificationProviderTest {

    private JavaMailSender mailSender;
    private SmtpNotificationProvider provider;

    @BeforeEach
    void setUp() {
        mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(
                Session.getInstance(new Properties())));
        provider = new SmtpNotificationProvider(mailSender, "no-reply@example.com",
                false, false, new MockEnvironment());
    }

    @Test
    void sendsMessageThroughMailSender() {
        DeliveryResult result = provider.send(request());

        assertTrue(result.success());
        verify(mailSender).send(any(MimeMessage.class));
    }

    @Test
    void returnsSafeFailureWhenMailSenderFails() {
        doThrow(new MailSendException("smtp down")).when(mailSender)
                .send(any(MimeMessage.class));

        DeliveryResult result = provider.send(request());

        assertFalse(result.success());
        assertTrue(result.errorMessage() != null && !result.errorMessage().contains("smtp down"));
    }

    @Test
    void prodRejectsPlaintextSmtp() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class, () -> new SmtpNotificationProvider(
                mailSender, "no-reply@example.com", false, false, environment));
    }

    @Test
    void prodAllowsStartTls() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertDoesNotThrow(() -> new SmtpNotificationProvider(
                mailSender, "no-reply@example.com", true, false, environment));
    }

    @Test
    void prodAllowsImplicitTls() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertDoesNotThrow(() -> new SmtpNotificationProvider(
                mailSender, "no-reply@example.com", false, true, environment));
    }

    @Test
    void devAllowsLocalPlaintextSmtp() {
        MockEnvironment environment = new MockEnvironment();

        assertDoesNotThrow(() -> new SmtpNotificationProvider(
                mailSender, "no-reply@example.com", false, false, environment));
    }

    private static NotificationRequest request() {
        return new NotificationRequest("payment-receipt", "buyer@example.com",
                "支付成功回执", "感谢您的付款。");
    }
}
