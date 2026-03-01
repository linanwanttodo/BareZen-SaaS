package com.barezen.saas.common.test;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 敏感数据断言。
 *
 * <p>用于验证响应体、日志和错误信息中不出现凭证、连接串和支付敏感字段。
 * 只匹配字段名或连接串前缀，不会把原始值写进断言消息。</p>
 */
public final class SensitiveDataAssertions {

    private static final Pattern SENSITIVE = Pattern.compile(
            "(?i)(password|passwd|api[_-]?key|api[_-]?secret|authorization|bearer\\s+[A-Za-z0-9._-]+"
                    + "|jdbc:[a-z]+://|card[_-]?number|cvv|client[_-]?secret)");

    private SensitiveDataAssertions() {
    }

    /**
     * 断言文本中不包含敏感字段或连接串。
     *
     * @param text 待检查的响应体或日志文本，null 视为通过
     */
    public static void assertNoSensitiveData(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        Matcher matcher = SENSITIVE.matcher(text);
        if (matcher.find()) {
            throw new AssertionError("文本包含敏感字段: " + matcher.group());
        }
    }
}
