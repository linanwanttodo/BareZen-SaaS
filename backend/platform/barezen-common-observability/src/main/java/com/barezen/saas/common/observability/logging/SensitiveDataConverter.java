package com.barezen.saas.common.observability.logging;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 日志脱敏转换器。
 *
 * <p>在 Logback 输出前对消息做脱敏，匹配密码、Token、API Key、
 * JDBC 连接串、支付卡号和 CVV。替换后的值只保留类型提示，不含原始内容。</p>
 */
public class SensitiveDataConverter extends MessageConverter {

    private static final Pattern SENSITIVE = Pattern.compile(
            // Authorization 的值可能是 "Basic base64" 两段，需整体掩盖到分隔符
            "(?i)(\"?authorization\"?\\s*[:=]\\s*)"
                    + "((?!bearer\\b)(\"[^\"]*\"|[^\\r\\n,;}&\"\\]]+))"
                    + "|(?i)(\"?(password|passwd|secret|api[_-]?key|api[_-]?secret|access[_-]?token|refresh[_-]?token"
                    + "|card[_-]?number|cvv|cvc)\"?\\s*[:=]\\s*)"
                    + "((?!bearer\\b)(\"[^\"]*\"|[^\\s,;}&\"\\]]+))"
                    + "|(?i)jdbc:[a-z]+://[^\\s]+"
                    + "|(?i)bearer\\s+[A-Za-z0-9._-]+"
                    + "|\\b\\d{13,19}\\b");

    private static final String MASK = "***";

    @Override
    public String convert(ILoggingEvent event) {
        return redact(event.getFormattedMessage());
    }

    /**
     * 对任意文本做脱敏；异常堆栈转换器复用同一规则。
     */
    public static String redact(String message) {
        if (message == null || message.isEmpty()) {
            return "";
        }
        Matcher matcher = SENSITIVE.matcher(message);
        return matcher.replaceAll(matchResult -> {
            String group = matchResult.group();
            int keyEnd = indexOfKeyEnd(group);
            if (keyEnd > 0) {
                // 键值形式：保留键名，掩盖值
                return group.substring(0, keyEnd) + MASK;
            }
            return MASK;
        });
    }

    /**
     * 返回键值对中键与分隔符结束的位置；不是键值形式时返回 -1。
     */
    private static int indexOfKeyEnd(String match) {
        int colon = match.indexOf(':');
        int equals = match.indexOf('=');
        if (colon < 0 && equals < 0) {
            return -1;
        }
        int separator = colon < 0 ? equals : (equals < 0 ? colon : Math.min(colon, equals));
        int valueStart = separator + 1;
        while (valueStart < match.length() && Character.isWhitespace(match.charAt(valueStart))) {
            valueStart++;
        }
        return valueStart;
    }
}
