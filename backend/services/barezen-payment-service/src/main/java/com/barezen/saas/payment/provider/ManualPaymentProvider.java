package com.barezen.saas.payment.provider;

import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.refund.RefundEntity;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 本地手工支付渠道，仅用于开发和测试。
 *
 * <p>确认与退款都直接成功，不调用任何外部支付平台。
 * 渠道默认关闭（fail-closed），只有 dev profile 显式开启；任何环境
 * 漏配开关时都不可用，而不是意外可用。</p>
 */
@Component("manual")
@ConditionalOnProperty(prefix = "barezen.payments.manual", name = "enabled",
        havingValue = "true", matchIfMissing = false)
public class ManualPaymentProvider implements PaymentProvider {

    public static final String NAME = "manual";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String confirm(PaymentIntentEntity intent, String providerReference) {
        if (providerReference != null && !providerReference.isBlank()) {
            return providerReference;
        }
        return "manual-" + intent.getId();
    }

    @Override
    public RefundOutcome refund(PaymentIntentEntity intent, RefundEntity refund) {
        // 本地渠道没有外部退款请求，退款直接视为成功
        return RefundOutcome.succeeded("manual-refund-" + refund.getId());
    }

    @Override
    public java.util.Optional<RefundOutcome> queryRefund(PaymentIntentEntity intent,
                                                         RefundEntity refund) {
        return java.util.Optional.of(
                RefundOutcome.succeeded("manual-refund-" + refund.getId()));
    }
}