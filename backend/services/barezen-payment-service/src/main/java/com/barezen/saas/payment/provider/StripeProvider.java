package com.barezen.saas.payment.provider;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.refund.RefundEntity;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stripe Checkout 渠道。
 *
 * <p>创建 Checkout Session 后返回托管支付页地址；查询 Session 的
 * payment_status 判断是否完成。密钥与 API 地址来自环境配置，
 * 未配置时发起支付返回 503。</p>
 */
@Component("stripe")
public class StripeProvider implements PaymentProvider {

    public static final String NAME = "stripe";

    private static final Logger log = LoggerFactory.getLogger(StripeProvider.class);
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);
    private static final long WEBHOOK_TOLERANCE_SECONDS = 300;

    private final String secretKey;
    private final String webhookSecret;
    private final RestClient restClient;

    public StripeProvider(
            @Value("${barezen.payments.stripe.secret-key:}") String secretKey,
            @Value("${barezen.payments.stripe.webhook-secret:}") String webhookSecret,
            @Value("${barezen.payments.stripe.api-base:https://api.stripe.com}") String apiBase) {
        this.secretKey = secretKey == null ? "" : secretKey.trim();
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        this.restClient = RestClient.builder()
                .baseUrl(apiBase)
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String confirm(PaymentIntentEntity intent, String providerReference) {
        throw new BareZenException(CommonErrorCode.CONFLICT,
                "Stripe 支付请使用渠道支付页完成");
    }

    @Override
    public RefundOutcome refund(PaymentIntentEntity intent, RefundEntity refund) {
        requireConfigured();
        String paymentIntent = paymentIntentOf(intent);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("payment_intent", paymentIntent);
        form.add("amount", String.valueOf(refund.getAmount()));
        form.add("metadata[local_refund_id]", refund.getId().toString());
        try {
            byte[] response = restClient.post()
                    .uri("/v1/refunds")
                    .header("Authorization", "Bearer " + secretKey)
                    .header("Idempotency-Key", refund.getId().toString())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(byte[].class);
            JsonNode node = MAPPER.readTree(response == null ? "{}"
                    : new String(response, java.nio.charset.StandardCharsets.UTF_8));
            if (node.path("id").asString("").isBlank()) {
                throw unavailable(null);
            }
            return mapRefund(node);
        } catch (HttpClientErrorException exception) {
            log.warn("Stripe 退款失败: status={}", exception.getStatusCode().value());
            throw unavailable(exception);
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public java.util.Optional<RefundOutcome> queryRefund(PaymentIntentEntity intent,
                                                         RefundEntity refund) {
        requireConfigured();
        if (refund.getProviderReference() != null && !refund.getProviderReference().isBlank()) {
            return queryRefundById(refund.getProviderReference());
        }
        try {
            String paymentIntent = paymentIntentOf(intent);
            byte[] response = restClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/v1/refunds")
                            .queryParam("payment_intent", paymentIntent)
                            .queryParam("limit", 100)
                            .build())
                    .header("Authorization", "Bearer " + secretKey)
                    .retrieve()
                    .body(byte[].class);
            JsonNode root = MAPPER.readTree(response == null ? "{}"
                    : new String(response, java.nio.charset.StandardCharsets.UTF_8));
            for (JsonNode node : root.path("data")) {
                if (refund.getId().toString().equals(
                        node.path("metadata").path("local_refund_id").asString(""))) {
                    return java.util.Optional.of(mapRefund(node));
                }
            }
            return java.util.Optional.empty();
        } catch (HttpClientErrorException.NotFound exception) {
            return java.util.Optional.empty();
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    private java.util.Optional<RefundOutcome> queryRefundById(String refundId) {
        try {
            byte[] response = restClient.get()
                    .uri("/v1/refunds/{id}", refundId)
                    .header("Authorization", "Bearer " + secretKey)
                    .retrieve()
                    .body(byte[].class);
            JsonNode node = MAPPER.readTree(response == null ? "{}"
                    : new String(response, java.nio.charset.StandardCharsets.UTF_8));
            if (node.path("id").asString("").isBlank()) {
                return java.util.Optional.empty();
            }
            return java.util.Optional.of(mapRefund(node));
        } catch (HttpClientErrorException.NotFound exception) {
            return java.util.Optional.empty();
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    private static RefundOutcome mapRefund(JsonNode node) {
        String id = node.path("id").asString("");
        String status = node.path("status").asString("");
        com.barezen.saas.payment.refund.RefundStatus mapped = switch (status) {
            case "succeeded" -> com.barezen.saas.payment.refund.RefundStatus.SUCCEEDED;
            case "failed", "canceled" -> com.barezen.saas.payment.refund.RefundStatus.FAILED;
            default -> com.barezen.saas.payment.refund.RefundStatus.PENDING;
        };
        return new RefundOutcome(mapped, id);
    }

    private String paymentIntentOf(PaymentIntentEntity intent) {
        if (intent.getProviderReference() == null || intent.getProviderReference().isBlank()) {
            throw new BareZenException(CommonErrorCode.CONFLICT, "支付意图缺少渠道引用");
        }
        try {
            byte[] response = restClient.get()
                    .uri("/v1/checkout/sessions/{id}", intent.getProviderReference())
                    .header("Authorization", "Bearer " + secretKey)
                    .retrieve()
                    .body(byte[].class);
            JsonNode node = MAPPER.readTree(response == null ? "{}"
                    : new String(response, java.nio.charset.StandardCharsets.UTF_8));
            String paymentIntent = node.path("payment_intent").asString("");
            if (paymentIntent.isBlank()) {
                throw new BareZenException(CommonErrorCode.CONFLICT,
                        "Stripe 支付尚未完成，不能退款");
            }
            return paymentIntent;
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public Optional<ProviderCheckout> createCheckout(PaymentIntentEntity intent,
                                                     PaymentInitiation initiation) {
        requireConfigured();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("mode", "payment");
        form.add("success_url", initiation.successUrl());
        form.add("cancel_url", initiation.cancelUrl());
        form.add("client_reference_id", intent.getId().toString());
        form.add("line_items[0][quantity]", "1");
        form.add("line_items[0][price_data][currency]", intent.getCurrency().toLowerCase());
        form.add("line_items[0][price_data][unit_amount]", String.valueOf(intent.getAmount()));
        form.add("line_items[0][price_data][product_data][name]",
                intent.getDescription() == null ? "BareZen 订阅" : intent.getDescription());
        form.add("metadata[payment_intent_id]", intent.getId().toString());
        try {
            byte[] response = restClient.post()
                    .uri("/v1/checkout/sessions")
                    .header("Authorization", "Bearer " + secretKey)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(byte[].class);
            JsonNode node = MAPPER.readTree(response == null ? "{}"
                    : new String(response, java.nio.charset.StandardCharsets.UTF_8));
            String id = node.path("id").asString("");
            String url = node.path("url").asString("");
            if (id.isBlank() || url.isBlank()) {
                throw unavailable(null);
            }
            return Optional.of(new ProviderCheckout(id, url));
        } catch (HttpClientErrorException exception) {
            log.warn("Stripe 创建 Checkout Session 失败: status={}",
                    exception.getStatusCode().value());
            throw unavailable(exception);
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public Optional<Boolean> queryPaid(PaymentIntentEntity intent) {
        requireConfigured();
        if (intent.getProviderReference() == null || intent.getProviderReference().isBlank()) {
            return Optional.of(false);
        }
        try {
            byte[] response = restClient.get()
                    .uri("/v1/checkout/sessions/{id}", intent.getProviderReference())
                    .header("Authorization", "Bearer " + secretKey)
                    .retrieve()
                    .body(byte[].class);
            JsonNode node = MAPPER.readTree(response == null ? "{}"
                    : new String(response, java.nio.charset.StandardCharsets.UTF_8));
            return Optional.of("paid".equals(node.path("payment_status").asString("")));
        } catch (HttpClientErrorException exception) {
            log.warn("Stripe 查询 Checkout Session 失败: status={}",
                    exception.getStatusCode().value());
            throw unavailable(exception);
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    /**
     * 校验 Stripe Webhook 签名，返回已完成的 Checkout Session 与实付金额。
     */
    public Optional<PaymentNotification> parseWebhook(Map<String, String> headers, String body) {
        if (webhookSecret.isBlank() || body == null) {
            return Optional.empty();
        }
        String header = headers.entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase("Stripe-Signature"))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
        if (header == null) {
            return Optional.empty();
        }
        String timestamp = null;
        String signature = null;
        for (String part : header.split(",")) {
            String[] pair = part.split("=", 2);
            if (pair.length == 2 && "t".equals(pair[0])) {
                timestamp = pair[1];
            }
            if (pair.length == 2 && "v1".equals(pair[0])) {
                signature = pair[1];
            }
        }
        if (timestamp == null || signature == null) {
            return Optional.empty();
        }
        long signedAt;
        try {
            signedAt = Long.parseLong(timestamp);
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }
        if (Math.abs(Instant.now().getEpochSecond() - signedAt) > WEBHOOK_TOLERANCE_SECONDS) {
            log.warn("Stripe Webhook 时间戳超出容忍范围");
            return Optional.empty();
        }
        String expected = hmac(webhookSecret, timestamp + "." + body);
        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8))) {
            return Optional.empty();
        }
        try {
            JsonNode root = MAPPER.readTree(body);
            String type = root.path("type").asString("");
            if (!"checkout.session.completed".equals(type)) {
                return Optional.empty();
            }
            JsonNode object = root.path("data").path("object");
            if (!"paid".equals(object.path("payment_status").asString(""))) {
                return Optional.empty();
            }
            String id = object.path("id").asString("");
            long amount = object.path("amount_total").asLong(0);
            String currency = object.path("currency").asString("");
            if (id.isBlank() || amount <= 0 || currency.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(new PaymentNotification(id, amount, currency));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    private static String hmac(String secret, String content) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return java.util.HexFormat.of().formatHex(
                    mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("Stripe Webhook 签名计算失败", exception);
        }
    }

    private void requireConfigured() {
        if (secretKey.isBlank()) {
            throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                    "Stripe 渠道未配置", Map.of("provider", NAME));
        }
    }

    private static BareZenException unavailable(Throwable cause) {
        return new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                "Stripe 渠道暂时不可用", Map.of("provider", NAME), cause);
    }
}
