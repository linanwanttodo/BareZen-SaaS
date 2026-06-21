package com.barezen.saas.entitlement.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 权益领域规则：功能编码、名称、类型、配额与周期校验。
 */
public final class EntitlementRules {

    /**
     * 统一时间到微秒精度，与数据库 timestamptz 存储精度一致，避免判重失配。
     */
    public static Instant normalizeInstant(Instant instant) {
        return instant == null ? null : instant.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    public static final String TYPE_BOOLEAN = "BOOLEAN";
    public static final String TYPE_QUOTA = "QUOTA";
    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_EXPIRED = "EXPIRED";
    public static final String STATUS_REVOKED = "REVOKED";

    public static final long MIN_AMOUNT = 1L;
    public static final long MAX_AMOUNT = 1_000_000_000L;
    public static final int MAX_NAME_LENGTH = 100;

    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{1,48}$");

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";
    private static final String CODE_HINT = "编码需以小写字母开头，仅含小写字母、数字和下划线，长度2到49";
    private static final String NAME_HINT = "名称不能为空且不能超过100个字符";
    private static final String TYPE_HINT = "类型只能是 BOOLEAN 或 QUOTA";
    private static final String LIMIT_HINT = "配额不能为负数";
    private static final String PERIOD_HINT = "周期开始时间必须早于结束时间";
    private static final String INSTANT_HINT = "时间不能为空";
    private static final String AMOUNT_HINT = "数量需在1到1000000000之间";

    private EntitlementRules() {
    }

    /**
     * 功能编码去除首尾空白后必须匹配小写编码格式。
     */
    public static String requireFeatureCode(String rawCode) {
        String code = rawCode == null ? "" : rawCode.trim();
        if (!CODE_PATTERN.matcher(code).matches()) {
            throw invalid("code", CODE_HINT);
        }
        return code;
    }

    /**
     * 功能名称去除首尾空白，不能为空且不超过 100 个字符。
     */
    public static String requireFeatureName(String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw invalid("name", NAME_HINT);
        }
        return name;
    }

    /**
     * 功能类型只允许 BOOLEAN 与 QUOTA，忽略大小写与首尾空白。
     */
    public static String requireFeatureType(String rawType) {
        String type = rawType == null ? "" : rawType.trim().toUpperCase();
        if (!TYPE_BOOLEAN.equals(type) && !TYPE_QUOTA.equals(type)) {
            throw invalid("type", TYPE_HINT);
        }
        return type;
    }

    /**
     * 配额可以为空表示不限量，非空时不能为负数。
     */
    public static Long requireLimitValue(Long limitValue) {
        if (limitValue != null && limitValue < 0) {
            throw invalid("limitValue", LIMIT_HINT);
        }
        return limitValue;
    }

    /**
     * 周期开始与结束时间都不能为空，且开始时间必须早于结束时间。
     */
    public static void requirePeriod(Instant periodStart, Instant periodEnd) {
        if (periodStart == null) {
            throw invalid("periodStart", INSTANT_HINT);
        }
        if (periodEnd == null) {
            throw invalid("periodEnd", INSTANT_HINT);
        }
        if (!periodStart.isBefore(periodEnd)) {
            throw invalid("periodStart", PERIOD_HINT);
        }
    }

    /**
     * 扣减数量范围为 1 到 1000000000。
     */
    public static long requireAmount(Long rawAmount) {
        if (rawAmount == null || rawAmount < MIN_AMOUNT || rawAmount > MAX_AMOUNT) {
            throw invalid("amount", AMOUNT_HINT);
        }
        return rawAmount;
    }

    /**
     * 按周期结束时间确定授权时的初始状态。
     */
    public static String statusFor(Instant periodEnd, Instant now) {
        if (periodEnd == null || now == null) {
            throw new IllegalArgumentException("periodEnd 与 now 不能为空");
        }
        return now.isAfter(periodEnd) ? STATUS_EXPIRED : STATUS_ACTIVE;
    }

    /**
     * 权益处于 ACTIVE 状态且当前时间落在周期闭区间内才可使用。
     */
    public static boolean isUsable(String status, Instant periodStart,
                                   Instant periodEnd, Instant now) {
        return STATUS_ACTIVE.equals(status)
                && periodStart != null
                && periodEnd != null
                && now != null
                && !now.isBefore(periodStart)
                && !now.isAfter(periodEnd);
    }

    /**
     * 周期已结束却仍标记为 ACTIVE 的行按 EXPIRED 处理，
     * 避免撤销审计与开放查询把过期行当作仍在使用中。
     */
    public static String effectiveStatus(String status, Instant periodEnd, Instant now) {
        if (!STATUS_ACTIVE.equals(status) || periodEnd == null || now == null) {
            return status;
        }
        return now.isAfter(periodEnd) ? STATUS_EXPIRED : STATUS_ACTIVE;
    }

    /**
     * 计算剩余额度；不限量时返回 null，已超用时返回 0。
     */
    public static Long remaining(Long limitValue, long usedValue) {
        if (limitValue == null) {
            return null;
        }
        return Math.max(limitValue - usedValue, 0L);
    }

    /**
     * 校验必填 ID。
     */
    public static UUID requireId(UUID id, String field, String label) {
        if (id == null) {
            throw invalid(field, label + "不能为空");
        }
        return id;
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}