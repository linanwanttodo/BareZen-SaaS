package com.barezen.saas.subscription.client;

import com.barezen.saas.common.web.MdcKeys;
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
                .requestInterceptor((request, body, execution) -> {
                    // 透传当前请求的 trace 上下文，跨服务链路保持连续
                    String traceId = org.slf4j.MDC.get(MdcKeys.TRACE_ID);
                    String spanId = org.slf4j.MDC.get(MdcKeys.SPAN_ID);
                    if (traceId != null && spanId != null) {
                        request.getHeaders().set("traceparent",
                                "00-" + traceId + "-" + spanId + "-01");
                    }
                    String requestId = org.slf4j.MDC.get(MdcKeys.REQUEST_ID);
                    if (requestId != null) {
                        request.getHeaders().set("X-Request-Id", requestId);
                    }
                    return execution.execute(request, body);
                });
        if (internalToken != null && !internalToken.isBlank()) {
            builder.defaultHeader(PermissionInterceptor.INTERNAL_TOKEN_HEADER,
                    internalToken.trim());
        }
        return builder.build();
    }
}