package com.barezen.saas.subscription.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.subscription.client.CatalogCheckoutDetail;
import com.barezen.saas.subscription.client.CatalogClient;
import com.barezen.saas.subscription.client.CreatePaymentIntentCommand;
import com.barezen.saas.subscription.client.PaymentClient;
import com.barezen.saas.subscription.client.PaymentIntent;
import com.barezen.saas.subscription.web.CheckoutSessionView;
import com.barezen.saas.subscription.web.PayCheckoutRequest;
import com.barezen.saas.subscription.web.PayCheckoutResponse;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 结账渠道编排单元测试。
 */
class CheckoutChannelTest {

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
    void initiatesChannelAndReturnsPendingRedirect() {
        UUID sessionId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();
        UUID priceId = UUID.randomUUID();
        CheckoutSessionView session = session(sessionId, planId, priceId);
        when(subscriptionService.findCheckoutSessionById(sessionId)).thenReturn(session);
        when(subscriptionService.findCustomerById(any())).thenReturn(
                new com.barezen.saas.subscription.web.CustomerView(UUID.randomUUID(),
                        UUID.randomUUID(), "buyer@example.com", "买家", null, "ACTIVE",
                        Instant.now(), Instant.now()));
        when(catalogClient.findCheckoutDetail(any(), any(), any()))
                .thenReturn(detail(planId, priceId));
        when(paymentClient.findByIdempotencyKey(any(), anyString())).thenReturn(Optional.empty());
        PaymentIntent created = intent(session, "alipay", null);
        when(paymentClient.createIntent(any(CreatePaymentIntentCommand.class))).thenReturn(created);
        PaymentIntent initiated = intent(session, "alipay", "https://openapi.alipay.com/gateway.do?x=1");
        when(paymentClient.initiateIntent(eq(created.id()), anyString(), anyString()))
                .thenReturn(initiated);

        PayCheckoutResponse response = checkoutService.pay(sessionId,
                new PayCheckoutRequest(null, "alipay", "https://checkout.example.com/checkout/" + sessionId));

        assertEquals("PENDING", response.status());
        assertEquals("alipay", response.provider());
        assertEquals(initiated.clientPayload(), response.clientPayload());
        assertNull(response.subscriptionId());
        verify(paymentClient).initiateIntent(eq(created.id()), anyString(), anyString());
    }

    private static CheckoutSessionView session(UUID id, UUID planId, UUID priceId) {
        return new CheckoutSessionView(id, UUID.randomUUID(), UUID.randomUUID(), planId, priceId,
                "OPEN", null, null, Instant.now().plusSeconds(1800), Instant.now(), null, null);
    }

    private static CatalogCheckoutDetail detail(UUID planId, UUID priceId) {
        return new CatalogCheckoutDetail(UUID.randomUUID(), "产品", planId, "套餐", "MONTH", 1,
                priceId, 9900, "CNY", true);
    }

    private static PaymentIntent intent(CheckoutSessionView session, String provider,
                                        String clientPayload) {
        return new PaymentIntent(UUID.randomUUID(), session.tenantId(), session.customerId(),
                null, 9900, "CNY", "REQUIRES_CONFIRMATION", provider, clientPayload,
                "desc", Instant.now().toString(), Instant.now().toString());
    }
}
