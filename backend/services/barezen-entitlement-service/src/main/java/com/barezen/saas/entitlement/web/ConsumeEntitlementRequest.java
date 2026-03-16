package com.barezen.saas.entitlement.web;

import java.util.UUID;

/**
 * 内部扣减配额请求。
 */
public record ConsumeEntitlementRequest(UUID customerId, String featureCode, Long amount) {
}