package com.barezen.saas.entitlement.web;

/**
 * 内部绑定套餐功能请求。
 */
public record CreatePlanFeatureRequest(String featureCode, Long limitValue) {
}