# 第 30 步：用量计量

本步实现用量服务：计量定义、事件写入与区间聚合。

## 1. 本步目标

1. usage_db 建立 meters 与 usage_events 两张表。
2. 提供计量创建/查询、事件幂等写入、按客户区间聚合接口。
3. 聚合使用数据库查询，不在内存遍历全部事件。
4. 开发环境种入 demo-requests 计量。

## 2. 非目标

1. 不实现计费规则、阶梯价与出账。
2. 不实现事件回放、去重窗口外的重复写入。
3. 不实现实时流式聚合。
4. 不跨服务读取客户或产品。

## 3. 前置条件

1. 已完成第 29 步。
2. usage_db 所有者是 usage_user。

## 4. 新增或修改的文件

    backend/services/barezen-usage-service/
    ├── pom.xml                                     补充 Spring Data JPA
    ├── src/main/java/.../meter/                    计量实体与仓库
    ├── src/main/java/.../event/                    事件实体与仓库
    ├── src/main/java/.../service/                  规则与业务服务
    ├── src/main/java/.../web/                      内部接口与视图
    ├── src/main/resources/db/migration/V1__usage_schema.sql
    ├── src/main/resources/db/seed/V2__usage_seed.sql
    ├── src/main/resources/application.yml
    ├── src/main/resources/application-prod.yml
    └── src/test/java/.../UsageApiTest.java         真实端口接口测试

## 5. 执行命令

### 5.1 表结构

    meters(id, tenant_id, code, name, unit, status, created_at, unique(tenant_id,code))
    usage_events(id, meter_id, customer_id, quantity, occurred_at,
                 idempotency_key unique, properties, created_at)

### 5.2 接口

    POST /internal-api/v1/usage/meters
    GET  /internal-api/v1/usage/meters/{id}
    GET  /internal-api/v1/usage/meters?tenantId=...
    POST /internal-api/v1/usage/events
    GET  /internal-api/v1/usage/events?meterId=...&customerId=...&from=...&to=...
    GET  /internal-api/v1/usage/aggregate?meterId=...&customerId=...&from=...&to=...

同一 idempotencyKey 重复写入返回已有事件；聚合返回 total 与 eventCount。

### 5.3 构建与验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-usage-service -am test
    ./mvnw verify
    bash scripts/up.sh

    curl -s "http://127.0.0.1:8080/admin-api/v1/usage/meters?tenantId=00000000-0000-0000-0000-000000000201"

## 6. 预期输出

    Tests run: 23, Failures: 0, Errors: 0, Skipped: 0
    BUILD SUCCESS

usage_db 出现 flyway_schema_history、meters、usage_events；
demo-requests 可查询，写入事件后聚合总量与事件数正确。

## 7. 验证命令

    docker exec barezen-postgres psql -U postgres -d usage_db -c '\dt'

## 8. 常见问题

**写入未来时间被拒绝。**
occurredAt 不能晚于当前时间 5 分钟，防止客户端时钟漂移造成异常数据。

**重复写入同一幂等键。**
返回已有事件，不重复累加。

**聚合为 0。**
确认时间区间与 customerId 匹配，且事件已成功写入。

## 9. 提交说明

    提交说明：feat: 实现用量计量业务
    查看提交：git log -1 --format='%H %s'

## 对应提交

    feat: 实现用量计量业务
    3df540f
