package com.barezen.saas.subscription.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.subscription.client.CatalogCheckoutDetail;
import com.barezen.saas.subscription.client.CatalogClient;
import com.barezen.saas.subscription.client.PaymentClient;
import com.barezen.saas.subscription.client.PaymentIntent;
import com.barezen.saas.subscription.web.CheckoutSessionView;
import com.barezen.saas.subscription.web.CompleteCheckoutSessionRequest;
import com.barezen.saas.subscription.web.SubscriptionView;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 结账补偿对账：支付成功但会话未完成时补建订阅。
 */
class CheckoutReconciliationTest {

    private SubscriptionService subscriptionService;
    private CatalogClient catalogClient;
    private PaymentClient paymentClient;
    private CheckoutService checkoutService;

    @BeforeEach
    void setUp() {
        subscriptionService = mock(SubscriptionService.class);
        catalogClient = mock(CatalogClient.class);
        paymentClient = mock(PaymentClient.class);
        checkoutService = new CheckoutService(subscriptionService, catalogClient, paymentClient);
    }

    @Test
    void completesExpiredSessionWhenPaymentSucceeded() {
        CheckoutSessionView session = session();
        UUID paymentIntentId = UUID.randomUUID();
        when(subscriptionService.findExpiredOpenCheckoutSessions(any(), any(), any(), anyInt()))
                .thenReturn(List.of(session));
        when(paymentClient.findByIdempotencyKey(eq(session.tenantId()), eq("checkout-" + session.id())))
                .thenReturn(Optional.of(intent(paymentIntentId, "SUCCEEDED")));
        when(subscriptionService.findSubscriptionByCheckoutSessionId(session.id()))
                .thenReturn(Optional.empty());
        when(catalogClient.findCheckoutDetail(any(), any(), any()))
                .thenReturn(detail(session));
        SubscriptionView created = subscription(session);
        when(subscriptionService.completePaidCheckoutSession(eq(session.id()),
                any(CompleteCheckoutSessionRequest.class))).thenReturn(created);

        assertEquals(1, checkoutService.reconcilePaidSessions());

        verify(subscriptionService).completePaidCheckoutSession(eq(session.id()),
                any(CompleteCheckoutSessionRequest.class));
        verify(paymentClient).linkSubscription(paymentIntentId, created.id());
    }

    @Test
    void skipsSessionWithoutSuccessfulPayment() {
        CheckoutSessionView session = session();
        when(subscriptionService.findExpiredOpenCheckoutSessions(any(), any(), any(), anyInt()))
                .thenReturn(List.of(session));
        when(paymentClient.findByIdempotencyKey(any(), anyString()))
                .thenReturn(Optional.of(intent(UUID.randomUUID(), "REQUIRES_CONFIRMATION")));

        assertEquals(0, checkoutService.reconcilePaidSessions());

        verify(subscriptionService, never()).completePaidCheckoutSession(any(), any());
        verifyNoInteractions(catalogClient);
    }

    @Test
    void skipsSessionThatAlreadyHasSubscription() {
        CheckoutSessionView session = session();
        when(subscriptionService.findExpiredOpenCheckoutSessions(any(), any(), any(), anyInt()))
                .thenReturn(List.of(session));
        when(paymentClient.findByIdempotencyKey(any(), anyString()))
                .thenReturn(Optional.of(intent(UUID.randomUUID(), "SUCCEEDED")));
        when(subscriptionService.findSubscriptionByCheckoutSessionId(session.id()))
                .thenReturn(Optional.of(subscription(session)));

        assertEquals(0, checkoutService.reconcilePaidSessions());

        verify(subscriptionService, never()).completePaidCheckoutSession(any(), any());
        verifyNoInteractions(catalogClient);
    }

    @Test
    void keepsOtherSessionsRunningWhenCatalogUnavailable() {
        CheckoutSessionView first = session();
        CheckoutSessionView second = session();
        when(subscriptionService.findExpiredOpenCheckoutSessions(any(), any(), any(), anyInt()))
                .thenReturn(List.of(first, second));
        when(paymentClient.findByIdempotencyKey(any(), anyString()))
                .thenReturn(Optional.of(intent(UUID.randomUUID(), "SUCCEEDED")));
        when(subscriptionService.findSubscriptionByCheckoutSessionId(any()))
                .thenReturn(Optional.empty());
        when(catalogClient.findCheckoutDetail(any(), eq(first.planId()), eq(first.priceId())))
                .thenThrow(new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                        "目录服务暂时不可用", Map.of("service", "目录服务")));
        when(catalogClient.findCheckoutDetail(any(), eq(second.planId()), eq(second.priceId())))
                .thenReturn(detail(second));
        SubscriptionView created = subscription(second);
        when(subscriptionService.completePaidCheckoutSession(eq(second.id()),
                any(CompleteCheckoutSessionRequest.class))).thenReturn(created);

        assertEquals(1, checkoutService.reconcilePaidSessions());

        verify(subscriptionService).completePaidCheckoutSession(eq(second.id()),
                any(CompleteCheckoutSessionRequest.class));
    }

    @Test
    void scansBeyondFirstFullBatchOfAbandonedSessions() {
        Instant base = Instant.now().minusSeconds(3600);
        List<CheckoutSessionView> abandoned = new ArrayList<>();
        for (int index = 0; index < 50; index++) {
            abandoned.add(sessionAt(base.plusSeconds(index)));
        }
        CheckoutSessionView paid = sessionAt(base.plusSeconds(100));
        UUID paymentIntentId = UUID.randomUUID();
        CheckoutSessionView lastAbandoned = abandoned.get(49);

        when(subscriptionService.findExpiredOpenCheckoutSessions(any(), eq(Instant.EPOCH),
                eq(new UUID(0L, 0L)), eq(50))).thenReturn(abandoned);
        when(subscriptionService.findExpiredOpenCheckoutSessions(any(),
                eq(lastAbandoned.expiresAt()), eq(lastAbandoned.id()), eq(50)))
                .thenReturn(List.of(paid));
        when(paymentClient.findByIdempotencyKey(any(), anyString())).thenReturn(Optional.empty());
        when(paymentClient.findByIdempotencyKey(eq(paid.tenantId()),
                eq("checkout-" + paid.id())))
                .thenReturn(Optional.of(intent(paymentIntentId, "SUCCEEDED")));
        when(subscriptionService.findSubscriptionByCheckoutSessionId(paid.id()))
                .thenReturn(Optional.empty());
        when(catalogClient.findCheckoutDetail(any(), any(), any())).thenReturn(detail(paid));
        SubscriptionView created = subscription(paid);
        when(subscriptionService.completePaidCheckoutSession(eq(paid.id()),
                any(CompleteCheckoutSessionRequest.class))).thenReturn(created);

        assertEquals(1, checkoutService.reconcilePaidSessions());

        verify(subscriptionService).expireOldOpenCheckoutSessions(any());
        verify(subscriptionService).completePaidCheckoutSession(eq(paid.id()),
                any(CompleteCheckoutSessionRequest.class));
        verify(paymentClient).linkSubscription(paymentIntentId, created.id());
    }

    @Test
    void reportsZeroWhenNoExpiredSessions() {
        when(subscriptionService.findExpiredOpenCheckoutSessions(any(), any(), any(), anyInt()))
                .thenReturn(List.of());

        assertEquals(0, checkoutService.reconcilePaidSessions());

        verifyNoInteractions(paymentClient, catalogClient);
    }

    private static CheckoutSessionView session() {
        return sessionAt(Instant.now().minusSeconds(60));
    }

    private static CheckoutSessionView sessionAt(Instant expiresAt) {
        Instant createdAt = expiresAt.minusSeconds(1800);
        return new CheckoutSessionView(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "OPEN",
                "https://example.com/success", "https://example.com/cancel",
                expiresAt, createdAt, null, null);
    }

    private static PaymentIntent intent(UUID id, String status) {
        return new PaymentIntent(id, UUID.randomUUID(), UUID.randomUUID(), null, 9900,
                "CNY", status, "stripe", null, "desc", Instant.now().toString(),
                Instant.now().toString());
    }

    private static CatalogCheckoutDetail detail(CheckoutSessionView session) {
        return new CatalogCheckoutDetail(UUID.randomUUID(), "产品", session.planId(), "套餐",
                "MONTH", 1, session.priceId(), 9900, "CNY", true);
    }

    private static SubscriptionView subscription(CheckoutSessionView session) {
        Instant now = Instant.now();
        return new SubscriptionView(UUID.randomUUID(), session.tenantId(),
                session.customerId(), session.planId(), session.priceId(), "ACTIVE",
                now, now.plusSeconds(30L * 86_400), false, now, now, null, null);
    }
}
