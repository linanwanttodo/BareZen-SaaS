package com.barezen.saas.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.intent.PaymentIntentRepository;
import com.barezen.saas.payment.intent.PaymentIntentStatus;
import com.barezen.saas.payment.messaging.PaymentEventPublisher;
import com.barezen.saas.payment.provider.PaymentNotification;
import com.barezen.saas.payment.provider.PaymentProvider;
import com.barezen.saas.payment.refund.RefundRepository;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 渠道回调金额校验。
 *
 * <p>签名、商户号正确但金额或币种与支付意图不一致时，不得把支付置为成功。</p>
 */
class PaymentCallbackValidationTest {

    private final PaymentIntentRepository intentRepository = mock(PaymentIntentRepository.class);
    private final RefundRepository refundRepository = mock(RefundRepository.class);
    private final PaymentEventPublisher publisher = mock(PaymentEventPublisher.class);
    private final PaymentProvider provider = mock(PaymentProvider.class);
    private PaymentService service;
    private PaymentIntentEntity intent;

    @BeforeEach
    void setUp() {
        service = new PaymentService(intentRepository, refundRepository,
                Map.of("alipay", provider), publisher, mock(RefundStateService.class),
                new com.barezen.saas.payment.service.ReadCommittedQueries(intentRepository));
        intent = new PaymentIntentEntity();
        intent.setId(UUID.randomUUID());
        intent.setTenantId(UUID.randomUUID());
        intent.setCustomerId(UUID.randomUUID());
        intent.setAmount(9900);
        intent.setCurrency("CNY");
        intent.setProvider("alipay");
        intent.setStatus(PaymentIntentStatus.REQUIRES_CONFIRMATION);
        when(intentRepository.findById(intent.getId()))
                .thenReturn(Optional.of(intent));
        when(intentRepository.findByIdForUpdate(intent.getId()))
                .thenReturn(Optional.of(intent));
    }

    @Test
    void rejectsManualWhenChannelDisabled() {
        BareZenException exception = assertThrows(BareZenException.class,
                () -> service.createIntent(new com.barezen.saas.payment.web.CreatePaymentIntentRequest(
                        UUID.randomUUID(), UUID.randomUUID(), null, 9900L, "CNY",
                        "测试", "idem-1", null)));

        assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
    }

    @Test
    void rejectsCallbackWithLowerAmount() {
        BareZenException exception = assertThrows(BareZenException.class,
                () -> service.confirmByCallback("alipay",
                        new PaymentNotification(intent.getId().toString(), 1,
                                PaymentNotification.PLACEHOLDER_CURRENCY)));

        assertEquals(CommonErrorCode.CONFLICT, exception.errorCode());
        assertEquals(PaymentIntentStatus.REQUIRES_CONFIRMATION, intent.getStatus());
        verify(intentRepository, never()).save(any());
        verify(publisher, never()).publishIntentSucceeded(any());
    }

    @Test
    void rejectsCallbackWithDifferentCurrency() {
        BareZenException exception = assertThrows(BareZenException.class,
                () -> service.confirmByCallback("alipay",
                        new PaymentNotification(intent.getId().toString(), 9900, "USD")));

        assertEquals(CommonErrorCode.CONFLICT, exception.errorCode());
        assertEquals(PaymentIntentStatus.REQUIRES_CONFIRMATION, intent.getStatus());
        verify(publisher, never()).publishIntentSucceeded(any());
    }

    @Test
    void acceptsCallbackWithPlaceholderCurrency() {
        service.confirmByCallback("alipay",
                new PaymentNotification(intent.getId().toString(), 9900,
                        PaymentNotification.PLACEHOLDER_CURRENCY));

        assertEquals(PaymentIntentStatus.SUCCEEDED, intent.getStatus());
        verify(publisher).publishIntentSucceeded(intent);
    }

    @Test
    void acceptsMatchingCallback() {
        service.confirmByCallback("alipay",
                new PaymentNotification(intent.getId().toString(), 9900, "CNY"));

        assertEquals(PaymentIntentStatus.SUCCEEDED, intent.getStatus());
        verify(publisher).publishIntentSucceeded(intent);
    }
}
