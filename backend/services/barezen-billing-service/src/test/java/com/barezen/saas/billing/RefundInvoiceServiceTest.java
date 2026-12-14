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
    void refundWithoutSubscriptionIsSkipped() {
        InvoiceRepository repository = mock(InvoiceRepository.class);
        RefundInvoiceService service = new RefundInvoiceService(repository);

        assertFalse(service.markRefunded(null, UUID.randomUUID(), null, 9900, true));
        verify(repository, never()).save(any());
    }

    @Test
    void matchesInvoiceBySubscriptionOnly() {
        InvoiceRepository repository = mock(InvoiceRepository.class);
        UUID refundId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        when(repository.existsByRefundedRefundId(refundId)).thenReturn(false);
        InvoiceEntity matched = new InvoiceEntity();
        when(repository.findFirstBySubscriptionIdAndTotalAndStatusOrderByCreatedAtDesc(
                subscriptionId, 9900, InvoiceStatus.PAID)).thenReturn(Optional.of(matched));
        RefundInvoiceService service = new RefundInvoiceService(repository);

        assertTrue(service.markRefunded(refundId, customerId, subscriptionId, 9900, true));
        assertTrue(matched.getStatus() == InvoiceStatus.REFUNDED);
        verify(repository).save(matched);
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
        UUID subscriptionId = UUID.randomUUID();
        when(repository.findFirstBySubscriptionIdAndTotalAndStatusOrderByCreatedAtDesc(
                subscriptionId, 9900, InvoiceStatus.PAID)).thenReturn(Optional.empty());
        RefundInvoiceService service = new RefundInvoiceService(repository);

        assertFalse(service.markRefunded(null, UUID.randomUUID(), subscriptionId, 9900, true));
        verify(repository, never()).save(any());
    }
}
