package com.barezen.saas.notification.client;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.security.PermissionInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 订阅服务客户查询客户端。
 */
@Configuration
public class CustomerClientConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    public CustomerClient customerClient(
            @Value("${barezen.clients.subscription.base-url:http://127.0.0.1:8084}")
            String baseUrl,
            @Value("${barezen.security.internal-token:}") String internalToken) {
        return new RestCustomerClient(baseUrl, internalToken);
    }

    /**
     * 内部响应只取 data 字段。
     */
    record CustomerEnvelope(CustomerContact data) {
    }

    static final class RestCustomerClient implements CustomerClient {

        private static final Logger log = LoggerFactory.getLogger(RestCustomerClient.class);

        private final RestClient restClient;

        RestCustomerClient(String baseUrl, String internalToken) {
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
        public Optional<CustomerContact> findCustomer(UUID customerId) {
            try {
                CustomerEnvelope response = restClient.get()
                        .uri("/internal-api/v1/subscriptions/customers/{id}", customerId)
                        .retrieve()
                        .body(CustomerEnvelope.class);
                return Optional.ofNullable(response).map(CustomerEnvelope::data);
            } catch (HttpClientErrorException.NotFound exception) {
                return Optional.empty();
            } catch (RestClientException exception) {
                log.warn("读取客户联系方式失败: customerId={}", customerId);
                throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                        "订阅服务暂时不可用", Map.of("service", "订阅服务"), exception);
            }
        }
    }
}