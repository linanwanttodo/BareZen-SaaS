package com.barezen.saas.billing.client;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import com.barezen.saas.common.web.security.PermissionInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 目录服务客户端配置。
 */
@Configuration
public class CatalogClientConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    public CatalogClient catalogClient(
            @Value("${barezen.clients.catalog.base-url:http://127.0.0.1:8083}") String baseUrl,
            @Value("${barezen.security.internal-token:}") String internalToken) {
        return new RestCatalogClient(baseUrl, internalToken);
    }

    /**
     * 内部响应只取 data 字段。
     */
    record CatalogEnvelope(CatalogCheckoutDetail data) {
    }

    static final class RestCatalogClient implements CatalogClient {

        private static final Logger log = LoggerFactory.getLogger(RestCatalogClient.class);

        private final RestClient restClient;

        RestCatalogClient(String baseUrl, String internalToken) {
            SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
            requestFactory.setConnectTimeout(CONNECT_TIMEOUT);
            requestFactory.setReadTimeout(READ_TIMEOUT);
            RestClient.Builder builder = RestClient.builder()
                .requestInterceptor(
                        new com.barezen.saas.common.web.TracePropagationInterceptor())
                    .baseUrl(baseUrl)
                    .requestFactory(requestFactory);
            if (internalToken != null && !internalToken.isBlank()) {
                builder.defaultHeader(PermissionInterceptor.INTERNAL_TOKEN_HEADER,
                        internalToken.trim());
            }
            this.restClient = builder.build();
        }

        @Override
        public Optional<CatalogCheckoutDetail> findCheckoutDetail(UUID tenantId, UUID planId,
                                                                  UUID priceId) {
            try {
                CatalogEnvelope response = restClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/internal-api/v1/catalog/checkout-detail")
                                .queryParam("tenantId", tenantId)
                                .queryParam("planId", planId)
                                .queryParam("priceId", priceId)
                                .build())
                        .retrieve()
                        .body(CatalogEnvelope.class);
                return Optional.ofNullable(response).map(CatalogEnvelope::data);
            } catch (RestClientException exception) {
                log.warn("读取目录结账数据失败: planId={}, priceId={}", planId, priceId);
                return Optional.empty();
            }
        }
    }
}