package com.barezen.saas.usage.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Usage 领域规则：计量项编码、名称、单位与用量事件校验。
 */
public final class UsageRules {

    public static final long MIN_QUANTITY = 1L;
    public static final long MAX_QUANTITY = 1_000_000_000L;
    public static final int MIN_IDEMPOTENCY_KEY_LENGTH = 8;
    public static final int MAX_IDEMPOTENCY_KEY_LENGTH = 100;
    public static final int MAX_NAME_LENGTH = 100;
    public static final int MAX_UNIT_LENGTH = 30;
    public static final int MAX_PROPERTIES_LENGTH = 2000;
    public static final int MAX_VOID_REASON_LENGTH = 200;
    public static final Duration MAX_FUTURE_OFFSET = Duration.ofMinutes(5);

    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9-]{1,48}$");

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";
    private static final String CODE_HINT = "编码需以小写字母开头，仅含小写字母、数字和连字符，长度2到49";
    private static final String NAME_HINT = "名称不能为空且不能超过100个字符";
    private static final String UNIT_HINT = "单位不能为空且不能超过30个字符";
    private static final String QUANTITY_HINT = "数量需在1到1000000000之间";
    private static final String OCCURRED_AT_HINT = "记录时间不能为空且不能晚于当前时间5分钟";
    private static final String IDEMPOTENCY_KEY_HINT = "幂等键不能为空且长度需在8到100之间";
    private static final String PROPERTIES_HINT = "扩展属性不能超过2000个字符";
    private static final String INSTANT_HINT = "时间不能为空";
    private static final String VOID_REASON_HINT = "作废原因不能超过200个字符";

    private UsageRules() {
    }

    /**
     * 计量项编码去除首尾空白后必须匹配小写编码格式。
     */
    public static String requireCode(String rawCode) {
        String code = rawCode == null ? "" : rawCode.trim();
        if (!CODE_PATTERN.matcher(code).matches()) {
            throw invalid("code", CODE_HINT);
        }
        return code;
    }

    /**
     * 计量项名称去除首尾空白，不能为空且不超过 100 个字符。
     */
    public static String requireName(String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw invalid("name", NAME_HINT);
        }
        return name;
    }

    /**
     * 计量单位去除首尾空白，不能为空且不超过 30 个字符。
     */
    public static String requireUnit(String rawUnit) {
        String unit = rawUnit == null ? "" : rawUnit.trim();
        if (unit.isEmpty() || unit.length() > MAX_UNIT_LENGTH) {
            throw invalid("unit", UNIT_HINT);
        }
        return unit;
    }

    /**
     * 用量数量范围 1 到 1000000000。
     */
    public static long requireQuantity(Long rawQuantity) {
        if (rawQuantity == null
                || rawQuantity < MIN_QUANTITY
                || rawQuantity > MAX_QUANTITY) {
            throw invalid("quantity", QUANTITY_HINT);
        }
        return rawQuantity;
    }

    /**
     * 记录时间不能为空，且不能晚于当前时间 5 分钟。
     */
    public static Instant requireOccurredAt(Instant occurredAt, Instant now) {
        if (occurredAt == null) {
            throw invalid("occurredAt", OCCURRED_AT_HINT);
        }
        if (now == null) {
            throw new IllegalArgumentException("now 不能为空");
        }
        if (occurredAt.isAfter(now.plus(MAX_FUTURE_OFFSET))) {
            throw invalid("occurredAt", OCCURRED_AT_HINT);
        }
        return occurredAt;
    }

    /**
     * 幂等键去除首尾空白后长度需在 8 到 100 之间。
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
     * 扩展属性可以为空，作为不透明文本保存，最长 2000 个字符。
     */
    public static String requireProperties(String properties) {
        if (properties != null && properties.length() > MAX_PROPERTIES_LENGTH) {
            throw invalid("properties", PROPERTIES_HINT);
        }
        return properties;
    }

    /**
     * 作废原因可以为空，非空时去除首尾空白且不超过 200 个字符。
     */
    public static String normalizeVoidReason(String rawReason) {
        if (rawReason == null) {
            return null;
        }
        String reason = rawReason.trim();
        if (reason.isEmpty()) {
            return null;
        }
        if (reason.length() > MAX_VOID_REASON_LENGTH) {
            throw invalid("reason", VOID_REASON_HINT);
        }
        return reason;
    }

    /**
     * 查询区间必须同时提供开始与结束时间。
     */
    public static void requireRange(Instant from, Instant to) {
        if (from == null) {
            throw invalid("from", INSTANT_HINT);
        }
        if (to == null) {
            throw invalid("to", INSTANT_HINT);
        }
        if (!from.isBefore(to)) {
            throw invalid("from", "起始时间必须早于结束时间");
        }
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}