package com.barezen.saas.subscription.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.subscription.billing.BillingInterval;
import com.barezen.saas.subscription.checkout.CheckoutSessionStatus;
import com.barezen.saas.subscription.subscription.SubscriptionStatus;
import java.net.URI;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Subscription 领域规则：客户资料、回调 URL、计费周期与状态转换。
 */
public final class SubscriptionRules {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Set<String> ALLOWED_URL_SCHEMES = Set.of("http", "https");

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";
    private static final String EMAIL_HINT = "邮箱格式不正确且长度不能超过320个字符";
    private static final String NAME_HINT = "名称不能为空且长度不能超过100个字符";
    private static final String EXTERNAL_REF_HINT = "外部引用长度不能超过100个字符";
    private static final String URL_HINT = "链接需为 http 或 https 地址且长度不能超过500个字符";
    private static final String PAYMENT_REFERENCE_HINT = "支付引用不能为空且长度不能超过100个字符";
    private static final String BILLING_INTERVAL_HINT = "计费周期只能为 MONTH 或 YEAR";
    private static final String INTERVAL_COUNT_HINT = "计费周期数量需在1到12之间";

    private static final int MAX_EMAIL_LENGTH = 320;
    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_EXTERNAL_REF_LENGTH = 100;
    private static final int MAX_URL_LENGTH = 500;
    private static final int MAX_PAYMENT_REFERENCE_LENGTH = 100;
    private static final int MAX_INTERVAL_COUNT = 12;

    private SubscriptionRules() {
    }

    /**
     * 邮箱去除首尾空白并转为小写，保证同租户内唯一性判断一致。
     */
    public static String requireEmail(String rawEmail) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        if (email.isEmpty() || email.length() > MAX_EMAIL_LENGTH
                || !EMAIL_PATTERN.matcher(email).matches()) {
            throw invalid("email", EMAIL_HINT);
        }
        return email;
    }

    /**
     * 客户名称去除首尾空白，长度1到100。
     */
    public static String requireName(String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw invalid("name", NAME_HINT);
        }
        return name;
    }

    /**
     * 外部引用可为空，非空时去除首尾空白且不超过100个字符。
     */
    public static String normalizeExternalRef(String rawExternalRef) {
        if (rawExternalRef == null) {
            return null;
        }
        String externalRef = rawExternalRef.trim();
        if (externalRef.isEmpty()) {
            return null;
        }
        if (externalRef.length() > MAX_EXTERNAL_REF_LENGTH) {
            throw invalid("externalRef", EXTERNAL_REF_HINT);
        }
        return externalRef;
    }

    /**
     * 可选回调链接：空值返回 null，非空时只允许 http/https 且不超过500个字符。
     */
    public static String normalizeOptionalUrl(String rawUrl, String field) {
        if (rawUrl == null) {
            return null;
        }
        String url = rawUrl.trim();
        if (url.isEmpty()) {
            return null;
        }
        if (url.length() > MAX_URL_LENGTH) {
            throw invalid(field, URL_HINT);
        }
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (scheme == null || uri.getHost() == null
                    || !ALLOWED_URL_SCHEMES.contains(scheme.toLowerCase(Locale.ROOT))) {
                throw invalid(field, URL_HINT);
            }
        } catch (IllegalArgumentException exception) {
            throw invalid(field, URL_HINT);
        }
        return url;
    }

    /**
     * 支付引用去除首尾空白，长度1到100。
     */
    public static String requirePaymentReference(String rawPaymentReference) {
        String paymentReference = rawPaymentReference == null ? "" : rawPaymentReference.trim();
        if (paymentReference.isEmpty()
                || paymentReference.length() > MAX_PAYMENT_REFERENCE_LENGTH) {
            throw invalid("paymentReference", PAYMENT_REFERENCE_HINT);
        }
        return paymentReference;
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
        if (rawCount == null || rawCount < 1 || rawCount > MAX_INTERVAL_COUNT) {
            throw invalid("intervalCount", INTERVAL_COUNT_HINT);
        }
        return rawCount;
    }

    /**
     * 计费周期按日历推算：月付加自然月、年付加自然年，续费日不再漂移。
     * 月末日期不足时按目标月最后一天截断（如 1 月 31 日月付，2 月按 28/29 日结束）。
     * 起订日号取自 start，续费时调用带锚点的重载以恢复原日号。
     */
    public static Instant periodEnd(Instant start, BillingInterval interval, int intervalCount) {
        return periodEnd(start, anchorDay(start), interval, intervalCount);
    }

    /**
     * 带计费日锚点的周期推算：先加自然月/年，再把日号拉回锚点日（不足取月末）。
     * 1 月 31 日起订的月付依次结束于 2 月底、3 月 31 日、4 月 30 日，
     * 日号不会因为首期被截断而永久前移。
     */
    public static Instant periodEnd(Instant start, int anchorDay, BillingInterval interval,
                                    int intervalCount) {
        ZonedDateTime zoned = start.atZone(ZoneOffset.UTC);
        ZonedDateTime moved = interval == BillingInterval.MONTH
                ? zoned.plusMonths(intervalCount)
                : zoned.plusYears(intervalCount);
        int day = Math.min(anchorDay, moved.toLocalDate().lengthOfMonth());
        return moved.withDayOfMonth(day).toInstant();
    }

    /**
     * 起订日的日号，作为后续续费的计费日锚点。
     */
    public static int anchorDay(Instant start) {
        return start.atZone(ZoneOffset.UTC).getDayOfMonth();
    }

    /**
     * 只有 OPEN 且未过期的会话可以完成。
     */
    public static boolean canComplete(CheckoutSessionStatus status, Instant expiresAt, Instant now) {
        return status == CheckoutSessionStatus.OPEN
                && expiresAt != null
                && now != null
                && expiresAt.isAfter(now);
    }

    /**
     * 只有 ACTIVE 或 TRIALING 订阅可以计划在周期结束时取消。
     */
    public static boolean canScheduleCancel(SubscriptionStatus status) {
        return status == SubscriptionStatus.ACTIVE
                || status == SubscriptionStatus.TRIALING;
    }

    /**
     * 只有 ACTIVE 或 TRIALING 订阅可以立即取消。
     */
    public static boolean canCancelNow(SubscriptionStatus status) {
        return status == SubscriptionStatus.ACTIVE
                || status == SubscriptionStatus.TRIALING;
    }

    /**
     * 只有 ACTIVE 订阅可以暂停。试用中不允许暂停，避免试用无限延长。
     */
    public static boolean canPause(SubscriptionStatus status) {
        return status == SubscriptionStatus.ACTIVE;
    }

    /**
     * 周期末取消是否可以生效：TRIALING 试用到期同样按计划取消；
     * PAUSED 冻结了周期与暂停时长，到期时间由恢复时顺延，暂停期间不执行取消。
     */
    public static boolean shouldCancelAtPeriodEnd(SubscriptionStatus status,
                                                  boolean cancelAtPeriodEnd) {
        return cancelAtPeriodEnd
                && (status == SubscriptionStatus.ACTIVE
                        || status == SubscriptionStatus.TRIALING);
    }

    /**
     * 只有 PAUSED 订阅可以恢复运行。
     */
    public static boolean canResumeFromPause(SubscriptionStatus status) {
        return status == SubscriptionStatus.PAUSED;
    }

    /**
     * 仍为 ACTIVE 或 TRIALING 且已计划周期结束时取消的订阅可以恢复。
     */
    public static boolean canResume(SubscriptionStatus status, boolean cancelAtPeriodEnd) {
        return (status == SubscriptionStatus.ACTIVE || status == SubscriptionStatus.TRIALING)
                && cancelAtPeriodEnd;
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}
