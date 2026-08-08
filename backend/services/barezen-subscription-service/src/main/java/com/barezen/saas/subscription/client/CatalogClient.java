package com.barezen.saas.subscription.client;

import java.util.Optional;
import java.util.UUID;

/**
 * Catalog 内部接口客户端。
 */
public interface CatalogClient {

    /**
     * 查询结账展示数据。目录不可用或返回非成功响应时抛出 503 业务异常。
     */
    CatalogCheckoutDetail findCheckoutDetail(UUID tenantId, UUID planId, UUID priceId);
}