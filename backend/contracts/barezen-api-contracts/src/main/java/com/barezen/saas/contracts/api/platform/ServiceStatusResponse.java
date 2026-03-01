package com.barezen.saas.contracts.api.platform;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 平台服务状态聚合响应。
 *
 * <p>只包含服务名、状态和检查时间，不包含注册中心实例 IP、端口、实例 ID 或元数据。</p>
 *
 * @param services  服务状态列表
 * @param checkedAt 本次聚合时间
 */
public record ServiceStatusResponse(List<ServiceStatusItem> services, Instant checkedAt) {

    public ServiceStatusResponse {
        Objects.requireNonNull(services, "services");
        Objects.requireNonNull(checkedAt, "checkedAt");
        services = List.copyOf(services);
    }
}
