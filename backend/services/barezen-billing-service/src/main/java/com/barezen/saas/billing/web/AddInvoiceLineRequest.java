package com.barezen.saas.billing.web;

/**
 * 内部添加账单明细请求。
 */
public record AddInvoiceLineRequest(
        String description,
        Integer quantity,
        Long unitAmount) {
}