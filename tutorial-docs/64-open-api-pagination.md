# 第 64 步：开放接口分页

本步为开放订阅、账单与权益列表增加分页：支持 `page` 与 `size`，
响应返回分页数据与总量、页码、页大小响应头。

## 1. 本步目标

1. 订阅列表支持 `page`、`size`。
2. 账单列表支持 `page`、`size`。
3. 权益列表支持 `page`、`size`。
4. 默认 `page=0`、`size=20`，`size` 最大 100。
5. 响应头返回 `X-Total-Count`、`X-Page`、`X-Page-Size`。
6. 保持原有统一响应结构 `data` 为当前页数组。
7. 补充分页响应头测试。

## 2. 非目标

1. 不实现游标分页。
2. 不实现排序参数。
3. 不实现管理端列表分页。
4. 不实现总数缓存。

## 3. 参数与响应

    GET /open-api/v1/subscriptions?customerId=...&page=0&size=20

响应头：

    X-Total-Count: 1
    X-Page: 0
    X-Page-Size: 20

响应体：

    {"data":[...],"error":null}

## 4. 新增或修改的文件

    backend/services/barezen-subscription-service/
    └── src/main/java/.../web/OpenSubscriptionController.java

    backend/services/barezen-billing-service/
    └── src/main/java/.../web/OpenBillingController.java

    backend/services/barezen-entitlement-service/
    └── src/main/java/.../web/OpenEntitlementController.java

    backend/services/barezen-subscription-service/
    └── src/test/java/.../SubscriptionApiTest.java

## 5. 处理流程

1. 校验租户与客户归属。
2. 查询全量列表。
3. 计算安全页码与页大小。
4. 截取子列表。
5. 写入分页响应头并返回统一响应体。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-subscription-service,backend/services/barezen-billing-service,backend/services/barezen-entitlement-service -am test

## 7. 预期输出

订阅模块 35 个测试通过，新增分页响应头断言；全量 `./mvnw verify`
为 BUILD SUCCESS。

## 8. 手工验证

    curl "http://127.0.0.1:8080/open-api/v1/subscriptions?customerId=...&page=0&size=1" \
      -H "X-Api-Key: ..." -D -
    # X-Total-Count: 1
    # X-Page: 0
    # X-Page-Size: 1

    page=1&size=1 -> data 为空，X-Page 为 1

## 9. 设计取舍

1. 保持 `data` 为数组，不破坏现有客户端。
2. 元数据放响应头，避免修改统一响应结构。
3. 服务端截取，数据库仍查询全量；数据量增大后应改为数据库分页。
4. 页大小上限 100，防止单次请求过大。

## 10. 已知限制

1. 没有数据库级分页，数据量大时内存与查询开销高。
2. 不支持排序。
3. 管理端列表仍未分页。
4. 没有总数缓存。

## 11. 对应提交

    feat: 开放接口分页
    733f8ba
