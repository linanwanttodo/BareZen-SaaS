package com.barezen.saas.common.core.error;

/**
 * 错误码契约。
 *
 * <p>各业务模块实现该接口定义自己的错误码，公共 Web 模块只依赖这一抽象，
 * 不感知具体业务错误码。</p>
 */
public interface ErrorCode {

    /**
     * 稳定错误码，供客户端判断错误类型。
     */
    String code();

    /**
     * 默认展示文案，不得包含 SQL、堆栈、内部路径等敏感信息。
     */
    String defaultMessage();
}
