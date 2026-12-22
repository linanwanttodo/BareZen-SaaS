package com.barezen.saas.tenant.client;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.security.PermissionInterceptor;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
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
 * Identity 用户查询客户端。
 *
 * <p>连接超时 2 秒、读取超时 5 秒；依赖服务故障时抛 503，避免把不存在的用户写进租户。</p>
 */
@Configuration
public class IdentityUserClientConfiguration {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    public IdentityUserClient identityUserClient(
            @Value("${barezen.clients.identity.base-url:http://127.0.0.1:8081}")
            String baseUrl,
            @Value("${barezen.security.internal-token:}") String internalToken) {
        return new RestIdentityUserClient(baseUrl, internalToken);
    }

    /**
     * 内部响应只取 data 字段。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record UserEnvelope(UserView data) {
    }

    /**
     * 用户视图只用到 id 与状态。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record UserView(UUID id, String status) {
    }

    static final class RestIdentityUserClient implements IdentityUserClient {

        private static final Logger log = LoggerFactory.getLogger(RestIdentityUserClient.class);

        private final RestClient restClient;

        RestIdentityUserClient(String baseUrl, String internalToken) {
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
        public boolean exists(UUID userId) {
            try {
                UserEnvelope response = restClient.get()
                        .uri("/internal-api/v1/identity/users/{id}", userId)
                        .retrieve()
                        .body(UserEnvelope.class);
                return response != null && response.data() != null;
            } catch (HttpClientErrorException.NotFound exception) {
                return false;
            } catch (RestClientException exception) {
                log.warn("读取用户信息失败: userId={}", userId);
                throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                        "身份服务暂时不可用", Map.of("service", "身份服务"), exception);
            }
        }
    }
}
