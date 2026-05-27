package com.barezen.saas.payment.service;

import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundStatus;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 退款预登记。
 *
 * <p>调用渠道前用独立事务落一条失败态记录：即使渠道已退款而主事务回滚，
 * 记录仍然存在，重试调度器可用同一退款号幂等重放，避免重复退款。</p>
 */
@Component
public class RefundRegistrationService {

    private final RefundRepository refundRepository;

    public RefundRegistrationService(RefundRepository refundRepository) {
        this.refundRepository = refundRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void reserve(RefundEntity refund) {
        RefundEntity reserved = refundRepository
                .findByIdempotencyKey(refund.getIdempotencyKey())
                .orElse(refund);
        reserved.setStatus(RefundStatus.FAILED);
        reserved.setLastError("渠道退款处理中");
        reserved.setNextRetryAt(Instant.now().plusSeconds(30));
        refundRepository.saveAndFlush(reserved);
    }
}
