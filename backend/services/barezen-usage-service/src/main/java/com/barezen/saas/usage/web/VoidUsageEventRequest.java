package com.barezen.saas.usage.web;

/**
 * 作废用量事件请求。原因可为空，最长 200 个字符。
 */
public record VoidUsageEventRequest(String reason) {
}
