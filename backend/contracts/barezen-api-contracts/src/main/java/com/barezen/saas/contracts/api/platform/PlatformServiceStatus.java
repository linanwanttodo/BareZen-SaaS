package com.barezen.saas.contracts.api.platform;

/**
 * 平台服务状态。
 *
 * <p>只表达对外可见的三种状态，不暴露实例数量、流量或注册中心细节。</p>
 */
public enum PlatformServiceStatus {
    UP,
    DOWN,
    UNKNOWN
}
