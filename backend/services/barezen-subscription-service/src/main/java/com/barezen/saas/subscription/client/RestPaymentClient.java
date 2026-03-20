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
        this.restClient = RestClientFactory.create(properties.getPayment().getBaseUrl());
    }

    @Override
    public Optional<PaymentIntent> findByIdempotencyKey(String idempotencyKey) {
        try {
            ApiEnvelope<PaymentIntent> envelope = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/internal-api/v1/payments/intents")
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
            throw unavailable(exception);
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
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    private static BareZenException unavailable(Throwable cause) {
        return new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                "支付服务暂时不可用", Map.of("service", "支付服务"), cause);
    }
}