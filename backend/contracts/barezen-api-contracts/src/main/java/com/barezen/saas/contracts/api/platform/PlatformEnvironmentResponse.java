package com.barezen.saas.contracts.api.platform;

/**
 * 平台环境与入口地址。
 *
 * @param environment 环境标识，例如 dev
 * @param apiBase     API 基础地址
 * @param docsUrl     文档站地址
 */
public record PlatformEnvironmentResponse(String environment, String apiBase, String docsUrl) {

    public PlatformEnvironmentResponse {
        if (environment == null || environment.isBlank()) {
            throw new IllegalArgumentException("环境标识不能为空");
        }
        requireHttpUrl(apiBase, "apiBase");
        requireHttpUrl(docsUrl, "docsUrl");
    }

    private static void requireHttpUrl(String value, String field) {
        if (value == null || !(value.startsWith("http://") || value.startsWith("https://"))) {
            throw new IllegalArgumentException(field + " 必须是 http 或 https 地址");
        }
    }
}
