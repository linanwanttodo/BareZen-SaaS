package com.barezen.saas.common.web.api;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 统一错误结构。
 *
 * <p>消息与详情会直接返回给客户端，不得包含 SQL、堆栈、内部主机名、内部路径或敏感数据。
 * {@code details} 只用于安全的字段级校验信息。</p>
 *
 * @param code      稳定错误码
 * @param message   面向客户端的安全文案
 * @param traceId   请求关联 ID，未接入 Trace 时可以为 null
 * @param timestamp 错误产生时间
 * @param details   字段级详情，不允许为 null
 */
public record ApiError(
        String code,
        String message,
        String traceId,
        Instant timestamp,
        Map<String, String> details) {

    public ApiError {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("错误码不能为空");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("错误消息不能为空");
        }
        if (timestamp == null) {
            throw new IllegalArgumentException("错误时间不能为空");
        }
        details = Collections.unmodifiableMap(new LinkedHashMap<>(
                details == null ? Map.of() : details));
    }
}
