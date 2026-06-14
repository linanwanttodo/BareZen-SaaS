package com.barezen.saas.payment.provider;

import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.refund.RefundEntity;
import java.util.Optional;

/**
 * 支付渠道抽象。
 *
 * <p>渠道实现负责与外部支付平台交互。业务层只依赖该接口，
 * 不接触渠道内部报文、凭证或签名数据。</p>
 */
public interface PaymentProvider {

    /**
     * 渠道名称，写入支付意图的 provider 字段。
     */
    String name();

    /**
     * 确认支付，返回保存到支付意图的渠道引用。
     */
    String confirm(PaymentIntentEntity intent, String providerReference);

    /**
     * 发起退款。渠道以退款 ID 作为幂等键，重复调用必须返回同一笔退款。
     */
    RefundOutcome refund(PaymentIntentEntity intent, RefundEntity refund);

    /**
     * 查询渠道退款结果。渠道不支持或查无记录时返回空。
     */
    default Optional<RefundOutcome> queryRefund(PaymentIntentEntity intent,
                                                RefundEntity refund) {
        return Optional.empty();
    }

    /**
     * 创建渠道支付。手工渠道不支持，默认返回空。
     */
    default Optional<ProviderCheckout> createCheckout(PaymentIntentEntity intent,
                                                      PaymentInitiation initiation) {
        return Optional.empty();
    }

    /**
     * 查询渠道支付是否已完成。手工渠道不支持，默认返回空。
     */
    default Optional<Boolean> queryPaid(PaymentIntentEntity intent) {
        return Optional.empty();
    }
}