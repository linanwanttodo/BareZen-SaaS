package com.barezen.saas.contracts.event;

/**
 * 事件契约不合法。
 *
 * <p>属于不可重试错误：参数非法或契约不兼容的消息不应占用重试次数。</p>
 */
public class EventContractException extends IllegalArgumentException {

    public EventContractException(String message) {
        super(message);
    }
}
