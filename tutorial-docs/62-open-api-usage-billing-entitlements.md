# 第 62 步：开放用量、账单与权益查询

本步把开放 API 扩展到用量聚合、账单与权益三类只读查询，
全部按 API Key 对应的租户隔离。

## 1. 本步目标

1. 新增 `GET /open-api/v1/usage/aggregate`。
2. 新增 `GET /open-api/v1/invoices?customerId=`。
3. 新增 `GET /open-api/v1/entitlements?customerId=`。
4. 租户 ID 只来自网关写入的 `X-BareZen-Tenant-Id`。
5. 计量项、账单与权益必须属于当前租户，否则返回 404 或空列表。
6. 网关新增三条显式路由。
7. 无 Key 与错误 Key 返回 401。

## 2. 非目标

1. 不实现写入类开放接口。
2. 不实现分页。
3. 不实现调用频率限制。
4. 不实现按应用维度的权限点。

## 3. 接口

### 用量聚合

    GET /open-api/v1/usage/aggregate
        ?meterId=...&customerId=...&from=2026-11-01T00:00:00Z&to=2026-12-01T00:00:00Z
    X-Api-Key: bz_live_...

响应：

    {"data":{"total":0,"eventCount":0},"error":null}

计量项不属于当前租户时返回 404。

客户在当前租户下没有任何用量记录时同样返回 `{"total":0,"eventCount":0}`，
不返回 404：聚合查询按当前租户的计量项过滤，外来客户只能得到 0，不存在跨租户泄露。
（第 101 步恢复该语义，见 tutorial-docs/101-launch-audit-medium-fixes.md。）

### 账单

    GET /open-api/v1/invoices?customerId=...
    X-Api-Key: bz_live_...

返回该客户在当前租户下的账单，按创建时间倒序。

### 权益

    GET /open-api/v1/entitlements?customerId=...
    X-Api-Key: bz_live_...

返回该客户在当前租户下的权益，按周期起点倒序。

## 4. 新增或修改的文件

    backend/services/barezen-usage-service/
    └── src/main/java/.../web/OpenUsageController.java

    backend/services/barezen-billing-service/
    ├── src/main/java/.../web/OpenBillingController.java
    └── src/main/java/.../service/BillingService.java

    backend/services/barezen-entitlement-service/
    ├── src/main/java/.../web/OpenEntitlementController.java
    └── src/main/java/.../service/EntitlementService.java

    backend/gateway/barezen-gateway/
    ├── src/main/resources/application.yml
    ├── src/main/resources/application-prod.yml
    └── src/test/java/.../GatewayRouteConfigurationTest.java

## 5. 租户隔离

1. 网关校验 Key 后写入租户头。
2. 用量接口先查计量项，再比较计量项租户。
3. 账单与权益先按客户查询，再按租户过滤。
4. 不匹配时账单与权益返回空列表，用量返回 404，避免泄露存在性。

## 6. 网关路由

    /open-api/v1/usage/**        -> /internal-api/v1/open/usage/**
    /open-api/v1/invoices        -> /internal-api/v1/open/billing/invoices
    /open-api/v1/entitlements/** -> /internal-api/v1/open/entitlements/**

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-usage-service,backend/services/barezen-billing-service,backend/services/barezen-entitlement-service,backend/gateway/barezen-gateway -am test

## 8. 预期输出

用量、账单、权益与网关模块测试全部通过；全量 `./mvnw verify` 为 BUILD SUCCESS。

## 9. 实机验证

    # 用量
    {"data":{"total":0,"eventCount":0},"error":null}

    # 账单
    {"data":[],"error":null}

    # 权益
    {"data":[],"error":null}

    # 无 Key
    401

## 10. 安全要求

1. 开放接口全部只读。
2. 租户头只来自网关。
3. 跨租户查询不泄露对象是否存在。
4. 响应不包含支付渠道、密钥或内部配置。

## 11. 已知限制

1. 开放接口没有分页。
2. 没有调用频率限制。
3. 用量仅支持聚合，不提供事件明细。
4. 账单与权益只按客户查询，不支持按时间筛选。

## 12. 对应提交

    feat: 开放用量账单权益查询
    d4d0bba
