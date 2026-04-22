package com.barezen.saas.payment.provider;

import java.util.Locale;

/**
 * 渠道支付通知中与业务校验相关的字段。
 *
 * <p>业务层必须把金额与币种和支付意图比对，不能只信任渠道引用。</p>
 *
 * @param reference 渠道侧订单号或会话号
 * @param amount    实付金额，最小货币单位
 * @param currency  币种，统一大写
 */
public record PaymentNotification(String reference, long amount, String currency) {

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
}
