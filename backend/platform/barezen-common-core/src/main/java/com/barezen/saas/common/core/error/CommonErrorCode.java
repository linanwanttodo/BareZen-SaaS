package com.barezen.saas.common.core.error;

/**
 * 跨模块通用的基础错误码。
 *
 * <p>业务模块应定义自己的错误码，不要把所有业务语义都塞进这里。</p>
 */
public enum CommonErrorCode implements ErrorCode {

    INVALID_ARGUMENT("COMMON_INVALID_ARGUMENT", "请求参数不合法"),
    METHOD_NOT_ALLOWED("COMMON_METHOD_NOT_ALLOWED", "请求方法不被支持"),
    UNSUPPORTED_MEDIA_TYPE("COMMON_UNSUPPORTED_MEDIA_TYPE", "请求内容类型不被支持"),
    NOT_FOUND("COMMON_NOT_FOUND", "资源不存在"),
    CONFLICT("COMMON_CONFLICT", "资源状态冲突"),
    UNAUTHORIZED("COMMON_UNAUTHORIZED", "未认证或认证已失效"),
    FORBIDDEN("COMMON_FORBIDDEN", "没有访问权限"),
    INTERNAL_ERROR("COMMON_INTERNAL_ERROR", "服务器内部错误"),
    SERVICE_UNAVAILABLE("COMMON_SERVICE_UNAVAILABLE", "依赖服务暂时不可用");

    private final String code;
    private final String defaultMessage;

    CommonErrorCode(String code, String defaultMessage) {
        this.code = code;
        this.defaultMessage = defaultMessage;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String defaultMessage() {
        return defaultMessage;
    }
}
