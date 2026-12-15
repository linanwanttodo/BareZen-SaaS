package com.barezen.saas.payment.provider;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.refund.RefundEntity;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 微信支付 v3 Native 下单。
 *
 * <p>下单返回二维码内容；查询订单按 trade_state 判断结果。
 * 请求使用商户私钥 RSA-SHA256 签名，未配置商户参数时返回 503。</p>
 */
@Component("wechat")
public class WechatProvider implements PaymentProvider {

    public static final String NAME = "wechat";
    private static final String API_BASE = "https://api.mch.weixin.qq.com";
    private static final long NOTIFY_WINDOW_SECONDS = 300L;
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final Logger log = LoggerFactory.getLogger(WechatProvider.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String mchId;
    private final String appId;
    private final String serialNo;
    private final String privateKeyBase64;
    private final String notifyUrl;
    private final String apiV3Key;
    private final String platformPublicKey;
    private final String apiBase;
    private final RestClient restClient;

    public WechatProvider(
            @Value("${barezen.payments.wechat.mch-id:}") String mchId,
            @Value("${barezen.payments.wechat.app-id:}") String appId,
            @Value("${barezen.payments.wechat.serial-no:}") String serialNo,
            @Value("${barezen.payments.wechat.private-key:}") String privateKey,
            @Value("${barezen.payments.wechat.notify-url:}") String notifyUrl,
            @Value("${barezen.payments.wechat.api-v3-key:}") String apiV3Key,
            @Value("${barezen.payments.wechat.platform-public-key:}") String platformPublicKey,
            @Value("${barezen.payments.wechat.api-base:https://api.mch.weixin.qq.com}")
            String apiBase) {
        this.mchId = mchId == null ? "" : mchId.trim();
        this.appId = appId == null ? "" : appId.trim();
        this.serialNo = serialNo == null ? "" : serialNo.trim();
        this.privateKeyBase64 = privateKey == null ? "" : privateKey.trim();
        this.notifyUrl = notifyUrl == null ? "" : notifyUrl.trim();
        this.apiV3Key = apiV3Key == null ? "" : apiV3Key.trim();
        this.platformPublicKey = platformPublicKey == null ? "" : platformPublicKey.trim();
        this.apiBase = apiBase;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String confirm(PaymentIntentEntity intent, String providerReference) {
        throw new BareZenException(CommonErrorCode.CONFLICT, "微信支付请扫码完成");
    }

    @Override
    public RefundOutcome refund(PaymentIntentEntity intent, RefundEntity refund) {
        requireConfigured();
        String path = "/v3/refund/domestic/refunds";
        String body = "{\"out_trade_no\":\"" + intent.getId()
                + "\",\"out_refund_no\":\"" + refund.getId()
                + "\",\"amount\":{\"refund\":" + refund.getAmount()
                + ",\"total\":" + intent.getAmount()
                + ",\"currency\":\"" + intent.getCurrency() + "\"}}";
        String authorization = authorization("POST", path, body);
        try {
            byte[] response = restClient.post()
                    .uri(apiBase + path)
                    .header("Authorization", authorization)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(byte[].class);
            JsonNode node = MAPPER.readTree(response == null ? "{}"
                    : new String(response, StandardCharsets.UTF_8));
            String status = node.path("status").asString("");
            String refundId = node.path("refund_id").asString("");
            if ("SUCCESS".equals(status)) {
                return RefundOutcome.succeeded(refundId);
            }
            if ("PROCESSING".equals(status)) {
                return RefundOutcome.pending(refundId);
            }
            log.warn("微信支付退款失败: status={}", status);
            throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                    "微信支付退款失败", Map.of("provider", NAME));
        } catch (HttpClientErrorException exception) {
            log.warn("微信支付退款失败: http={}", exception.getStatusCode().value());
            throw unavailable(exception);
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public Optional<RefundOutcome> queryRefund(PaymentIntentEntity intent, RefundEntity refund) {
        requireConfigured();
        String path = "/v3/refund/domestic/refunds/" + refund.getId();
        String authorization = authorization("GET", path, "");
        try {
            byte[] response = restClient.get()
                    .uri(apiBase + path)
                    .header("Authorization", authorization)
                    .retrieve()
                    .body(byte[].class);
            JsonNode node = MAPPER.readTree(response == null ? "{}"
                    : new String(response, StandardCharsets.UTF_8));
            String status = node.path("status").asString("");
            String refundId = node.path("refund_id").asString("");
            return switch (status) {
                case "SUCCESS" -> Optional.of(RefundOutcome.succeeded(refundId));
                case "PROCESSING" -> Optional.of(RefundOutcome.pending(refundId));
                case "CLOSED", "ABNORMAL" -> Optional.of(RefundOutcome.failed(refundId));
                default -> Optional.empty();
            };
        } catch (HttpClientErrorException.NotFound exception) {
            return Optional.empty();
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public Optional<ProviderCheckout> createCheckout(PaymentIntentEntity intent,
                                                     PaymentInitiation initiation) {
        requireConfigured();
        String body = orderBodyJson(appId, mchId, notifyUrl, intent);
        String path = "/v3/pay/transactions/native";
        String authorization = authorization("POST", path, body);
        try {
            byte[] response = restClient.post()
                    .uri(apiBase + path)
                    .header("Authorization", authorization)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(byte[].class);
            JsonNode node = MAPPER.readTree(response == null ? "{}"
                    : new String(response, StandardCharsets.UTF_8));
            String codeUrl = node.path("code_url").asString("");
            if (codeUrl.isBlank()) {
                throw unavailable(null);
            }
            return Optional.of(new ProviderCheckout(intent.getId().toString(), codeUrl));
        } catch (HttpClientErrorException exception) {
            log.warn("微信支付下单失败: status={}", exception.getStatusCode().value());
            throw unavailable(exception);
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    /** 通知时间戳必须落在前后 5 分钟内，防止重放旧通知。 */
    static boolean freshTimestamp(String timestamp, long nowEpochSecond) {
        try {
            long value = Long.parseLong(timestamp);
            return Math.abs(nowEpochSecond - value) <= NOTIFY_WINDOW_SECONDS;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    /**
     * 校验并解密支付通知，返回订单号与实付金额；签名、解密或字段不合法时返回空。
     */
    public Optional<PaymentNotification> parseNotify(Map<String, String> headers, String body) {
        if (apiV3Key.isBlank() || platformPublicKey.isBlank() || body == null) {
            return Optional.empty();
        }
        String timestamp = header(headers, "Wechatpay-Timestamp");
        String nonce = header(headers, "Wechatpay-Nonce");
        String signature = header(headers, "Wechatpay-Signature");
        if (timestamp == null || nonce == null || signature == null) {
            return Optional.empty();
        }
        if (!freshTimestamp(timestamp, Instant.now().getEpochSecond())) {
            log.warn("微信支付通知时间戳超出窗口");
            return Optional.empty();
        }
        String content = timestamp + "\n" + nonce + "\n" + body + "\n";
        if (!RsaSignatures.verify(RsaSignatures.publicKey(platformPublicKey), content,
                signature)) {
            return Optional.empty();
        }
        try {
            JsonNode root = MAPPER.readTree(body);
            JsonNode resource = root.path("resource");
            String ciphertext = resource.path("ciphertext").asString("");
            String resourceNonce = resource.path("nonce").asString("");
            String associated = resource.path("associated_data").asString("");
            if (ciphertext.isBlank() || resourceNonce.isBlank()) {
                return Optional.empty();
            }
            byte[] plain = decrypt(ciphertext, resourceNonce, associated);
            JsonNode payload = MAPPER.readTree(new String(plain, StandardCharsets.UTF_8));
            if (!"SUCCESS".equals(payload.path("trade_state").asString(""))) {
                return Optional.empty();
            }
            if (!mchId.equals(payload.path("mchid").asString(""))
                    || !appId.equals(payload.path("appid").asString(""))) {
                log.warn("微信支付通知商户号或应用号不匹配");
                return Optional.empty();
            }
            String outTradeNo = payload.path("out_trade_no").asString("");
            var amountNode = payload.path("amount");
            // 有优惠时 payer_total 小于订单金额：入账必须按订单金额 total
            long amount = amountNode.path("total").asLong(0);
            if (amount <= 0) {
                amount = amountNode.path("payer_total").asLong(0);
            }
            String currency = amountNode.path("currency").asString("CNY");
            if (outTradeNo.isBlank() || amount <= 0) {
                return Optional.empty();
            }
            return Optional.of(new PaymentNotification(outTradeNo, amount, currency));
        } catch (RuntimeException exception) {
            log.warn("微信支付通知解密失败");
            return Optional.empty();
        }
    }

    private byte[] decrypt(String ciphertext, String nonce, String associated) {
        try {
            javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            javax.crypto.spec.SecretKeySpec key = new javax.crypto.spec.SecretKeySpec(
                    apiV3Key.getBytes(StandardCharsets.UTF_8), "AES");
            cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key,
                    new javax.crypto.spec.GCMParameterSpec(128,
                            nonce.getBytes(StandardCharsets.UTF_8)));
            cipher.updateAAD(associated.getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(Base64.getDecoder().decode(ciphertext));
        } catch (Exception exception) {
            throw new IllegalStateException("微信支付通知解密失败", exception);
        }
    }

    private static String header(Map<String, String> headers, String name) {
        return headers.entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    @Override
    public Optional<Boolean> queryPaid(PaymentIntentEntity intent) {
        requireConfigured();
        String path = "/v3/pay/transactions/out-trade-no/" + intent.getId() + "?mchid=" + mchId;
        String authorization = authorization("GET", path, "");
        try {
            byte[] response = restClient.get()
                    .uri(apiBase + path)
                    .header("Authorization", authorization)
                    .retrieve()
                    .body(byte[].class);
            JsonNode node = MAPPER.readTree(response == null ? "{}"
                    : new String(response, StandardCharsets.UTF_8));
            return Optional.of("SUCCESS".equals(node.path("trade_state").asString("")));
        } catch (HttpClientErrorException exception) {
            log.warn("微信支付查询失败: status={}", exception.getStatusCode().value());
            throw unavailable(exception);
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    private String authorization(String method, String path, String body) {
        PrivateKey key = RsaSignatures.privateKey(privateKeyBase64);
        String nonce = HexFormat.of().formatHex(randomBytes(16));
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String message = method + "\n" + path + "\n" + timestamp + "\n" + nonce + "\n" + body + "\n";
        String signature = RsaSignatures.sign(key, message);
        return "WECHATPAY2-SHA256-RSA2048 mchid=\"" + mchId + "\",nonce_str=\"" + nonce
                + "\",signature=\"" + signature + "\",timestamp=\"" + timestamp
                + "\",serial_no=\"" + serialNo + "\"";
    }

    private static byte[] randomBytes(int size) {
        byte[] bytes = new byte[size];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    /**
     * 用 JSON 序列化而不是手工拼接：描述文案中的引号、反斜杠必须转义。
     */
    static String orderBodyJson(String appId, String mchId, String notifyUrl,
                                PaymentIntentEntity intent) {
        String description = intent.getDescription() == null
                ? "BareZen 订阅" : intent.getDescription();
        Map<String, Object> amount = new LinkedHashMap<>();
        amount.put("total", intent.getAmount());
        amount.put("currency", intent.getCurrency());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("appid", appId);
        body.put("mchid", mchId);
        body.put("description", description);
        body.put("out_trade_no", intent.getId().toString());
        body.put("notify_url", notifyUrl);
        body.put("amount", amount);
        return MAPPER.writeValueAsString(body);
    }

    private void requireConfigured() {
        if (mchId.isBlank() || appId.isBlank() || serialNo.isBlank()
                || privateKeyBase64.isBlank()) {
            throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                    "微信支付渠道未配置", Map.of("provider", NAME));
        }
    }

    private static BareZenException unavailable(Throwable cause) {
        return new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                "微信支付渠道暂时不可用", Map.of("provider", NAME), cause);
    }
}
