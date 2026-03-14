package com.barezen.saas.billing.service;

import com.barezen.saas.billing.invoice.InvoiceStatus;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Billing 领域规则：金额、周期、编号与状态转换。
 */
public final class BillingRules {

    public static final int MIN_QUANTITY = 1;
    public static final int MAX_QUANTITY = 1000;
    public static final long MIN_UNIT_AMOUNT = 1L;
    public static final long MAX_UNIT_AMOUNT = 100_000_000L;
    public static final int MAX_DESCRIPTION_LENGTH = 200;

    private static final Pattern CURRENCY_PATTERN = Pattern.compile("^[A-Z]{3}$");
    private static final Pattern PERIOD_PATTERN = Pattern.compile("^[0-9]{6}$");
    private static final DateTimeFormatter PERIOD_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMM").withZone(ZoneOffset.UTC);

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";
    private static final String CURRENCY_HINT = "币种需为三位大写字母";
    private static final String QUANTITY_HINT = "数量需在1到1000之间";
    private static final String UNIT_AMOUNT_HINT = "单价需在1到100000000分之间";
    private static final String DESCRIPTION_HINT = "描述不能为空且不能超过200个字符";
    private static final String AMOUNT_OVERFLOW_HINT = "金额超出允许范围";
    private static final String PAYMENT_AMOUNT_HINT = "付款金额必须大于0";

    private BillingRules() {
    }

    /**
     * 币种去除首尾空白并转为大写，只接受三位大写字母。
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
     * 账单周期必须包含开始与结束时间，且开始时间早于结束时间。
     */
    public static void requirePeriod(Instant periodStart, Instant periodEnd) {
        if (periodStart == null) {
            throw invalid("periodStart", "开始时间不能为空");
        }
        if (periodEnd == null) {
            throw invalid("periodEnd", "结束时间不能为空");
        }
        if (!periodStart.isBefore(periodEnd)) {
            throw invalid("periodEnd", "结束时间必须晚于开始时间");
        }
    }

    /**
     * 到期时间不能早于周期开始时间。
     */
    public static void requireDueAt(Instant dueAt, Instant periodStart) {
        if (dueAt == null) {
            throw invalid("dueAt", "到期时间不能为空");
        }
        if (periodStart != null && dueAt.isBefore(periodStart)) {
            throw invalid("dueAt", "到期时间不能早于周期开始时间");
        }
    }

    /**
     * 明细描述去除首尾空白，不能为空且不超过 200 个字符。
     */
    public static String requireDescription(String rawDescription) {
        String description = rawDescription == null ? "" : rawDescription.trim();
        if (description.isEmpty() || description.length() > MAX_DESCRIPTION_LENGTH) {
            throw invalid("description", DESCRIPTION_HINT);
        }
        return description;
    }

    /**
     * 明细数量范围 1 到 1000。
     */
    public static int requireQuantity(Integer rawQuantity) {
        if (rawQuantity == null
                || rawQuantity < MIN_QUANTITY
                || rawQuantity > MAX_QUANTITY) {
            throw invalid("quantity", QUANTITY_HINT);
        }
        return rawQuantity;
    }

    /**
     * 单价范围为分，1 到 100000000。
     */
    public static long requireUnitAmount(Long rawUnitAmount) {
        if (rawUnitAmount == null
                || rawUnitAmount < MIN_UNIT_AMOUNT
                || rawUnitAmount > MAX_UNIT_AMOUNT) {
            throw invalid("unitAmount", UNIT_AMOUNT_HINT);
        }
        return rawUnitAmount;
    }

    /**
     * 付款金额必须大于 0。
     */
    public static long requirePaymentAmount(Long rawAmount) {
        if (rawAmount == null || rawAmount <= 0) {
            throw invalid("amount", PAYMENT_AMOUNT_HINT);
        }
        return rawAmount;
    }

    /**
     * 计算明细金额，溢出时按参数错误处理。
     */
    public static long multiplyAmount(int quantity, long unitAmount) {
        try {
            return Math.multiplyExact((long) quantity, unitAmount);
        } catch (ArithmeticException exception) {
            throw invalid("unitAmount", AMOUNT_OVERFLOW_HINT);
        }
    }

    /**
     * 累加金额，溢出时按参数错误处理。
     */
    public static long addAmount(long left, long right) {
        try {
            return Math.addExact(left, right);
        } catch (ArithmeticException exception) {
            throw invalid("amount", AMOUNT_OVERFLOW_HINT);
        }
    }

    /**
     * 周期键为 UTC 下的 yyyyMM。
     */
    public static String periodKey(Instant instant) {
        return PERIOD_FORMATTER.format(instant);
    }

    /**
     * 正式账单编号格式：INV-yyyyMM-六位序号。
     */
    public static String invoiceNumber(String period, long sequence) {
        if (period == null || !PERIOD_PATTERN.matcher(period).matches()) {
            throw new IllegalArgumentException("期间格式必须为 yyyyMM");
        }
        if (sequence < 1) {
            throw new IllegalArgumentException("序号必须大于0");
        }
        return "INV-" + period + "-" + String.format(Locale.ROOT, "%06d", sequence);
    }

    /**
     * 草稿账单的临时编号，定稿后替换为正式编号。
     */
    public static String draftNumber() {
        String random = java.util.UUID.randomUUID().toString().replace("-", "");
        return "DRAFT-" + random.substring(0, 24);
    }

    /**
     * 只有草稿账单可以添加或删除明细。
     */
    public static boolean canEditLines(InvoiceStatus status) {
        return status == InvoiceStatus.DRAFT;
    }

    /**
     * 只有草稿账单可以定稿。
     */
    public static boolean canFinalize(InvoiceStatus status) {
        return status == InvoiceStatus.DRAFT;
    }

    /**
     * 开放或已付款的账单可以继续登记付款。
     */
    public static boolean canPay(InvoiceStatus status) {
        return status == InvoiceStatus.OPEN || status == InvoiceStatus.PAID;
    }

    /**
     * 草稿或开放的账单可以作废。
     */
    public static boolean canVoid(InvoiceStatus status) {
        return status == InvoiceStatus.DRAFT || status == InvoiceStatus.OPEN;
    }

    /**
     * 按累计付款金额计算账单状态。
     */
    public static InvoiceStatus paymentStatus(long total, long amountPaid) {
        return amountPaid >= total ? InvoiceStatus.PAID : InvoiceStatus.OPEN;
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}