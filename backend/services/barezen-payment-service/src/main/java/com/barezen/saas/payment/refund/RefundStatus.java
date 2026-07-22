package com.barezen.saas.payment.refund;

/**
 * 退款状态。
 *
 * <p>PENDING 表示已预占额度、渠道结果未确认；由对账任务查询渠道后转成功或失败。
 * UNKNOWN 表示渠道不提供明确结果（查询超时、查无记录超过等待期）：额度保持冻结，
 * 需要人工核对，不允许自动重试，避免同一笔资金被退两次。</p>
 */
public enum RefundStatus {

    PENDING,
    SUCCEEDED,
    FAILED,
    UNKNOWN
}
