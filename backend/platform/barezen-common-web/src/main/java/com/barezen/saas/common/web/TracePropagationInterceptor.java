package com.barezen.saas.common.web;

import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * 出站调用透传 trace 上下文。
 *
 * <p>服务间调用把当前 MDC 的 traceId/spanId 写成 W3C traceparent，
 * 并透传 X-Request-Id；被调用服务开启 trust-incoming 后链路保持连续。</p>
 */
public class TracePropagationInterceptor implements ClientHttpRequestInterceptor {

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        String traceId = MDC.get(MdcKeys.TRACE_ID);
        String spanId = MDC.get(MdcKeys.SPAN_ID);
        if (traceId != null && spanId != null) {
            request.getHeaders().set("traceparent",
                    "00-" + traceId + "-" + spanId + "-01");
        }
        String requestId = MDC.get(MdcKeys.REQUEST_ID);
        if (requestId != null) {
            request.getHeaders().set("X-Request-Id", requestId);
        }
        return execution.execute(request, body);
    }
}
