package com.barezen.saas.payment.service;

import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundStatus;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * PENDING 退款对账：按 nextRetryAt 扫描，查询渠道后收敛为成功、失败或继续等待。
 */
@Service
public class RefundReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(RefundReconciliationService.class);

    private final RefundRepository refundRepository;
    private final PaymentService paymentService;

    public RefundReconciliationService(RefundRepository refundRepository,
                                       PaymentService paymentService) {
        this.refundRepository = refundRepository;
        this.paymentService = paymentService;
    }

    public int reconcilePending() {
        List<RefundEntity> pending = refundRepository
                .findTop20ByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                        RefundStatus.PENDING, Instant.now());
        int reconciled = 0;
        for (RefundEntity refund : pending) {
            try {
                paymentService.reconcileRefund(refund.getId());
                reconciled++;
            } catch (RuntimeException exception) {
                log.warn("退款对账失败，等待下一轮: refundId={}", refund.getId());
            }
        }
        return reconciled;
    }
}
