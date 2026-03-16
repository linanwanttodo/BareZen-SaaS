package com.barezen.saas.entitlement.web;

import java.util.UUID;

/**
 * 内部权益检查请求。
 */
public record CheckEntitlementRequest(UUID customerId, String featureCode) {
}