package com.barezen.saas.gateway.security;

import reactor.core.publisher.Mono;

/**
 * 限流计数存储。
 *
 * <p>返回 true 表示本次请求未超过配额；存储失败时实现应按放行处理。</p>
 */
public interface RateLimitStore {

    /**
     * 在指定时间窗口内为桶计数一次，超过 limit 时拒绝。
     */
    Mono<Boolean> tryAcquire(String bucket, int limit, long windowMillis);
}
