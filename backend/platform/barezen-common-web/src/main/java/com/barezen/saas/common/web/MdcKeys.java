package com.barezen.saas.common.web;

/**
 * 结构化日志与响应使用的 MDC 键。
 *
 * <p>值由第 04 步的 Trace 过滤器写入，错误响应从这里读取请求关联 ID。</p>
 */
public final class MdcKeys {

    public static final String TRACE_ID = "traceId";
    public static final String SPAN_ID = "spanId";
    public static final String REQUEST_ID = "requestId";

    private MdcKeys() {
    }
}
