package com.barezen.saas.payment.refund;

/**
 * 退款状态。
 *
 * <p>PENDING 表示已预占额度、渠道结果未确认；由对账任务查询渠道后转成功或失败。</p>
 */
public enum RefundStatus {

    PENDING,
    SUCCEEDED,
    FAILED
}
