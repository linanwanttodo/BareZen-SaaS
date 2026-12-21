package com.barezen.saas.common.observability.logging;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import org.junit.jupiter.api.Test;

/**
 * 异常堆栈脱敏：堆栈里的敏感键值同样被掩盖。
 */
class SensitiveThrowableConverterTest {

    @Test
    void masksSensitiveValuesInsideThrowable() {
        LoggerContext context = new LoggerContext();
        LoggingEvent event = new LoggingEvent(SensitiveThrowableConverterTest.class.getName(),
                context.getLogger("test"), Level.ERROR, "调用失败", new IllegalStateException(
                        "api_key=plain-secret-value jdbc:postgresql://db/x"), null);
        SensitiveThrowableConverter converter = new SensitiveThrowableConverter();
        converter.start();

        String output = converter.convert(event);

        assertTrue(output.contains("IllegalStateException"));
        assertFalse(output.contains("plain-secret-value"));
        assertFalse(output.contains("jdbc:postgresql"));
    }
}
