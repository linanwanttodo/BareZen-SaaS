package com.barezen.saas.notification;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.notification.client.CustomerClient;
import com.barezen.saas.notification.client.CustomerContact;
import com.barezen.saas.notification.service.NotificationService;
import com.barezen.saas.notification.service.PaymentReceiptService;
import com.barezen.saas.notification.service.RefundFailureNotificationService;
import com.barezen.saas.notification.service.RefundReceiptService;
import com.barezen.saas.notification.service.SubscriptionWelcomeService;
import com.barezen.saas.notification.web.CreateMessageRequest;
import com.barezen.saas.notification.web.MessageView;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 支付成功回执通知单元测试。
 */
class NotificationEventTest {

    private NotificationService notificationService;
    private CustomerClient customerClient;
    private PaymentReceiptService paymentReceiptService;
    private SubscriptionWelcomeService welcomeService;
    private RefundReceiptService refundReceiptService;
    private RefundFailureNotificationService refundFailureService;

    @BeforeEach
    void setUp() {
        notificationService = mock(NotificationService.class);
        customerClient = mock(CustomerClient.class);
        paymentReceiptService = new PaymentReceiptService(notificationService, customerClient);
        welcomeService = new SubscriptionWelcomeService(notificationService, customerClient);
        refundReceiptService = new RefundReceiptService(notificationService, customerClient);
        refundFailureService = new RefundFailureNotificationService(
                notificationService, customerClient);
    }

    @Test
    void sendsReceiptToCustomerOfMatchingTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        when(notificationService.hasTemplate(PaymentReceiptService.TEMPLATE_CODE)).thenReturn(true);
        when(customerClient.findCustomer(customerId)).thenReturn(Optional.of(
                new CustomerContact(customerId, tenantId, "buyer@example.com", "买家", "ACTIVE")));
        when(notificationService.createMessage(any(CreateMessageRequest.class)))
                .thenReturn(new MessageView(messageId, tenantId, "buyer@example.com",
                        PaymentReceiptService.TEMPLATE_CODE, "{}", "PENDING", null,
                        Instant.now(), null));

        boolean handled = paymentReceiptService.handle(envelope(tenantId, customerId));

        assertTrue(handled);
        verify(notificationService).createMessage(any(CreateMessageRequest.class));
        verify(notificationService).sendMessage(messageId);
    }

    @Test
    void skipsWhenTemplateMissing() {
        when(notificationService.hasTemplate(PaymentReceiptService.TEMPLATE_CODE))
                .thenReturn(false);

        boolean handled = paymentReceiptService.handle(
                envelope(UUID.randomUUID(), UUID.randomUUID()));

        assertFalse(handled);
        verifyNoInteractions(customerClient);
    }

    @Test
    void skipsWhenCustomerBelongsToAnotherTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        when(notificationService.hasTemplate(PaymentReceiptService.TEMPLATE_CODE)).thenReturn(true);
        when(customerClient.findCustomer(customerId)).thenReturn(Optional.of(
                new CustomerContact(customerId, UUID.randomUUID(), "other@example.com",
                        "他人", "ACTIVE")));

        boolean handled = paymentReceiptService.handle(envelope(tenantId, customerId));

        assertFalse(handled);
        verify(notificationService, org.mockito.Mockito.never())
                .createMessage(any(CreateMessageRequest.class));
    }

    @Test
    void sendsWelcomeMessageForSubscriptionCreated() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        when(notificationService.hasTemplate(SubscriptionWelcomeService.TEMPLATE_CODE))
                .thenReturn(true);
        when(customerClient.findCustomer(customerId)).thenReturn(Optional.of(
                new CustomerContact(customerId, tenantId, "buyer@example.com", "买家", "ACTIVE")));
        when(notificationService.createMessage(any(CreateMessageRequest.class)))
                .thenReturn(new MessageView(messageId, tenantId, "buyer@example.com",
                        SubscriptionWelcomeService.TEMPLATE_CODE, "{}", "PENDING", null,
                        Instant.now(), null));

        boolean handled = welcomeService.handle(subscriptionEnvelope(tenantId, customerId));

        assertTrue(handled);
        verify(notificationService).sendMessage(messageId);
    }

    @Test
    void skipsWelcomeWhenCustomerMissing() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        when(notificationService.hasTemplate(SubscriptionWelcomeService.TEMPLATE_CODE))
                .thenReturn(true);
        when(customerClient.findCustomer(customerId)).thenReturn(Optional.empty());

        assertFalse(welcomeService.handle(subscriptionEnvelope(tenantId, customerId)));
        verify(notificationService, org.mockito.Mockito.never())
                .createMessage(any(CreateMessageRequest.class));
    }

    @Test
    void sendsRefundReceipt() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        when(notificationService.hasTemplate(RefundReceiptService.TEMPLATE_CODE))
                .thenReturn(true);
        when(customerClient.findCustomer(customerId)).thenReturn(Optional.of(
                new CustomerContact(customerId, tenantId, "buyer@example.com", "买家", "ACTIVE")));
        when(notificationService.createMessage(any(CreateMessageRequest.class)))
                .thenReturn(new MessageView(messageId, tenantId, "buyer@example.com",
                        RefundReceiptService.TEMPLATE_CODE, "{}", "PENDING", null,
                        Instant.now(), null));

        boolean handled = refundReceiptService.handle(refundEnvelope(tenantId, customerId));

        assertTrue(handled);
        verify(notificationService).sendMessage(messageId);
    }

    @Test
    void sendsRefundFailureNotice() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        when(notificationService.hasTemplate(RefundFailureNotificationService.TEMPLATE_CODE))
                .thenReturn(true);
        when(customerClient.findCustomer(customerId)).thenReturn(Optional.of(
                new CustomerContact(customerId, tenantId, "buyer@example.com", "买家", "ACTIVE")));
        when(notificationService.createMessage(any(CreateMessageRequest.class)))
                .thenReturn(new MessageView(messageId, tenantId, "buyer@example.com",
                        RefundFailureNotificationService.TEMPLATE_CODE, "{}", "PENDING", null,
                        Instant.now(), null));

        assertTrue(refundFailureService.handle(refundFailureEnvelope(tenantId, customerId)));
        verify(notificationService).sendMessage(messageId);
    }

    private static EventEnvelope refundFailureEnvelope(UUID tenantId, UUID customerId) {
        return new EventEnvelope(UUID.randomUUID(),
                RefundFailureNotificationService.EVENT_TYPE, 1, Instant.now(),
                "test-service", tenantId.toString(), "payment_refund",
                UUID.randomUUID().toString(), null, null,
                Map.<String, Object>of("customerId", customerId.toString(),
                        "refundId", UUID.randomUUID().toString(),
                        "paymentIntentId", UUID.randomUUID().toString(),
                        "amount", 500, "currency", "CNY", "error", "渠道退款失败"));
    }

    private static EventEnvelope refundEnvelope(UUID tenantId, UUID customerId) {
        return new EventEnvelope(UUID.randomUUID(), RefundReceiptService.EVENT_TYPE, 1,
                Instant.now(), "test-service", tenantId.toString(), "payment_refund",
                UUID.randomUUID().toString(), null, null,
                Map.<String, Object>of("customerId", customerId.toString(),
                        "refundId", UUID.randomUUID().toString(),
                        "paymentIntentId", UUID.randomUUID().toString(),
                        "amount", 500, "refundedTotal", 500, "currency", "CNY"));
    }

    private static EventEnvelope subscriptionEnvelope(UUID tenantId, UUID customerId) {
        return new EventEnvelope(UUID.randomUUID(), SubscriptionWelcomeService.EVENT_TYPE, 1,
                Instant.now(), "test-service", tenantId.toString(), "subscription",
                UUID.randomUUID().toString(), null, null,
                Map.<String, Object>of("customerId", customerId.toString(),
                        "subscriptionId", UUID.randomUUID().toString(),
                        "planId", UUID.randomUUID().toString(),
                        "status", "ACTIVE"));
    }

    private static EventEnvelope envelope(UUID tenantId, UUID customerId) {
        return new EventEnvelope(UUID.randomUUID(), PaymentReceiptService.EVENT_TYPE, 1,
                Instant.now(), "test-service", tenantId.toString(), "payment_intent",
                UUID.randomUUID().toString(), null, null,
                Map.<String, Object>of("customerId", customerId.toString(),
                        "paymentIntentId", UUID.randomUUID().toString(),
                        "amount", 9900, "currency", "CNY"));
    }
}