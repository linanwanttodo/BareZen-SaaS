package com.barezen.saas.common.web.api;

/**
 * JSON API 统一响应结构。
 *
 * <p>成功时 {@code error} 为 null，失败时 {@code data} 为 null。文件流、重定向和
 * Webhook 原始请求不使用该包装。</p>
 *
 * @param data  成功数据
 * @param error 错误信息
 * @param <T>   数据类型
 */
public record ApiResponse<T>(T data, ApiError error) {

    /**
     * 成功响应。
     */
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(data, null);
    }

    /**
     * 无数据的成功响应。
     */
    public static ApiResponse<Void> ok() {
        return new ApiResponse<>(null, null);
    }

    /**
     * 失败响应。
     */
    public static ApiResponse<Void> failure(ApiError error) {
        if (error == null) {
            throw new IllegalArgumentException("失败响应必须包含错误信息");
        }
        return new ApiResponse<>(null, error);
    }
}
