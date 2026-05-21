package com.barezen.saas.subscription.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 内部更新客户请求。名称为必填，外部引用为空表示清空，状态缺省保持原值。
 */
public record UpdateCustomerRequest(
        @NotBlank(message = "名称不能为空")
        @Size(max = 100, message = "名称长度不能超过100个字符")
        String name,

        @Size(max = 100, message = "外部引用长度不能超过100个字符")
        String externalRef,

        String status) {
}
