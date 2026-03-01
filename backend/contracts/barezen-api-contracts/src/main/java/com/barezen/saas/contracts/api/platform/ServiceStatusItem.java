package com.barezen.saas.contracts.api.platform;

import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 单个服务的状态。
 *
 * @param name      服务名，例如 barezen-identity-service
 * @param status    服务状态
 * @param checkedAt 检查时间
 */
public record ServiceStatusItem(String name, PlatformServiceStatus status, Instant checkedAt) {

    private static final Pattern SERVICE_NAME = Pattern.compile("^barezen-[a-z0-9-]+$");

    public ServiceStatusItem {
        if (name == null || !SERVICE_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("服务名不合法");
        }
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(checkedAt, "checkedAt");
    }
}
