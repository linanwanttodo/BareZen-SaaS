package com.barezen.saas.billing.client;

import java.util.Optional;
import java.util.UUID;

/**
 * 目录服务查询。
 *
 * <p>账单服务只在生成周期性账单时读取套餐名称与价格，
 * 价格与币种以目录为准，不接受调用方传入。</p>
 */
public interface CatalogClient {

    Optional<CatalogCheckoutDetail> findCheckoutDetail(UUID tenantId, UUID planId, UUID priceId);
}