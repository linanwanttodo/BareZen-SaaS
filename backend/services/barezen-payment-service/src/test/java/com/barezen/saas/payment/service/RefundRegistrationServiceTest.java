package com.barezen.saas.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundStatus;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 退款预登记测试。
 */
class RefundRegistrationServiceTest {

    private final RefundRepository refundRepository = mock(RefundRepository.class);
    private final RefundRegistrationService service =
            new RefundRegistrationService(refundRepository);

    @Test
    void reservesNewRefundAsRetryableRecord() {
        RefundEntity refund = refund();
        when(refundRepository.findByIdempotencyKey(refund.getIdempotencyKey()))
                .thenReturn(Optional.empty());

        service.reserve(refund);

        assertEquals(RefundStatus.FAILED, refund.getStatus());
        assertEquals("渠道退款处理中", refund.getLastError());
        assertNotNull(refund.getNextRetryAt());
        verify(refundRepository).saveAndFlush(refund);
    }

    @Test
    void reusesExistingRecordForSameIdempotencyKey() {
        RefundEntity refund = refund();
        RefundEntity existing = refund();
        existing.setId(refund.getId());
        when(refundRepository.findByIdempotencyKey(refund.getIdempotencyKey()))
                .thenReturn(Optional.of(existing));

        service.reserve(refund);

        assertEquals(RefundStatus.FAILED, existing.getStatus());
        verify(refundRepository).saveAndFlush(existing);
    }

    private static RefundEntity refund() {
        RefundEntity refund = new RefundEntity();
        refund.setId(UUID.randomUUID());
        refund.setPaymentIntentId(UUID.randomUUID());
        refund.setAmount(1000L);
        refund.setIdempotencyKey("refund-" + UUID.randomUUID());
        refund.setCreatedAt(Instant.now());
        return refund;
    }
}
