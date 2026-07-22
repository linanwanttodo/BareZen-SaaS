package com.barezen.saas.billing;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.billing.invoice.InvoiceEntity;
import com.barezen.saas.billing.invoice.InvoiceRepository;
import com.barezen.saas.billing.invoice.InvoiceStatus;
import com.barezen.saas.billing.service.RefundInvoiceService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 全额退款账单冲正单元测试。
 */
class RefundInvoiceServiceTest {

    @Test
    void marksPaidInvoiceRefunded() {
        InvoiceRepository repository = mock(InvoiceRepository.class);
        UUID refundId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        when(repository.existsByRefundedRefundId(refundId)).thenReturn(false);
        InvoiceEntity invoice = new InvoiceEntity();
        invoice.setNumber("INV-202611-000001");
        when(repository.findFirstByCustomerIdAndTotalAndStatusOrderByCreatedAtDesc(
                customerId, 9900, InvoiceStatus.PAID)).thenReturn(Optional.of(invoice));
        RefundInvoiceService service = new RefundInvoiceService(repository);

        assertTrue(service.markRefunded(null, customerId, null, 9900, true));
        assertTrue(invoice.getStatus() == InvoiceStatus.REFUNDED);
        verify(repository).save(invoice);
    }

    @Test
    void matchesInvoiceBySubscriptionBeforeCustomerAmount() {
        InvoiceRepository repository = mock(InvoiceRepository.class);
        UUID refundId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        when(repository.existsByRefundedRefundId(refundId)).thenReturn(false);
        InvoiceEntity matched = new InvoiceEntity();
        InvoiceEntity sameAmountOtherSubscription = new InvoiceEntity();
        when(repository.findFirstBySubscriptionIdAndTotalAndStatusOrderByCreatedAtDesc(
                subscriptionId, 9900, InvoiceStatus.PAID)).thenReturn(Optional.of(matched));
        when(repository.findFirstByCustomerIdAndTotalAndStatusOrderByCreatedAtDesc(
                customerId, 9900, InvoiceStatus.PAID))
                .thenReturn(Optional.of(sameAmountOtherSubscription));
        RefundInvoiceService service = new RefundInvoiceService(repository);

        assertTrue(service.markRefunded(refundId, customerId, subscriptionId, 9900, true));
        assertTrue(matched.getStatus() == InvoiceStatus.REFUNDED);
        assertTrue(sameAmountOtherSubscription.getStatus() != InvoiceStatus.REFUNDED);
        verify(repository).save(matched);
        verify(repository, never()).save(sameAmountOtherSubscription);
    }

    @Test
    void partialRefundDoesNotTouchInvoice() {
        InvoiceRepository repository = mock(InvoiceRepository.class);
        RefundInvoiceService service = new RefundInvoiceService(repository);

        assertFalse(service.markRefunded(null, UUID.randomUUID(), null, 9900, false));
        verify(repository, never()).save(any());
    }

    @Test
    void duplicateRefundEventIsIdempotent() {
        InvoiceRepository repository = mock(InvoiceRepository.class);
        UUID refundId = UUID.randomUUID();
        when(repository.existsByRefundedRefundId(refundId)).thenReturn(true);
        RefundInvoiceService service = new RefundInvoiceService(repository);

        assertTrue(service.markRefunded(refundId, UUID.randomUUID(), null, 9900, true));
        verify(repository, never()).save(any());
    }

    @Test
    void missingPaidInvoiceReturnsFalse() {
        InvoiceRepository repository = mock(InvoiceRepository.class);
        UUID customerId = UUID.randomUUID();
        when(repository.findFirstByCustomerIdAndTotalAndStatusOrderByCreatedAtDesc(
                customerId, 9900, InvoiceStatus.PAID)).thenReturn(Optional.empty());
        RefundInvoiceService service = new RefundInvoiceService(repository);

        assertFalse(service.markRefunded(null, customerId, null, 9900, true));
        verify(repository, never()).save(any());
    }
}
