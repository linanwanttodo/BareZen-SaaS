package com.barezen.saas.common.core.error;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 业务异常。
 *
 * <p>携带稳定的错误码和安全的字段级详情。异常消息会进入客户端响应，
 * 因此不得包含 SQL、堆栈、内部主机名或敏感数据。</p>
 */
public class BareZenException extends RuntimeException {

    private final ErrorCode errorCode;
    private final Map<String, String> details;

    public BareZenException(ErrorCode errorCode) {
        this(errorCode, Objects.requireNonNull(errorCode, "errorCode").defaultMessage());
    }

    public BareZenException(ErrorCode errorCode, String message) {
        this(errorCode, message, Map.of());
    }

    public BareZenException(ErrorCode errorCode, String message, Map<String, String> details) {
        this(errorCode, message, details, null);
    }

    public BareZenException(ErrorCode errorCode, String message, Map<String, String> details, Throwable cause) {
        super(requireMessage(message), cause);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
        this.details = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(details, "details")));
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public Map<String, String> details() {
        return details;
    }

    private static String requireMessage(String message) {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("异常消息不能为空");
        }
        return message;
    }
}
