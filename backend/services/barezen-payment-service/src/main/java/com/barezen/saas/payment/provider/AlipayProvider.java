package com.barezen.saas.payment.provider;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.refund.RefundEntity;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 支付宝电脑网站支付。
 *
 * <p>发起时本地生成 RSA2 签名的跳转地址，不调用下单接口；
 * 查询时调用 alipay.trade.query 并按 trade_status 判断结果。商户未配置时返回 503。</p>
 */
@Component("alipay")
public class AlipayProvider implements PaymentProvider {

    public static final String NAME = "alipay";
    private static final String GATEWAY = "https://openapi.alipay.com/gateway.do";
    private static final String PAGE_PAY = "alipay.trade.page.pay";
    private static final String QUERY = "alipay.trade.query";
    private static final String CHARSET = "utf-8";
    private static final String SIGN_TYPE = "RSA2";
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Logger log = LoggerFactory.getLogger(AlipayProvider.class);
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final String appId;
    private final String privateKey;
    private final String alipayPublicKey;
    private final String notifyUrl;
    private final String gateway;
    private final RestClient restClient;

    public AlipayProvider(
            @Value("${barezen.payments.alipay.app-id:}") String appId,
            @Value("${barezen.payments.alipay.private-key:}") String privateKey,
            @Value("${barezen.payments.alipay.public-key:}") String alipayPublicKey,
            @Value("${barezen.payments.alipay.notify-url:}") String notifyUrl,
            @Value("${barezen.payments.alipay.gateway:https://openapi.alipay.com/gateway.do}")
            String gateway) {
        this.appId = appId == null ? "" : appId.trim();
        this.privateKey = privateKey == null ? "" : privateKey.trim();
        this.alipayPublicKey = alipayPublicKey == null ? "" : alipayPublicKey.trim();
        this.notifyUrl = notifyUrl == null ? "" : notifyUrl.trim();
        this.gateway = gateway;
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
        throw new BareZenException(CommonErrorCode.CONFLICT, "支付宝支付请使用支付页完成");
    }

    @Override
    public RefundOutcome refund(PaymentIntentEntity intent, RefundEntity refund) {
        requireConfigured();
        Map<String, String> params = baseParams("alipay.trade.refund", intent, null);
        String amount = BigDecimal.valueOf(refund.getAmount(), 2).toPlainString();
        params.put("biz_content", "{\"out_trade_no\":\"" + intent.getId()
                + "\",\"refund_amount\":\"" + amount + "\",\"out_request_no\":\""
                + refund.getId() + "\"}");
        params.put("sign", sign(params));
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        params.forEach(form::add);
        try {
            byte[] response = restClient.post()
                    .uri(gateway)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(byte[].class);
            JsonNode root = MAPPER.readTree(response == null ? "{}"
                    : new String(response, StandardCharsets.UTF_8));
            JsonNode body = root.path("alipay_trade_refund_response");
            if (!"10000".equals(body.path("code").asString(""))) {
                log.warn("支付宝退款失败: code={}", body.path("code").asString(""));
                throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                        "支付宝退款失败", Map.of("provider", NAME));
            }
            String tradeNo = body.path("trade_no").asString("");
            return RefundOutcome.succeeded(
                    tradeNo.isBlank() ? refund.getId().toString() : tradeNo);
        } catch (RestClientException exception) {
            log.warn("支付宝退款请求失败");
            throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                    "支付宝渠道暂时不可用", Map.of("provider", NAME), exception);
        }
    }

    @Override
    public Optional<RefundOutcome> queryRefund(PaymentIntentEntity intent, RefundEntity refund) {
        requireConfigured();
        Map<String, String> params = baseParams("alipay.trade.fastpay.refund.query", intent, null);
        params.put("biz_content", "{\"out_trade_no\":\"" + intent.getId()
                + "\",\"out_request_no\":\"" + refund.getId() + "\"}");
        params.put("sign", sign(params));
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        params.forEach(form::add);
        try {
            byte[] response = restClient.post()
                    .uri(gateway)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(byte[].class);
            JsonNode root = MAPPER.readTree(response == null ? "{}"
                    : new String(response, StandardCharsets.UTF_8));
            JsonNode body = root.path("alipay_trade_fastpay_refund_query_response");
            String code = body.path("code").asString("");
            String refundAmount = body.path("refund_amount").asString("");
            if ("10000".equals(code) && !refundAmount.isBlank()) {
                String tradeNo = body.path("trade_no").asString("");
                return Optional.of(RefundOutcome.succeeded(
                        tradeNo.isBlank() ? refund.getId().toString() : tradeNo));
            }
            return Optional.empty();
        } catch (RestClientException exception) {
            log.warn("支付宝退款查询失败");
            throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                    "支付宝渠道暂时不可用", Map.of("provider", NAME), exception);
        }
    }

    @Override
    public Optional<ProviderCheckout> createCheckout(PaymentIntentEntity intent,
                                                     PaymentInitiation initiation) {
        requireConfigured();
        Map<String, String> params = baseParams(PAGE_PAY, intent, initiation.successUrl());
        params.put("biz_content", bizContent(intent));
        String sign = sign(params);
        String url = gateway + "?" + encode(params) + "&sign=" + urlEncode(sign);
        return Optional.of(new ProviderCheckout(intent.getId().toString(), url));
    }

    /**
     * 校验异步通知签名与商户、金额字段，签名或字段不合法时返回空。
     */
    public Optional<PaymentNotification> verifyNotify(Map<String, String> params) {
        if (appId.isBlank() || privateKey.isBlank() || alipayPublicKey.isBlank()) {
            return Optional.empty();
        }
        String signature = params.get("sign");
        if (signature == null || signature.isBlank()) {
            return Optional.empty();
        }
        Map<String, String> signed = new TreeMap<>();
        params.forEach((key, value) -> {
            if (!"sign".equals(key) && !"sign_type".equals(key) && value != null
                    && !value.isBlank()) {
                signed.put(key, value);
            }
        });
        String content = signed.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("&"));
        if (!RsaSignatures.verify(RsaSignatures.publicKey(alipayPublicKey), content, signature)) {
            return Optional.empty();
        }
        if (!appId.equals(params.get("app_id"))) {
            log.warn("支付宝通知 app_id 不匹配");
            return Optional.empty();
        }
        String status = params.getOrDefault("trade_status", "");
        if (!"TRADE_SUCCESS".equals(status) && !"TRADE_FINISHED".equals(status)) {
            return Optional.empty();
        }
        String outTradeNo = params.get("out_trade_no");
        if (outTradeNo == null || outTradeNo.isBlank()) {
            return Optional.empty();
        }
        long amount;
        String receivedAmount = params.get("receipt_amount");
        if (receivedAmount == null || receivedAmount.isBlank()) {
            receivedAmount = params.getOrDefault("total_amount", "");
        }
        try {
            amount = new java.math.BigDecimal(receivedAmount)
                    .movePointRight(2).longValueExact();
        } catch (NumberFormatException | ArithmeticException exception) {
            log.warn("支付宝通知金额格式不合法");
            return Optional.empty();
        }
        if (amount <= 0) {
            log.warn("支付宝通知金额必须大于 0");
            return Optional.empty();
        }
        // 异步通知不携带币种，使用占位值让业务层跳过币种比对
        return Optional.of(new PaymentNotification(outTradeNo, amount,
                PaymentNotification.PLACEHOLDER_CURRENCY));
    }

    @Override
    public Optional<Boolean> queryPaid(PaymentIntentEntity intent) {
        requireConfigured();
        Map<String, String> params = baseParams(QUERY, intent, null);
        params.put("biz_content", "{\"out_trade_no\":\"" + intent.getId() + "\"}");
        params.put("sign", sign(params));
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        params.forEach(form::add);
        try {
            byte[] response = restClient.post()
                    .uri(gateway)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(byte[].class);
            JsonNode root = MAPPER.readTree(response == null ? "{}"
                    : new String(response, StandardCharsets.UTF_8));
            JsonNode body = root.path("alipay_trade_query_response");
            String tradeStatus = body.path("trade_status").asString("");
            return Optional.of("TRADE_SUCCESS".equals(tradeStatus)
                    || "TRADE_FINISHED".equals(tradeStatus));
        } catch (RestClientException exception) {
            log.warn("支付宝查询失败");
            throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                    "支付宝渠道暂时不可用", Map.of("provider", NAME), exception);
        }
    }

    private Map<String, String> baseParams(String method, PaymentIntentEntity intent,
                                           String returnUrl) {
        Map<String, String> params = new TreeMap<>();
        params.put("app_id", appId);
        params.put("method", method);
        params.put("format", "JSON");
        params.put("charset", CHARSET);
        params.put("sign_type", SIGN_TYPE);
        params.put("timestamp", ZonedDateTime.now(ZoneId.of("Asia/Shanghai")).format(TIMESTAMP));
        params.put("version", "1.0");
        if (!notifyUrl.isBlank()) {
            params.put("notify_url", notifyUrl);
        }
        if (returnUrl != null && !returnUrl.isBlank()) {
            params.put("return_url", returnUrl);
        }
        return params;
    }

    /**
     * 用 JSON 序列化而不是手工拼接：描述文案中的引号、反斜杠必须转义，
     * 否则商家会把 biz_content 解析成被破坏的报文。
     */
    static String bizContent(PaymentIntentEntity intent) {
        String amount = BigDecimal.valueOf(intent.getAmount(), 2).toPlainString();
        String subject = intent.getDescription() == null ? "BareZen 订阅" : intent.getDescription();
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("out_trade_no", intent.getId().toString());
        content.put("product_code", "FAST_INSTANT_TRADE_PAY");
        content.put("total_amount", amount);
        content.put("subject", subject);
        return MAPPER.writeValueAsString(content);
    }

    private String sign(Map<String, String> params) {
        String content = params.entrySet().stream()
                .filter(entry -> entry.getValue() != null && !entry.getValue().isBlank())
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("&"));
        return RsaSignatures.sign(RsaSignatures.privateKey(privateKey), content);
    }

    private static String encode(Map<String, String> params) {
        return params.entrySet().stream()
                .filter(entry -> !"sign".equals(entry.getKey()))
                .map(entry -> urlEncode(entry.getKey()) + "=" + urlEncode(entry.getValue()))
                .collect(Collectors.joining("&"));
    }

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private void requireConfigured() {
        if (appId.isBlank() || privateKey.isBlank()) {
            throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                    "支付宝渠道未配置", Map.of("provider", NAME));
        }
    }
}
