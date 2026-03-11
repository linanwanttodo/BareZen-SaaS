package com.barezen.saas.catalog.web;

import java.util.List;

/**
 * 套餐及其价格聚合视图。
 */
public record PlanDetailView(
        PlanView plan,
        List<PriceView> prices) {
}
