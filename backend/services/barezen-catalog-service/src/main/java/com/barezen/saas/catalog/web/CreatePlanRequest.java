package com.barezen.saas.catalog.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 内部创建套餐请求。
 */
public record CreatePlanRequest(
        @NotBlank(message = "code 不能为空")
        @Size(max = 50, message = "code 长度不能超过50个字符")
        String code,

        @NotBlank(message = "名称不能为空")
        @Size(max = 100, message = "名称长度不能超过100个字符")
        String name,

        @NotBlank(message = "计费周期不能为空")
        String billingInterval,

        @NotNull(message = "计费周期数量不能为空")
        Integer intervalCount) {
}
