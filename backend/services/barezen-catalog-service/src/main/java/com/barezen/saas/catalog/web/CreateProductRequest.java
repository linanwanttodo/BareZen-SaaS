package com.barezen.saas.catalog.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 内部创建产品请求。
 */
public record CreateProductRequest(
        @NotBlank(message = "code 不能为空")
        @Size(max = 50, message = "code 长度不能超过50个字符")
        String code,

        @NotBlank(message = "名称不能为空")
        @Size(max = 100, message = "名称长度不能超过100个字符")
        String name,

        @Size(max = 500, message = "描述长度不能超过500个字符")
        String description) {
}
