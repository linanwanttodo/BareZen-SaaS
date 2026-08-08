package com.barezen.saas.contracts.api.platform;

import java.util.UUID;

/**
 * 平台保留租户标识。
 *
 * <p>平台自身使用的产品、套餐与价格挂在该租户下；第三方租户拥有自己的目录，
 * 两者数据隔离但共用同一套表与接口。</p>
 */
public final class PlatformTenant {

    /** 平台保留租户 ID。 */
    public static final UUID PLATFORM_TENANT_ID =
            UUID.fromString("00000000-0000-0000-0000-0000000000f1");

    private PlatformTenant() {
    }
}