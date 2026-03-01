package com.barezen.saas.common.security.trace;

import com.barezen.saas.common.web.MdcKeys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 服务端 Trace 上下文过滤器。
 *
 * <p>遵循 W3C Trace Context：入口默认不信任客户端传入的 traceparent，
 * 每个请求生成新 trace；上游是可信内部服务时才继续其 trace。
 * 日志与错误响应通过 MDC 获取 traceId 和 spanId。</p>
 */
public class TraceContextFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(TraceContextFilter.class);

    private static final String TRACE_PARENT = "traceparent";
    private static final String TRACE_STATE = "tracestate";
    private static final String REQUEST_ID_HEADER = "X-Request-Id";
    static final Pattern TRACE_PARENT_FORMAT = Pattern.compile("^00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}$");

    private final boolean trustIncomingTraceParent;

    public TraceContextFilter(boolean trustIncomingTraceParent) {
        this.trustIncomingTraceParent = trustIncomingTraceParent;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String traceId;
        String spanId = TraceIds.newSpanId();
        String upstream = request.getHeader(TRACE_PARENT);
        if (trustIncomingTraceParent && upstream != null && TRACE_PARENT_FORMAT.matcher(upstream).matches()) {
            // 可信内部调用：继续上游 trace，保证跨服务链路连续
            traceId = upstream.substring(3, 35);
        } else {
            traceId = TraceIds.newTraceId();
        }

        String requestId = TraceIds.newRequestId();
        MDC.put(MdcKeys.TRACE_ID, traceId);
        MDC.put(MdcKeys.SPAN_ID, spanId);
        MDC.put(MdcKeys.REQUEST_ID, requestId);

        String traceParent = "00-" + traceId + "-" + spanId + "-01";
        response.setHeader(TRACE_PARENT, traceParent);
        response.setHeader(REQUEST_ID_HEADER, requestId);

        try {
            if (trustIncomingTraceParent && upstream != null && upstream.equals(traceParent)) {
                // 上游与生成的 traceParent 相同属于异常巧合，记录但不中断
                log.debug("上游 traceparent 与新生成值一致");
            }
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(MdcKeys.TRACE_ID);
            MDC.remove(MdcKeys.SPAN_ID);
            MDC.remove(MdcKeys.REQUEST_ID);
        }
    }

    /**
     * 出站调用时构造的 traceparent，用于服务间传播。
     */
    static String currentTraceParent() {
        String traceId = MDC.get(MdcKeys.TRACE_ID);
        String spanId = MDC.get(MdcKeys.SPAN_ID);
        if (traceId == null || spanId == null) {
            return null;
        }
        return "00-" + traceId + "-" + spanId + "-01";
    }
}
