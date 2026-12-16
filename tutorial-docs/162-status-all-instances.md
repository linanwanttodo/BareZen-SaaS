# 第 162 步：服务状态聚合覆盖全部实例

上线审计 P2（M-3/L-1）：状态聚合只探测每个服务的第一个实例，多实例部署时
其余实例故障不可见。

## 1. 修复

1. `ServiceDiscoveryAddresses` 新增 `addressesOf`：返回全部实例的管理地址，
   注册中心不可用时退回容器服务名；
2. `ServiceStatusProbe.probe` 并行检查全部实例：任一实例失败即标记 DOWN，
   全部健康才 UP；
3. 保留 `addressOf`（取首个）供其他调用方使用。

## 2. 验证

gateway 测试全绿（固定地址桩同时实现两个方法，UP/DOWN/UNKNOWN 映射不变）。

## 3. 文件

    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/status/ServiceDiscoveryAddresses.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/status/ServiceStatusProbe.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/status/ServiceStatusProbeTest.java

## 4. 对应提交

- fix: 服务状态聚合覆盖全部实例
- docs: 补充状态聚合实例教程
