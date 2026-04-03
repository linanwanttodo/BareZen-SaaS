# 第 32 步：Webhook 端点与投递

本步实现 Webhook 服务的端点注册、签名投递、失败重试与停用。

## 1. 本步目标

1. webhook_db 建立 webhook_endpoints 与 webhook_deliveries。
2. 端点按租户隔离，secret 只返回掩码。
3. 投递使用 HMAC 签名与 5 秒超时；失败记录次数与下次重试时间。
4. 重试最多 5 次，退避 1/2/4/8/16 秒；停用端点后拒绝投递。

## 2. 非目标

1. 不实现后台定时调度器，重试由调用方或后续调度器触发。
2. 不实现响应体留存与死信队列。
3. 不允许私网与回环地址作为目标（可显式开启本地调试）。
4. 不跨服务读取事件契约。

## 3. 前置条件

1. 已完成第 31 步。
2. webhook_db 所有者是 webhook_user。

## 4. 新增或修改的文件

    backend/services/barezen-webhook-service/
    ├── pom.xml                                     补充 Spring Data JPA
    ├── src/main/java/.../endpoint/                 端点实体与仓库
    ├── src/main/java/.../delivery/                 投递实体与仓库
    ├── src/main/java/.../sender/                   投递接口、HTTP 实现与签名
    ├── src/main/java/.../service/                  规则与业务服务
    ├── src/main/java/.../web/                      内部接口与视图
    ├── src/main/resources/db/migration/V1__webhook_schema.sql
    ├── src/main/resources/application.yml
    ├── src/main/resources/application-prod.yml
    └── src/test/java/.../WebhookApiTest.java       真实端口接口测试

## 5. 执行命令

### 5.1 表结构

    webhook_endpoints(id, tenant_id, url, secret, events, status, created_at, updated_at)
    webhook_deliveries(id, endpoint_id, event_id, event_type, payload, status,
                       attempts, next_attempt_at, last_error, created_at, updated_at,
                       unique(endpoint_id, event_id))

### 5.2 接口

    POST /internal-api/v1/webhooks/endpoints
    GET  /internal-api/v1/webhooks/endpoints?tenantId=...
    POST /internal-api/v1/webhooks/endpoints/{id}/disable
    POST /internal-api/v1/webhooks/deliveries
    GET  /internal-api/v1/webhooks/deliveries?endpointId=...
    GET  /internal-api/v1/webhooks/deliveries/{id}
    POST /internal-api/v1/webhooks/deliveries/{id}/retry

投递请求头包含事件 ID、事件类型、时间戳与 HMAC-SHA256 签名。

### 5.3 构建与验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-webhook-service -am test
    ./mvnw verify
    bash scripts/up.sh

    curl -s "http://127.0.0.1:8080/admin-api/v1/webhooks/endpoints?tenantId=00000000-0000-0000-0000-000000000201"

## 6. 预期输出

    Tests run: 22, Failures: 0, Errors: 0, Skipped: 0
    BUILD SUCCESS

webhook_db 出现 flyway_schema_history、webhook_endpoints、webhook_deliveries；
同一 eventId 重复投递返回已有记录，失败后 attempts 增加并记录 next_attempt_at。

## 7. 验证命令

    docker exec barezen-postgres psql -U postgres -d webhook_db -c '\dt'

## 8. 常见问题

**创建端点返回 URL 不合法。**
只允许 http/https 且长度不超过 500；私网地址默认被拒绝。

**重试返回冲突。**
同一投递最多尝试 5 次，超过后返回 409。

**停用后投递失败。**
停用端点不再接受新投递；需要重新启用（本步未提供启用接口）。

## 9. 提交说明

    提交说明：feat: 实现 Webhook 端点与投递
    查看提交：git log -1 --format='%H %s'

## 对应提交

    feat: 实现 Webhook 端点与投递
    5613fd4
