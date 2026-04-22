package com.barezen.saas.payment.service;

import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.messaging.PaymentEventPublisher;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundRetryPolicy;
import com.barezen.saas.payment.refund.RefundStatus;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 退款失败记录。
 *
 * <p>渠道失败会回滚主事务，失败记录必须用独立事务保存，
 * 并发布退款失败事件，避免本地看不到失败。</p>
 */
@Component
public class RefundFailureRecorder {

    private static final int MAX_ERROR_LENGTH = 300;

    private final RefundRepository refundRepository;
    private final PaymentEventPublisher paymentEventPublisher;

    public RefundFailureRecorder(RefundRepository refundRepository,
                                 PaymentEventPublisher paymentEventPublisher) {
        this.refundRepository = refundRepository;
        this.paymentEventPublisher = paymentEventPublisher;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(PaymentIntentEntity intent, UUID refundId, long amount, String reason,
                       String idempotencyKey, String error) {
        RefundEntity refund = refundRepository.findByIdempotencyKey(idempotencyKey)
                .orElseGet(() -> {
                    RefundEntity created = new RefundEntity();
                    // 重试必须复用首次调用渠道时的退款号，避免渠道侧重复退款
                    created.setId(refundId);
                    created.setPaymentIntentId(intent.getId());
                    created.setAmount(amount);
                    created.setReason(reason);
                    created.setIdempotencyKey(idempotencyKey);
                    created.setCreatedAt(Instant.now());
                    return created;
                });
        refund.setStatus(RefundStatus.FAILED);
        refund.setLastError(truncate(error));
        int attempts = refund.getRetryCount() + 1;
        refund.setRetryCount(attempts);
        refund.setNextRetryAt(RefundRetryPolicy.nextRetryAt(attempts, Instant.now()).orElse(null));
        refundRepository.save(refund);
        paymentEventPublisher.publishRefundFailed(intent, refund, refund.getLastError());
    }

    private static String truncate(String error) {
        String safe = error == null || error.isBlank() ? "渠道退款失败" : error;
        return safe.length() <= MAX_ERROR_LENGTH ? safe : safe.substring(0, MAX_ERROR_LENGTH);
    }
}
