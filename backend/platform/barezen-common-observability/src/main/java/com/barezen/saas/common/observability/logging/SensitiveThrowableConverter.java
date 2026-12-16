package com.barezen.saas.common.observability.logging;

import ch.qos.logback.classic.pattern.ThrowableProxyConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * 异常堆栈脱敏：异常消息同样可能携带口令、令牌或连接串。
 *
 * <p>沿用 {@link SensitiveDataConverter} 的匹配规则，对整段堆栈文本做替换。</p>
 */
public class SensitiveThrowableConverter extends ThrowableProxyConverter {

    @Override
    public String convert(ILoggingEvent event) {
        return SensitiveDataConverter.redact(super.convert(event));
    }
}
