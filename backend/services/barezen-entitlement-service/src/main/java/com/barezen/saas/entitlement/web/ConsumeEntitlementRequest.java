package com.barezen.saas.entitlement.web;

import java.util.UUID;

/**
 * 内部扣减配额请求。
 *
 * <p>subscriptionId 可选：传入时只扣减该订阅授予的权益；不传时按最早到期优先选择。</p>
 */
public record ConsumeEntitlementRequest(UUID customerId, String featureCode, Long amount,
                                        UUID subscriptionId) {
}