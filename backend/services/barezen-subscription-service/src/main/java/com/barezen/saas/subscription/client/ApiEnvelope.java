package com.barezen.saas.subscription.client;

/**
 * 统一响应包装的本地镜像。
 *
 * <p>订阅服务不依赖其他服务的模块，只按公开 JSON 契约解析所需字段。</p>
 */
record ApiEnvelope<T>(T data, Object error) {
}