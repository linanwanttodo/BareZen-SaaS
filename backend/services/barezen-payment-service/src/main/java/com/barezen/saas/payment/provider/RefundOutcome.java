package com.barezen.saas.payment.provider;

import com.barezen.saas.payment.refund.RefundStatus;

/**
 * 渠道退款结果。
 *
 * <p>PENDING 表示渠道已受理但尚未给出最终结果，由对账任务继续查询。</p>
 */
public record RefundOutcome(RefundStatus status, String providerReference) {

    public static RefundOutcome succeeded(String providerReference) {
        return new RefundOutcome(RefundStatus.SUCCEEDED, providerReference);
    }

    public static RefundOutcome pending(String providerReference) {
        return new RefundOutcome(RefundStatus.PENDING, providerReference);
    }

    public static RefundOutcome failed(String providerReference) {
        return new RefundOutcome(RefundStatus.FAILED, providerReference);
    }
}
