package com.barezen.saas.entitlement.web;

/**
 * 内部创建功能项请求。
 */
public record CreateFeatureRequest(String code, String name, String type) {
}