package com.barezen.saas.common.observability.logging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.spi.LoggingEvent;
import org.junit.jupiter.api.Test;

class SensitiveDataConverterTest {

    private final SensitiveDataConverter converter = new SensitiveDataConverter();

    private String convert(String message) {
        LoggingEvent event = new LoggingEvent();
        event.setMessage(message);
        return converter.convert(event);
    }

    @Test
    void masksKeyValueSecrets() {
        String result = convert("登录失败 password: \"hunter2\"");
        assertEquals("登录失败 password: ***", result);

        String json = convert("{\"api_key\": \"demo-secret-value\", \"ok\": true}");
        assertFalse(json.contains("demo-secret-value"));
        assertTrue(json.contains("***"));
    }

    @Test
    void masksJdbcUrlAndBearerToken() {
        String result = convert("连接 jdbc:postgresql://127.0.0.1:5432/identity_db 失败");
        assertFalse(result.contains("127.0.0.1"));
        assertFalse(result.contains("identity_db"));

        String token = convert("Authorization: Bearer abc.def.ghi");
        assertFalse(token.contains("abc.def.ghi"));
    }

    @Test
    void masksCardNumbers() {
        String result = convert("支付卡号 4111111111111111 校验失败");
        assertFalse(result.contains("4111111111111111"));
    }

    @Test
    void keepsSafeMessages() {
        assertEquals("服务启动完成 barezen-identity-service",
                convert("服务启动完成 barezen-identity-service"));
    }
}
