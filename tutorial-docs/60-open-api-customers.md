# 第 60 步：开放客户与订阅查询接口

本步在开放 API 上增加真实业务端点：应用使用 API Key 查询自己租户下的客户与订阅。

## 1. 本步目标

1. 新增 `GET /open-api/v1/customers/{id}`。
2. 新增 `GET /open-api/v1/subscriptions?customerId=`。
3. 租户由网关根据 API Key 写入请求头，接口不信任客户端租户参数。
4. 跨租户查询返回 404，不泄露其他租户数据。
5. 网关新增两条显式路由并重写到订阅服务内部开放接口。
6. 实机验证正确 Key 可查、无 Key 返回 401。

## 2. 非目标

1. 不实现按邮箱查询客户的开放端点。
2. 不实现分页。
3. 不实现应用级权限点。
4. 不实现调用频率限制。

## 3. 接口

### 客户详情

    GET /open-api/v1/customers/{customerId}
    X-Api-Key: bz_live_...

响应为 `CustomerView`，只包含该租户客户。

### 客户订阅

    GET /open-api/v1/subscriptions?customerId=...
    X-Api-Key: bz_live_...

返回该客户订阅列表，按创建时间倒序。

## 4. 租户隔离

1. 网关校验 Key 后写入 `X-BareZen-Tenant-Id`。
2. 开放控制器读取该头，不接受客户端传入租户。
3. 查询客户后比较客户租户与请求头租户。
4. 不一致返回 404，避免暴露客户是否存在。

## 5. 网关路由

    /open-api/v1/customers/**     -> /internal-api/v1/open/customers/**
    /open-api/v1/subscriptions/** -> /internal-api/v1/open/subscriptions/**

两条路由都经过 API Key 过滤器，不依赖 JWT。

## 6. 新增或修改的文件

    backend/services/barezen-subscription-service/
    ├── src/main/java/.../web/OpenSubscriptionController.java
    └── src/test/java/.../SubscriptionApiTest.java

    backend/gateway/barezen-gateway/
    ├── src/main/resources/application.yml
    ├── src/main/resources/application-prod.yml
    └── src/test/java/.../GatewayRouteConfigurationTest.java

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-subscription-service,backend/gateway/barezen-gateway -am test

## 8. 预期输出

- 订阅模块 35 个测试通过，新增开放接口用例覆盖客户、订阅与跨租户 404。
- 网关 28 个测试通过，路由断言包含两条开放路由。
- 全量 `./mvnw verify` 为 BUILD SUCCESS。

## 9. 实机验证

    # 创建租户、应用与客户后
    curl "http://127.0.0.1:8080/open-api/v1/customers/$CUST" \
      -H "X-Api-Key: bz_live_..."
    # 返回该租户客户

    curl "http://127.0.0.1:8080/open-api/v1/subscriptions?customerId=$CUST" \
      -H "X-Api-Key: bz_live_..."
    # {"data":[],"error":null}

    curl "http://127.0.0.1:8080/open-api/v1/customers/$CUST"
    # 401

## 10. 安全要求

1. 开放 API 始终要求 API Key。
2. 租户 ID 只来自网关内部头。
3. 跨租户查询统一 404。
4. 响应不包含应用密钥或内部支付信息。
5. 路由只允许显式路径，不使用动态服务发现。

## 11. 已知限制

1. 不支持按邮箱查询开放端点。
2. 没有分页，订阅列表当前为全量。
3. 没有 Key 轮换、吊销与频率限制。
4. 开放 API 尚未覆盖用量、账单与权益。

## 12. 对应提交

    feat: 开放客户与订阅查询接口
    e3859cf
