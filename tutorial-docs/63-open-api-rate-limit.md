# 第 63 步：开放 API 调用限流

本步为开放 API Key 增加滑动窗口限流：同一应用每分钟超过上限返回 429，
并带 `Retry-After`，避免单个应用压垮网关与后端服务。

## 1. 本步目标

1. 网关按应用 ID 统计最近 60 秒请求数。
2. 默认每个应用每分钟 120 次，可通过环境变量调整。
3. 超过上限返回 429、统一错误结构与 `Retry-After: 60`。
4. 限额为 0 时关闭限流，便于本地调试。
5. 限流只作用于 `/open-api/**`，不影响管理端 JWT 接口。
6. 补充限流单元测试。

## 2. 非目标

1. 不实现分布式限流，当前为单实例内存实现。
2. 不实现按接口维度配额。
3. 不实现租户级总配额。
4. 不实现令牌桶与突发流量配置。

## 3. 算法

固定 60 秒滑动窗口：

1. 每个应用维护一个时间戳队列。
2. 请求到来时移除 60 秒前的时间戳。
3. 队列长度达到上限则拒绝。
4. 否则记录当前时间。

单应用最多保存 120 个时间戳，内存占用可控。

## 4. 配置

    barezen:
      gateway:
        rate-limit:
          per-minute: ${BAREZEN_OPEN_API_RATE_LIMIT:120}

0 表示关闭限流。

## 5. 新增或修改的文件

    backend/gateway/barezen-gateway/
    ├── src/main/java/.../security/ApiKeyRateLimiter.java
    ├── src/main/java/.../security/GatewayAuthFilter.java
    ├── src/main/resources/application.yml
    └── src/test/java/.../security/ApiKeyRateLimiterTest.java

## 6. 处理流程

1. 开放 API 请求先校验 API Key。
2. 校验通过后按应用 ID 调用限流器。
3. 限流器拒绝时直接返回 429，不再转发。
4. 允许时写入租户与应用头并转发。
5. 管理端接口不经过该限流器。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/gateway/barezen-gateway -am test

## 8. 预期输出

网关 30 个测试通过；全量 `./mvnw verify` 为 BUILD SUCCESS。

新增 `ApiKeyRateLimiterTest` 2 个用例：

- 同一应用第二次请求被拒绝，其他应用不受影响。
- 限额为 0 时全部放行。

## 9. 手工验证

    BAREZEN_OPEN_API_RATE_LIMIT=2 ...
    # 连续三次调用 /open-api/v1/me
    # 前两次 200，第三次 429，响应头 Retry-After: 60

## 10. 设计取舍

1. 限流放在网关，所有开放路由统一生效。
2. 按应用而不是按 Key，轮换 Key 不重置额度。
3. 返回统一错误结构，客户端可按 code 处理。
4. 内存实现简单，多实例部署需要替换为 Redis 计数。

## 11. 已知限制

1. 多实例网关各自计数，实际额度会放大。
2. 没有按接口或租户的细粒度配额。
3. 没有限流指标与告警。
4. 没有白名单与配额管理界面。

## 12. 对应提交

    feat: 开放 API 调用限流
    6cf8ecd
