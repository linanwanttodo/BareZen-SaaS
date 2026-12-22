package com.barezen.saas.subscription.client;

import com.barezen.saas.common.web.TracePropagationInterceptor;
import com.barezen.saas.common.web.security.PermissionInterceptor;
import java.time.Duration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 内部依赖客户端的 RestClient 构建。
 *
 * <p>连接超时 2 秒、读取超时 5 秒，避免依赖故障拖垮结账请求。</p>
 */
final class RestClientFactory {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    private RestClientFactory() {
    }

    static RestClient create(String baseUrl, String internalToken) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("依赖服务地址未配置");
        }
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .requestInterceptor(new TracePropagationInterceptor());
        if (internalToken != null && !internalToken.isBlank()) {
            builder.defaultHeader(PermissionInterceptor.INTERNAL_TOKEN_HEADER,
                    internalToken.trim());
        }
        return builder.build();
    }
}