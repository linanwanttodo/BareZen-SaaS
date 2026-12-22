package com.barezen.saas.gateway;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * 网关日志配置必须对异常堆栈做脱敏。
 */
class GatewayLogbackConfigurationTest {

    @Test
    void gatewayLogbackRedactsThrowables() throws Exception {
        try (InputStream input = getClass().getClassLoader()
                .getResourceAsStream("logback-spring.xml")) {
            assertNotNull(input, "缺少 logback-spring.xml");
            String xml = new String(input.readAllBytes(), StandardCharsets.UTF_8);

            assertTrue(xml.contains("conversionWord=\"ex\""),
                    "缺少 ex 转换器注册");
            assertTrue(xml.contains("SensitiveThrowableConverter"),
                    "ex 转换器必须使用 SensitiveThrowableConverter");
            assertTrue(xml.contains("%msg%n%ex"),
                    "日志模式必须输出 %ex 异常堆栈");
        }
    }
}
