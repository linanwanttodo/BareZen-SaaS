package com.barezen.saas.catalog.web;

import java.util.List;

/**
 * 产品详情聚合视图：产品、套餐以及每个套餐的价格。
 */
public record ProductDetailView(
        ProductView product,
        List<PlanDetailView> plans) {
}
