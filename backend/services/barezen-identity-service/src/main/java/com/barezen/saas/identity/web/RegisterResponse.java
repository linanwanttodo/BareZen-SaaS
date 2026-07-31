package com.barezen.saas.identity.web;

/**
 * 注册结果。文案固定，不透露邮箱是否已存在。
 */
public record RegisterResponse(String message) {
}