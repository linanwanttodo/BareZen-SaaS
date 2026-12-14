package com.barezen.saas.subscription.client;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 基于 RestClient 的 Payment 客户端。
 */
@Component
public class RestPaymentClient implements PaymentClient {

    private static final ParameterizedTypeReference<ApiEnvelope<PaymentIntent>> INTENT_TYPE =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient restClient;

    public RestPaymentClient(CheckoutClientProperties properties) {
        this.restClient = RestClientFactory.create(properties.getPayment().getBaseUrl(), properties.getInternalToken());
    }

    @Override
    public PaymentIntent linkSubscription(UUID paymentIntentId, UUID subscriptionId) {
        try {
            ApiEnvelope<PaymentIntent> envelope = restClient.post()
                    .uri("/internal-api/v1/payments/intents/{id}/subscription", paymentIntentId)
                    .body(Map.of("subscriptionId", subscriptionId))
                    .retrieve()
                    .body(INTENT_TYPE);
            if (envelope == null || envelope.data() == null) {
                throw unavailable(null);
            }
            return envelope.data();
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public PaymentIntent claimForRenewal(UUID paymentIntentId, UUID subscriptionId) {
        try {
            ApiEnvelope<PaymentIntent> envelope = restClient.post()
                    .uri("/internal-api/v1/payments/intents/{id}/renewal-claim", paymentIntentId)
                    .body(Map.of("subscriptionId", subscriptionId))
                    .retrieve()
                    .body(INTENT_TYPE);
            if (envelope == null || envelope.data() == null) {
                throw unavailable(null);
            }
            return envelope.data();
        } catch (HttpClientErrorException.Conflict exception) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付意图已被使用",
                    Map.of("paymentIntentId", "该支付意图已用于结账或续费"));
        } catch (HttpClientErrorException.NotFound exception) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付意图不存在", Map.of("paymentIntentId", "支付意图不存在"));
        } catch (HttpClientErrorException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "支付请求不合法", Map.of("request", "支付服务拒绝了请求"));
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public Optional<PaymentIntent> findById(UUID paymentIntentId) {
        try {
            ApiEnvelope<PaymentIntent> envelope = restClient.get()
                    .uri("/internal-api/v1/payments/intents/{id}", paymentIntentId)
                    .retrieve()
                    .body(INTENT_TYPE);
            if (envelope == null || envelope.data() == null) {
                throw unavailable(null);
            }
            return Optional.of(envelope.data());
        } catch (HttpClientErrorException.NotFound exception) {
            return Optional.empty();
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public Optional<PaymentIntent> findByIdempotencyKey(UUID tenantId, String idempotencyKey) {
        try {
            ApiEnvelope<PaymentIntent> envelope = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/internal-api/v1/payments/intents")
                            .queryParam("tenantId", tenantId)
                            .queryParam("idempotencyKey", idempotencyKey)
                            .build())
                    .retrieve()
                    .body(INTENT_TYPE);
            if (envelope == null || envelope.data() == null) {
                throw unavailable(null);
            }
            return Optional.of(envelope.data());
        } catch (HttpClientErrorException exception) {
            if (exception.getStatusCode().value() == 404) {
                return Optional.empty();
            }
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "支付请求不合法", Map.of("request", "支付服务拒绝了请求"));
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public PaymentIntent createIntent(CreatePaymentIntentCommand command) {
        try {
            ApiEnvelope<PaymentIntent> envelope = restClient.post()
                    .uri("/internal-api/v1/payments/intents")
                    .body(command)
                    .retrieve()
                    .body(INTENT_TYPE);
            if (envelope == null || envelope.data() == null) {
                throw unavailable(null);
            }
            return envelope.data();
        } catch (HttpClientErrorException.NotFound exception) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "支付意图不存在", Map.of("paymentIntentId", "支付意图不存在"));
        } catch (HttpClientErrorException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "支付请求不合法", Map.of("request", "支付服务拒绝了请求"));
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public PaymentIntent confirmIntent(UUID paymentIntentId, String providerReference) {
        try {
            ApiEnvelope<PaymentIntent> envelope = restClient.post()
                    .uri("/internal-api/v1/payments/intents/{id}/confirm", paymentIntentId)
                    .body(Map.of("providerReference", providerReference == null ? "" : providerReference))
                    .retrieve()
                    .body(INTENT_TYPE);
            if (envelope == null || envelope.data() == null) {
                throw unavailable(null);
            }
            return envelope.data();
        } catch (HttpClientErrorException.NotFound exception) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "支付意图不存在", Map.of("paymentIntentId", "支付意图不存在"));
        } catch (HttpClientErrorException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "支付请求不合法", Map.of("request", "支付服务拒绝了请求"));
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public PaymentIntent initiateIntent(UUID paymentIntentId, String successUrl,
                                        String cancelUrl) {
        try {
            ApiEnvelope<PaymentIntent> envelope = restClient.post()
                    .uri("/internal-api/v1/payments/intents/{id}/initiate", paymentIntentId)
                    .body(Map.of("successUrl", successUrl, "cancelUrl", cancelUrl))
                    .retrieve()
                    .body(INTENT_TYPE);
            if (envelope == null || envelope.data() == null) {
                throw unavailable(null);
            }
            return envelope.data();
        } catch (HttpClientErrorException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "支付渠道拒绝了请求", Map.of("provider", "支付渠道不可用"));
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public PaymentIntent syncIntent(UUID paymentIntentId) {
        try {
            ApiEnvelope<PaymentIntent> envelope = restClient.post()
                    .uri("/internal-api/v1/payments/intents/{id}/sync", paymentIntentId)
                    .retrieve()
                    .body(INTENT_TYPE);
            if (envelope == null || envelope.data() == null) {
                throw unavailable(null);
            }
            return envelope.data();
        } catch (HttpClientErrorException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "支付查询失败", Map.of("provider", "支付渠道不可用"));
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    private static BareZenException unavailable(Throwable cause) {
        return new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                "支付服务暂时不可用", Map.of("service", "支付服务"), cause);
    }
}