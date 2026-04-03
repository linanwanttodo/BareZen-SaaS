package com.barezen.saas.payment.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 支付宝与微信支付协议测试，使用本地 HTTP 桩与临时密钥。
 */
class ChannelProviderTest {

    private HttpServer server;
    private String privateKey;
    private String publicKey;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        privateKey = Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
        publicKey = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/gateway.do", exchange -> respond(exchange,
                "{\"alipay_trade_query_response\":{\"trade_status\":\"TRADE_SUCCESS\"}}"));
        server.createContext("/v3/pay/transactions/native", exchange -> {
            assertTrue(exchange.getRequestHeaders().getFirst("Authorization")
                    .startsWith("WECHATPAY2-SHA256-RSA2048"));
            respond(exchange, "{\"code_url\":\"weixin://wxpay/bizpayurl?pr=test\"}");
        });
        server.createContext("/v3/pay/transactions/out-trade-no", exchange ->
                respond(exchange, "{\"trade_state\":\"SUCCESS\"}"));
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void alipayBuildsSignedPagePayUrlAndQueriesTrade() {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        AlipayProvider provider = new AlipayProvider("2021000000000000", privateKey, publicKey,
                "https://example.com/notify", base + "/gateway.do");

        Optional<ProviderCheckout> checkout = provider.createCheckout(intent(),
                new PaymentInitiation("https://example.com/return", "https://example.com/cancel"));

        assertTrue(checkout.isPresent());
        assertTrue(checkout.get().clientPayload().contains("method=alipay.trade.page.pay"));
        assertTrue(checkout.get().clientPayload().contains("sign="));
        assertEquals(Optional.of(true), provider.queryPaid(intent()));
    }

    @Test
    void wechatCreatesNativeOrderAndQueriesState() {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        WechatProvider provider = new WechatProvider("1900000001", "wx0000000000000001",
                "SERIAL123", privateKey, "https://example.com/notify", base);

        Optional<ProviderCheckout> checkout = provider.createCheckout(intent(),
                new PaymentInitiation("https://example.com/return", "https://example.com/cancel"));

        assertTrue(checkout.isPresent());
        assertEquals("weixin://wxpay/bizpayurl?pr=test", checkout.get().clientPayload());
        assertEquals(Optional.of(true), provider.queryPaid(intent()));
    }

    private static PaymentIntentEntity intent() {
        PaymentIntentEntity intent = new PaymentIntentEntity();
        intent.setId(UUID.randomUUID());
        intent.setAmount(9900);
        intent.setCurrency("CNY");
        intent.setDescription("专业版订阅");
        return intent;
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String json)
            throws java.io.IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
