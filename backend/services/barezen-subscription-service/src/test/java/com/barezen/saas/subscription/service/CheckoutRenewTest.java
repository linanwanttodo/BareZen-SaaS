package com.barezen.saas.subscription.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.subscription.client.CatalogCheckoutDetail;
import com.barezen.saas.subscription.client.CatalogClient;
import com.barezen.saas.subscription.client.PaymentClient;
import com.barezen.saas.subscription.client.PaymentIntent;
import com.barezen.saas.subscription.web.RenewSubscriptionRequest;
import com.barezen.saas.subscription.web.SubscriptionView;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * 续费必须先在支付服务原子占用支付意图，占用失败不能顺延周期。
 */
class CheckoutRenewTest {

    private final SubscriptionService subscriptionService = mock(SubscriptionService.class);
    private final CatalogClient catalogClient = mock(CatalogClient.class);
    private final PaymentClient paymentClient = mock(PaymentClient.class);
    private final CheckoutService checkoutService =
            new CheckoutService(subscriptionService, catalogClient, paymentClient);

    @Test
    void claimsPaymentBeforeRenewingPeriod() {
        UUID subscriptionId = UUID.randomUUID();
        UUID intentId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(paymentClient.findById(intentId))
                .thenReturn(Optional.of(intent(intentId, subscriptionId, customerId)));
        when(subscriptionService.findSubscriptionById(subscriptionId))
                .thenReturn(subscription(subscriptionId, tenantId, customerId));
        when(catalogClient.findCheckoutDetail(any(), any(), any()))
                .thenReturn(detail());
        SubscriptionView renewed = subscription(subscriptionId, tenantId, customerId);
        when(subscriptionService.renewSubscription(any(), any())).thenReturn(renewed);

        SubscriptionView result = checkoutService.renewSubscription(
                subscriptionId, new RenewSubscriptionRequest(intentId.toString()));

        assertEquals(renewed, result);
        InOrder order = inOrder(paymentClient, subscriptionService);
        order.verify(paymentClient).claimForRenewal(intentId, subscriptionId);
        order.verify(subscriptionService).renewSubscription(any(), any());
    }

    @Test
    void consumedIntentAbortsRenewal() {
        UUID subscriptionId = UUID.randomUUID();
        UUID intentId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        when(paymentClient.findById(intentId))
                .thenReturn(Optional.of(intent(intentId, subscriptionId, customerId)));
        when(subscriptionService.findSubscriptionById(subscriptionId))
                .thenReturn(subscription(subscriptionId, UUID.randomUUID(), customerId));
        when(catalogClient.findCheckoutDetail(any(), any(), any()))
                .thenReturn(detail());
        when(paymentClient.claimForRenewal(intentId, subscriptionId))
                .thenThrow(new BareZenException(CommonErrorCode.CONFLICT,
                        "支付意图已被使用", Map.of()));

        assertThrows(BareZenException.class, () -> checkoutService.renewSubscription(
                subscriptionId, new RenewSubscriptionRequest(intentId.toString())));
        verify(subscriptionService, never()).renewSubscription(any(), any());
    }

    private static PaymentIntent intent(UUID id, UUID subscriptionId, UUID customerId) {
        // 已关联订阅的意图在真实支付服务里会被 renewal-claim 拒绝
        return new PaymentIntent(id, UUID.randomUUID(), customerId, subscriptionId,
                9900L, "CNY", "SUCCEEDED", "manual", null, null, null, null);
    }

    private static SubscriptionView subscription(UUID id, UUID tenantId, UUID customerId) {
        return new SubscriptionView(id, tenantId, customerId, UUID.randomUUID(),
                UUID.randomUUID(), "ACTIVE", Instant.now(), Instant.now().plusSeconds(86400),
                false, Instant.now(), Instant.now(), null, null);
    }

    private static CatalogCheckoutDetail detail() {
        return new CatalogCheckoutDetail(UUID.randomUUID(), "产品", UUID.randomUUID(), "套餐",
                "MONTH", 1, UUID.randomUUID(), 9900L, "CNY", true);
    }
}
