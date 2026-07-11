package com.barezen.saas.payment.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.payment.intent.PaymentIntentStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Payment 领域规则：金额、币种、幂等键与状态转换。
 */
public final class PaymentRules {

    public static final long MIN_AMOUNT = 1L;
    public static final long MAX_AMOUNT = 100_000_000L;
    public static final int MIN_IDEMPOTENCY_KEY_LENGTH = 8;
    public static final int MAX_IDEMPOTENCY_KEY_LENGTH = 100;
    public static final int MAX_DESCRIPTION_LENGTH = 200;
    public static final int MAX_REASON_LENGTH = 200;
    public static final int MAX_PROVIDER_REFERENCE_LENGTH = 100;

    private static final Pattern CURRENCY_PATTERN = Pattern.compile("^[A-Z]{3}$");

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";
    private static final String AMOUNT_HINT = "金额需在1到100000000分之间";
    private static final String CURRENCY_HINT = "币种需为三位大写字母";
    private static final String IDEMPOTENCY_KEY_HINT = "幂等键长度需在8到100个字符之间";
    private static final String DESCRIPTION_HINT = "描述长度不能超过200个字符";
    private static final String REASON_HINT = "退款原因长度不能超过200个字符";
    private static final String PROVIDER_REFERENCE_HINT = "渠道引用长度不能超过100个字符";

    private PaymentRules() {
    }

    /**
     * 金额单位为分，范围 1 到 100000000。
     */
    public static long requireAmount(Long rawAmount) {
        if (rawAmount == null || rawAmount < MIN_AMOUNT || rawAmount > MAX_AMOUNT) {
            throw invalid("amount", AMOUNT_HINT);
        }
        return rawAmount;
    }

    /**
     * 币种去除首尾空白并转为大写，只接受三位字母。
     */
    public static String requireCurrency(String rawCurrency) {
        String currency = rawCurrency == null
                ? "" : rawCurrency.trim().toUpperCase(Locale.ROOT);
        if (!CURRENCY_PATTERN.matcher(currency).matches()) {
            throw invalid("currency", CURRENCY_HINT);
        }
        return currency;
    }

    /**
     * 幂等键去除首尾空白，长度 8 到 100 且不能为空白。
     */
    public static String requireIdempotencyKey(String rawKey) {
        String key = rawKey == null ? "" : rawKey.trim();
        if (key.length() < MIN_IDEMPOTENCY_KEY_LENGTH
                || key.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw invalid("idempotencyKey", IDEMPOTENCY_KEY_HINT);
        }
        return key;
    }

    /**
     * 描述可为空，非空时去除首尾空白且不超过 200 个字符。
     */
    public static String normalizeDescription(String rawDescription) {
        return normalizeOptionalText(rawDescription, "description", DESCRIPTION_HINT,
                MAX_DESCRIPTION_LENGTH);
    }

    /**
     * 退款原因可为空，非空时去除首尾空白且不超过 200 个字符。
     */
    public static String normalizeReason(String rawReason) {
        return normalizeOptionalText(rawReason, "reason", REASON_HINT, MAX_REASON_LENGTH);
    }

    /**
     * 渠道引用可为空，非空时去除首尾空白且不超过 100 个字符。
     */
    public static String normalizeProviderReference(String rawReference) {
        return normalizeOptionalText(rawReference, "providerReference",
                PROVIDER_REFERENCE_HINT, MAX_PROVIDER_REFERENCE_LENGTH);
    }

    /** 支付意图确认窗口：与托管结账会话一致，30 分钟。 */
    public static final Duration INTENT_TTL = Duration.ofMinutes(30);

    /**
     * 只有待确认且未过确认截止时间的支付可以发起或确认。
     * 没有截止时间的存量行按不过期兼容。
     */
    public static boolean canConfirm(PaymentIntentStatus status, Instant expiresAt, Instant now) {
        return status == PaymentIntentStatus.REQUIRES_CONFIRMATION
                && (expiresAt == null || expiresAt.isAfter(now));
    }

    /**
     * 只有成功或部分退款的支付可以继续退款。
     */
    public static boolean canRefund(PaymentIntentStatus status) {
        return status == PaymentIntentStatus.SUCCEEDED
                || status == PaymentIntentStatus.PARTIALLY_REFUNDED;
    }

    /**
     * 按累计退款金额计算支付意图的新状态。
     */
    public static PaymentIntentStatus refundedStatus(long originalAmount, long refundedAmount) {
        return refundedAmount >= originalAmount
                ? PaymentIntentStatus.REFUNDED
                : PaymentIntentStatus.PARTIALLY_REFUNDED;
    }

    private static String normalizeOptionalText(String rawValue, String field, String hint,
                                                int maxLength) {
        if (rawValue == null) {
            return null;
        }
        String value = rawValue.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > maxLength) {
            throw invalid(field, hint);
        }
        return value;
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}