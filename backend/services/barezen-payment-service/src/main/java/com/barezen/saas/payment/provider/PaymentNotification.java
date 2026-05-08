package com.barezen.saas.payment.provider;

import java.util.Locale;

/**
 * 渠道支付通知中与业务校验相关的字段。
 *
 * <p>业务层必须把金额与支付意图比对。币种只在渠道报文实际携带时参与比较；
 * 支付宝异步通知不含币种，生产者应使用 {@link #PLACEHOLDER_CURRENCY}。</p>
 *
 * @param reference 渠道侧订单号或会话号
 * @param amount    实付金额，最小货币单位，必须大于 0
 * @param currency  币种，统一大写；渠道未携带时为占位值
 */
public record PaymentNotification(String reference, long amount, String currency) {

    /** 渠道报文未携带币种时的占位值，业务层跳过币种比对。 */
    public static final String PLACEHOLDER_CURRENCY = "*";

    public PaymentNotification {
        if (reference == null || reference.isBlank()) {
            throw new IllegalArgumentException("渠道引用不能为空");
        }
        if (amount <= 0) {
            throw new IllegalArgumentException("通知金额必须大于 0");
        }
        if (currency == null || currency.isBlank()) {
            throw new IllegalArgumentException("通知币种不能为空");
        }
        currency = currency.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * 币种是否为占位值。占位时业务层不做币种比对。
     */
    public boolean isCurrencyPlaceholder() {
        return PLACEHOLDER_CURRENCY.equals(currency);
    }
}
