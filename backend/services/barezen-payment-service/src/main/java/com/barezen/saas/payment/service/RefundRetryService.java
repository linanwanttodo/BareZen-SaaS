package com.barezen.saas.payment.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundStatus;
import com.barezen.saas.payment.web.CreateRefundRequest;
import com.barezen.saas.payment.web.RefundView;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 退款重试：只允许 FAILED 退款使用原幂等键重新调用渠道。
 */
@Service
public class RefundRetryService {

    private static final Logger log = LoggerFactory.getLogger(RefundRetryService.class);

    private final RefundRepository refundRepository;
    private final PaymentService paymentService;

    public RefundRetryService(RefundRepository refundRepository, PaymentService paymentService) {
        this.refundRepository = refundRepository;
        this.paymentService = paymentService;
    }

    /**
     * 扫描到期的失败退款并重试，返回处理数量。
     */
    public int retryDueRefunds() {
        List<RefundEntity> due = refundRepository
                .findTop20ByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                        RefundStatus.FAILED, Instant.now());
        int retried = 0;
        for (RefundEntity refund : due) {
            try {
                retry(refund.getId());
                retried++;
            } catch (RuntimeException exception) {
                // 失败记录由独立事务更新，下一轮按新的 nextRetryAt 继续
                log.warn("退款自动重试失败: refundId={}", refund.getId());
            }
        }
        return retried;
    }

    public RefundView retry(UUID refundId) {
        RefundEntity refund = refundRepository.findById(refundId)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "退款不存在", Map.of("id", "退款不存在")));
        if (refund.getStatus() != RefundStatus.FAILED) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "只有失败退款可以重试", Map.of("status", "当前退款状态不允许重试"));
        }
        return paymentService.createRefund(refund.getPaymentIntentId(),
                new CreateRefundRequest(refund.getAmount(), refund.getReason(),
                        refund.getIdempotencyKey()));
    }
}
