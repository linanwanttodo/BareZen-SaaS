package com.barezen.saas.catalog.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 内部创建价格请求。金额单位为分。
 */
public record CreatePriceRequest(
        @NotBlank(message = "货币不能为空")
        String currency,

        @NotNull(message = "金额不能为空")
        Long unitAmount,

        @NotBlank(message = "价格类型不能为空")
        String type) {
}
