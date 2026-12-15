package com.barezen.saas.payment.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundStatus;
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
        server.createContext("/gateway.do", exchange -> {
            String requestBody = new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8);
            if (requestBody.contains("alipay.trade.fastpay.refund.query")) {
                respond(exchange, "{\"alipay_trade_fastpay_refund_query_response\":"
                        + "{\"code\":\"10000\",\"refund_amount\":\"10.00\","
                        + "\"trade_no\":\"trade_1\"}}");
            } else if (requestBody.contains("alipay.trade.refund")) {
                respond(exchange, "{\"alipay_trade_refund_response\":"
                        + "{\"code\":\"10000\",\"trade_no\":\"trade_1\"}}");
            } else {
                respond(exchange,
                        "{\"alipay_trade_query_response\":{\"trade_status\":\"TRADE_SUCCESS\"}}");
            }
        });
        server.createContext("/v3/pay/transactions/native", exchange -> {
            assertTrue(exchange.getRequestHeaders().getFirst("Authorization")
                    .startsWith("WECHATPAY2-SHA256-RSA2048"));
            respond(exchange, "{\"code_url\":\"weixin://wxpay/bizpayurl?pr=test\"}");
        });
        server.createContext("/v3/pay/transactions/out-trade-no", exchange ->
                respond(exchange, "{\"trade_state\":\"SUCCESS\"}"));
        server.createContext("/v3/refund/domestic/refunds", exchange ->
                respond(exchange, "{\"status\":\"SUCCESS\",\"refund_id\":\"wx_refund_1\"}"));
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
                "SERIAL123", privateKey, "https://example.com/notify", "", "", base);

        Optional<ProviderCheckout> checkout = provider.createCheckout(intent(),
                new PaymentInitiation("https://example.com/return", "https://example.com/cancel"));

        assertTrue(checkout.isPresent());
        assertEquals("weixin://wxpay/bizpayurl?pr=test", checkout.get().clientPayload());
        assertEquals(Optional.of(true), provider.queryPaid(intent()));
    }

    @Test
    void alipayVerifiesSignedNotification() throws Exception {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        AlipayProvider provider = new AlipayProvider("2021000000000000", privateKey, publicKey,
                "https://example.com/notify", base + "/gateway.do");
        java.util.Map<String, String> params = new java.util.TreeMap<>();
        params.put("app_id", "2021000000000000");
        params.put("out_trade_no", "intent-1");
        params.put("total_amount", "99.00");
        params.put("trade_status", "TRADE_SUCCESS");
        String content = "app_id=2021000000000000&out_trade_no=intent-1"
                + "&total_amount=99.00&trade_status=TRADE_SUCCESS";
        params.put("sign", RsaSignatures.sign(RsaSignatures.privateKey(privateKey), content));

        assertEquals(Optional.of(new PaymentNotification("intent-1", 9900,
                        PaymentNotification.PLACEHOLDER_CURRENCY)),
                provider.verifyNotify(params));
    }

    @Test
    void alipayRejectsNotificationForAnotherApp() throws Exception {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        AlipayProvider provider = new AlipayProvider("2021000000000000", privateKey, publicKey,
                "https://example.com/notify", base + "/gateway.do");
        java.util.Map<String, String> params = new java.util.TreeMap<>();
        params.put("app_id", "2021999999999999");
        params.put("out_trade_no", "intent-1");
        params.put("total_amount", "99.00");
        params.put("trade_status", "TRADE_SUCCESS");
        String content = "app_id=2021999999999999&out_trade_no=intent-1"
                + "&total_amount=99.00&trade_status=TRADE_SUCCESS";
        params.put("sign", RsaSignatures.sign(RsaSignatures.privateKey(privateKey), content));

        assertTrue(provider.verifyNotify(params).isEmpty());
    }

    @Test
    void wechatVerifiesAndDecryptsNotification() throws Exception {
        String apiV3Key = "0123456789abcdef0123456789abcdef";
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        WechatProvider provider = new WechatProvider("1900000001", "wx1", "SERIAL123",
                privateKey, "https://example.com/notify", apiV3Key, publicKey, base);
        String payload = "{\"mchid\":\"1900000001\",\"appid\":\"wx1\","
                + "\"out_trade_no\":\"intent-2\",\"trade_state\":\"SUCCESS\","
                + "\"amount\":{\"total\":9900,\"currency\":\"CNY\"}}";
        javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,
                new javax.crypto.spec.SecretKeySpec(apiV3Key.getBytes(StandardCharsets.UTF_8),
                        "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, "123456789012".getBytes(
                        StandardCharsets.UTF_8)));
        cipher.updateAAD("transaction".getBytes(StandardCharsets.UTF_8));
        String ciphertext = Base64.getEncoder().encodeToString(
                cipher.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        String body = "{\"resource\":{\"ciphertext\":\"" + ciphertext
                + "\",\"nonce\":\"123456789012\",\"associated_data\":\"transaction\"}}";
        String timestamp = String.valueOf(java.time.Instant.now().getEpochSecond());
        String nonce = "nonce123";
        String signature = RsaSignatures.sign(RsaSignatures.privateKey(privateKey),
                timestamp + "\n" + nonce + "\n" + body + "\n");
        java.util.Map<String, String> headers = java.util.Map.of(
                "Wechatpay-Timestamp", timestamp,
                "Wechatpay-Nonce", nonce,
                "Wechatpay-Signature", signature);

        assertEquals(Optional.of(new PaymentNotification("intent-2", 9900, "CNY")),
                provider.parseNotify(headers, body));
    }

    @Test
    void alipayRejectsTamperedNotification() throws Exception {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        AlipayProvider provider = new AlipayProvider("2021000000000000", privateKey, publicKey,
                "https://example.com/notify", base + "/gateway.do");
        java.util.Map<String, String> params = new java.util.TreeMap<>();
        params.put("app_id", "2021000000000000");
        params.put("out_trade_no", "intent-1");
        params.put("total_amount", "99.00");
        params.put("trade_status", "TRADE_SUCCESS");
        String content = "app_id=2021000000000000&out_trade_no=intent-1"
                + "&total_amount=99.00&trade_status=TRADE_SUCCESS";
        params.put("sign", RsaSignatures.sign(RsaSignatures.privateKey(privateKey), content));
        // 签名后篡改金额：验签必须失败
        params.put("total_amount", "0.01");

        assertTrue(provider.verifyNotify(params).isEmpty());
    }

    @Test
    void wechatRejectsTamperedNotification() throws Exception {
        String apiV3Key = "0123456789abcdef";
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        WechatProvider provider = new WechatProvider("1900000001", "wx1", "SERIAL123",
                privateKey, "https://example.com/notify", apiV3Key, publicKey, base);
        String payload = "{\"mchid\":\"1900000001\",\"appid\":\"wx1\","
                + "\"out_trade_no\":\"intent-2\",\"trade_state\":\"SUCCESS\","
                + "\"amount\":{\"total\":9900,\"currency\":\"CNY\"}}";
        javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,
                new javax.crypto.spec.SecretKeySpec(apiV3Key.getBytes(StandardCharsets.UTF_8),
                        "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, "123456789012".getBytes(
                        StandardCharsets.UTF_8)));
        cipher.updateAAD("transaction".getBytes(StandardCharsets.UTF_8));
        String ciphertext = Base64.getEncoder().encodeToString(
                cipher.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        String body = "{\"resource\":{\"ciphertext\":\"" + ciphertext
                + "\",\"nonce\":\"123456789012\",\"associated_data\":\"transaction\"}}";
        String timestamp = String.valueOf(java.time.Instant.now().getEpochSecond());
        String nonce = "nonce123";
        String signature = RsaSignatures.sign(RsaSignatures.privateKey(privateKey),
                timestamp + "\n" + nonce + "\n" + body + "\n");
        java.util.Map<String, String> headers = java.util.Map.of(
                "Wechatpay-Timestamp", timestamp,
                "Wechatpay-Nonce", nonce,
                "Wechatpay-Signature", signature);
        String tampered = body.replace("transaction", "transactionX");

        assertTrue(provider.parseNotify(headers, tampered).isEmpty());
    }

    @Test
    void refundsThroughAlipayAndWechat() {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        AlipayProvider alipay = new AlipayProvider("2021000000000000", privateKey, publicKey,
                "https://example.com/notify", base + "/gateway.do");
        WechatProvider wechat = new WechatProvider("1900000001", "wx1", "SERIAL123",
                privateKey, "https://example.com/notify", "", "", base);
        com.barezen.saas.payment.refund.RefundEntity refund =
                new com.barezen.saas.payment.refund.RefundEntity();
        refund.setId(UUID.randomUUID());
        refund.setAmount(1000);

        RefundOutcome alipayOutcome = alipay.refund(intent(), refund);
        RefundOutcome wechatOutcome = wechat.refund(intent(), refund);
        assertEquals(RefundStatus.SUCCEEDED, alipayOutcome.status());
        assertEquals(RefundStatus.SUCCEEDED, wechatOutcome.status());
    }

    @Test
    void queriesAlipayAndWechatRefund() {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        AlipayProvider alipay = new AlipayProvider("2021000000000000", privateKey, publicKey,
                "https://example.com/notify", base + "/gateway.do");
        WechatProvider wechat = new WechatProvider("1900000001", "wx1", "SERIAL123",
                privateKey, "https://example.com/notify", "", "", base);
        RefundEntity refund = new RefundEntity();
        refund.setId(UUID.randomUUID());
        refund.setAmount(1000);

        Optional<RefundOutcome> alipayOutcome = alipay.queryRefund(intent(), refund);
        Optional<RefundOutcome> wechatOutcome = wechat.queryRefund(intent(), refund);

        assertTrue(alipayOutcome.isPresent());
        assertEquals(RefundStatus.SUCCEEDED, alipayOutcome.get().status());
        assertTrue(wechatOutcome.isPresent());
        assertEquals("wx_refund_1", wechatOutcome.get().providerReference());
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
