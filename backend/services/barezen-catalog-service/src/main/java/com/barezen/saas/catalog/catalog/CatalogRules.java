package com.barezen.saas.catalog.catalog;

import com.barezen.saas.catalog.plan.BillingInterval;
import com.barezen.saas.catalog.price.PriceType;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Catalog 领域规则：标识、计费周期、货币、金额与价格类型。
 */
public final class CatalogRules {

    private static final Pattern CODE_PATTERN =
            Pattern.compile("^[a-z][a-z0-9-]{1,48}$");
    private static final Pattern CURRENCY_PATTERN = Pattern.compile("^[A-Z]{3}$");

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";
    private static final String CODE_HINT = "code 需为2到49位小写字母、数字或连字符，且以字母开头";
    private static final String NAME_HINT = "名称不能为空且长度不能超过100个字符";
    private static final String DESCRIPTION_HINT = "描述长度不能超过500个字符";
    private static final String BILLING_INTERVAL_HINT = "计费周期只能为 MONTH 或 YEAR";
    private static final String INTERVAL_COUNT_HINT = "计费周期数量需在1到12之间";
    private static final String CURRENCY_HINT = "货币需为三位大写字母";
    private static final String UNIT_AMOUNT_HINT = "金额需大于0且不超过100000000分";
    private static final String PRICE_TYPE_HINT = "价格类型只能为 RECURRING 或 ONE_TIME";

    private static final long MAX_UNIT_AMOUNT = 100_000_000L;

    private CatalogRules() {
    }

    /**
     * code 为2到49位小写字母、数字或连字符，且必须以小写字母开头。
     */
    public static boolean isValidCode(String code) {
        return code != null && CODE_PATTERN.matcher(code).matches();
    }

    /**
     * 校验并返回去除首尾空白后的 code。
     */
    public static String requireValidCode(String rawCode) {
        String code = rawCode == null ? null : rawCode.trim();
        if (!isValidCode(code)) {
            throw invalid("code", CODE_HINT);
        }
        return code;
    }

    /**
     * 校验并返回去除首尾空白后的名称。
     */
    public static String requireName(String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty() || name.length() > 100) {
            throw invalid("name", NAME_HINT);
        }
        return name;
    }

    /**
     * 描述可为空，非空时去除首尾空白且不超过500个字符。
     */
    public static String normalizeDescription(String rawDescription) {
        if (rawDescription == null) {
            return null;
        }
        String description = rawDescription.trim();
        if (description.isEmpty()) {
            return null;
        }
        if (description.length() > 500) {
            throw invalid("description", DESCRIPTION_HINT);
        }
        return description;
    }

    /**
     * 只接受 MONTH、YEAR 两种计费周期。
     */
    public static BillingInterval parseBillingInterval(String rawInterval) {
        String interval = rawInterval == null ? null : rawInterval.trim();
        if (interval == null || interval.isEmpty()) {
            throw invalid("billingInterval", BILLING_INTERVAL_HINT);
        }
        try {
            return BillingInterval.valueOf(interval);
        } catch (IllegalArgumentException exception) {
            throw invalid("billingInterval", BILLING_INTERVAL_HINT);
        }
    }

    /**
     * 计费周期数量需在1到12之间。
     */
    public static int requireIntervalCount(Integer rawCount) {
        if (rawCount == null || rawCount < 1 || rawCount > 12) {
            throw invalid("intervalCount", INTERVAL_COUNT_HINT);
        }
        return rawCount;
    }

    /**
     * 货币必须为三位大写字母。
     */
    public static String requireCurrency(String rawCurrency) {
        String currency = rawCurrency == null ? null : rawCurrency.trim();
        if (currency == null || !CURRENCY_PATTERN.matcher(currency).matches()) {
            throw invalid("currency", CURRENCY_HINT);
        }
        return currency;
    }

    /**
     * 金额以分为单位，必须大于0且不超过100000000。
     */
    public static long requireUnitAmount(Long rawAmount) {
        if (rawAmount == null || rawAmount <= 0 || rawAmount > MAX_UNIT_AMOUNT) {
            throw invalid("unitAmount", UNIT_AMOUNT_HINT);
        }
        return rawAmount;
    }

    /**
     * 只接受 RECURRING、ONE_TIME 两种价格类型。
     */
    public static PriceType parsePriceType(String rawType) {
        String type = rawType == null ? null : rawType.trim();
        if (type == null || type.isEmpty()) {
            throw invalid("type", PRICE_TYPE_HINT);
        }
        try {
            return PriceType.valueOf(type);
        } catch (IllegalArgumentException exception) {
            throw invalid("type", PRICE_TYPE_HINT);
        }
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}
