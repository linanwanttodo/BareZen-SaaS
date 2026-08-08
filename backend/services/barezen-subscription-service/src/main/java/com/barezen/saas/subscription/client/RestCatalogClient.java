package com.barezen.saas.subscription.client;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 基于 RestClient 的 Catalog 客户端。
 */
@Component
public class RestCatalogClient implements CatalogClient {

    private static final ParameterizedTypeReference<ApiEnvelope<CatalogCheckoutDetail>> DETAIL_TYPE =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient restClient;

    public RestCatalogClient(CheckoutClientProperties properties) {
        this.restClient = RestClientFactory.create(properties.getCatalog().getBaseUrl(), properties.getInternalToken());
    }

    @Override
    public CatalogCheckoutDetail findCheckoutDetail(UUID tenantId, UUID planId, UUID priceId) {
        try {
            ApiEnvelope<CatalogCheckoutDetail> envelope = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/internal-api/v1/catalog/checkout-detail")
                            .queryParam("tenantId", tenantId)
                            .queryParam("planId", planId)
                            .queryParam("priceId", priceId)
                            .build())
                    .retrieve()
                    .body(DETAIL_TYPE);
            if (envelope == null || envelope.data() == null) {
                throw unavailable(null);
            }
            return envelope.data();
        } catch (HttpClientErrorException.NotFound exception) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "套餐或价格不存在", Map.of("planId", "套餐或价格不存在"));
        } catch (HttpClientErrorException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "目录请求不合法", Map.of("request", "目录服务拒绝了请求"));
        } catch (RestClientException exception) {
            throw unavailable(exception);
        }
    }

    private static BareZenException unavailable(Throwable cause) {
        return new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                "目录服务暂时不可用", Map.of("service", "目录服务"), cause);
    }
}