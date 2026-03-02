package com.barezen.saas.gateway.trace;

import com.barezen.saas.common.security.trace.TraceIds;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 网关 Trace 边界过滤器。
 *
 * <p>网关是外部请求边界：默认不信任客户端传入的 traceparent，
 * 每个请求生成新 trace。只有显式配置可信代理时才继续上游 trace。
 * 为客户端返回 X-Request-Id，内部调用传播 W3C traceparent。</p>
 */
@Component
public class GatewayTraceFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(GatewayTraceFilter.class);

    private static final String TRACE_PARENT = "traceparent";
    private static final String REQUEST_ID_HEADER = "X-Request-Id";
    static final Pattern TRACE_PARENT_FORMAT = Pattern.compile("^00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}$");

    private final boolean trustIncomingTraceParent;

    public GatewayTraceFilter(
            @org.springframework.beans.factory.annotation.Value(
                    "${barezen.security.trust-incoming-trace-parent:false}") boolean trustIncomingTraceParent) {
        this.trustIncomingTraceParent = trustIncomingTraceParent;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String traceId;
        String spanId = TraceIds.newSpanId();
        HttpHeaders headers = exchange.getRequest().getHeaders();
        String upstream = headers.getFirst(TRACE_PARENT);

        if (trustIncomingTraceParent && upstream != null && TRACE_PARENT_FORMAT.matcher(upstream).matches()) {
            traceId = upstream.substring(3, 35);
        } else {
            // 外部请求边界：始终生成新 trace，不信任客户端传入值
            traceId = TraceIds.newTraceId();
        }

        String requestId = TraceIds.newRequestId();
        String traceParent = "00-" + traceId + "-" + spanId + "-01";

        ServerWebExchange mutated = exchange.mutate()
                .request(builder -> builder.headers(httpHeaders -> {
                    httpHeaders.set(TRACE_PARENT, traceParent);
                    httpHeaders.set(REQUEST_ID_HEADER, requestId);
                }))
                .build();

        mutated.getResponse().beforeCommit(() -> {
            mutated.getResponse().getHeaders().set(TRACE_PARENT, traceParent);
            mutated.getResponse().getHeaders().set(REQUEST_ID_HEADER, requestId);
            return Mono.empty();
        });

        log.debug("网关接收请求: method={}, path={}, requestId={}",
                exchange.getRequest().getMethod(),
                exchange.getRequest().getPath().value(),
                requestId);

        return chain.filter(mutated);
    }

    @Override
    public int getOrder() {
        // 优先于路由和业务过滤器执行
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
