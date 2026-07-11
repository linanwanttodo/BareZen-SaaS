package com.barezen.saas.payment.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.payment.intent.PaymentIntentEntity;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 渠道下单报文对描述文案的转义：引号与反斜杠必须经 JSON 序列化转义，
 * 不能被手工拼接破坏报文或截断文案。
 */
class ChannelProviderEscapeTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static PaymentIntentEntity intentWithDescription(String description) {
        PaymentIntentEntity intent = new PaymentIntentEntity();
        intent.setId(UUID.randomUUID());
        intent.setAmount(9900);
        intent.setCurrency("CNY");
        intent.setDescription(description);
        return intent;
    }

    private static JsonNode parseStrict(String json) {
        try {
            return MAPPER.readTree(json.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            throw new AssertionError("报文不是合法 JSON: " + json, exception);
        }
    }

    @Test
    void wechatOrderBodyEscapesQuotesAndBackslashes() {
        String body = WechatProvider.orderBodyJson("wxapp", "mch-1",
                "https://example.com/notify", intentWithDescription("含\"引号\"与\\反斜杠"));

        JsonNode parsed = parseStrict(body);
        assertEquals("含\"引号\"与\\反斜杠", parsed.path("description").asText());
        assertEquals("wxapp", parsed.path("appid").asText());
        assertEquals(9900, parsed.path("amount").path("total").asLong());
    }

    @Test
    void wechatOrderBodyUsesFallbackDescription() {
        PaymentIntentEntity intent = intentWithDescription(null);

        String body = WechatProvider.orderBodyJson("wxapp", "mch-1",
                "https://example.com/notify", intent);

        assertEquals("BareZen 订阅", parseStrict(body).path("description").asText());
    }

    @Test
    void alipayBizContentEscapesQuotesAndBackslashes() {
        String bizContent = AlipayProvider.bizContent(
                intentWithDescription("含\"引号\"与\\反斜杠"));

        JsonNode parsed = parseStrict(bizContent);
        assertEquals("含\"引号\"与\\反斜杠", parsed.path("subject").asText());
        assertEquals("99.00", parsed.path("total_amount").asText());
        assertEquals("FAST_INSTANT_TRADE_PAY", parsed.path("product_code").asText());
    }

    @Test
    void alipayBizContentUsesFallbackSubject() {
        PaymentIntentEntity intent = intentWithDescription(null);

        String bizContent = AlipayProvider.bizContent(intent);

        assertEquals("BareZen 订阅", parseStrict(bizContent).path("subject").asText());
        assertTrue(bizContent.contains("out_trade_no"));
    }
}
