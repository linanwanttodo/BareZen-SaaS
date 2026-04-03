# 第 27 步：客户、结账会话与订阅

本步实现订阅服务：客户、结账会话与订阅生命周期。

## 1. 本步目标

1. subscription_db 建立 customers、checkout_sessions、subscriptions、subscription_events 四张表。
2. 提供客户创建/查询、结账会话创建/完成、订阅查询/取消/恢复接口。
3. 结账会话 30 分钟过期；完成时校验过期与支付引用，并保证重复完成幂等。
4. 订阅状态变化写入事件表，便于后续审计与消息投递。

## 2. 非目标

1. 不接入真实支付渠道；支付引用由支付服务后续提供。
2. 不实现续费、周期切换、按量计费。
3. 不实现 PAST_DUE 与催收流程。
4. 不跨服务读取目录或租户数据库。

## 3. 前置条件

1. 已完成第 26 步。
2. subscription_db 所有者是 subscription_user。

## 4. 新增或修改的文件

    backend/services/barezen-subscription-service/
    ├── pom.xml                                     补充 Spring Data JPA
    ├── src/main/java/.../customer/                 客户实体与仓库
    ├── src/main/java/.../checkout/                 结账会话实体与状态
    ├── src/main/java/.../subscription/             订阅实体、事件与仓库
    ├── src/main/java/.../service/                  业务服务
    ├── src/main/java/.../web/                      内部接口与视图
    ├── src/main/resources/db/migration/V1__subscription_schema.sql
    ├── src/main/resources/db/seed/V2__subscription_seed.sql
    ├── src/main/resources/application.yml
    ├── src/main/resources/application-prod.yml
    └── src/test/java/.../SubscriptionApiTest.java  真实端口接口测试

## 5. 执行命令

### 5.1 表结构

    customers(id, tenant_id, email, name, external_ref, status, ..., unique(tenant_id,email))
    checkout_sessions(id, tenant_id, customer_id, plan_id, price_id, status,
                      success_url, cancel_url, expires_at, completed_at, payment_reference)
    subscriptions(id, tenant_id, customer_id, plan_id, price_id, status,
                  current_period_start, current_period_end, cancel_at_period_end, ...)
    subscription_events(id, subscription_id, type, detail, created_at)

### 5.2 接口

    POST /internal-api/v1/subscriptions/customers
    GET  /internal-api/v1/subscriptions/customers/{id}
    GET  /internal-api/v1/subscriptions/customers?email=...&tenantId=...
    POST /internal-api/v1/subscriptions/checkout-sessions
    GET  /internal-api/v1/subscriptions/checkout-sessions/{id}
    POST /internal-api/v1/subscriptions/checkout-sessions/{id}/complete
    GET  /internal-api/v1/subscriptions/subscriptions/{id}
    GET  /internal-api/v1/subscriptions/subscriptions?customerId=...
    POST /internal-api/v1/subscriptions/subscriptions/{id}/cancel
    POST /internal-api/v1/subscriptions/subscriptions/{id}/resume

完成会话请求体需要 paymentReference、billingInterval 与 intervalCount；
重复完成返回同一订阅，不重复创建。

### 5.3 构建与验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-subscription-service -am test
    ./mvnw verify
    bash scripts/up.sh

    curl -s http://127.0.0.1:8080/admin-api/v1/subscriptions/customers?email=demo-customer@barezen.local\&tenantId=00000000-0000-0000-0000-000000000201

## 6. 预期输出

    Tests run: 22, Failures: 0, Errors: 0, Skipped: 0
    BUILD SUCCESS

subscription_db 出现 flyway_schema_history 与四张业务表；demo 客户可查询；
完成结账会话后订阅为 ACTIVE，取消与恢复按状态机执行。

## 7. 验证命令

    docker exec barezen-postgres psql -U postgres -d subscription_db -c '\dt'
    curl -s http://127.0.0.1:8080/admin-api/v1/subscriptions/customers?email=demo-customer@barezen.local\&tenantId=00000000-0000-0000-0000-000000000201

## 8. 常见问题

**完成会话返回参数错误。**
需要同时提供 paymentReference、billingInterval（MONTH/YEAR）与 intervalCount（1-12）。

**重复完成创建了第二个订阅。**
服务对 COMPLETED 会话直接返回已创建订阅；检查会话状态是否为 COMPLETED。

**取消后无法恢复。**
立即取消（atPeriodEnd=false）不可恢复；只有到期取消可以恢复。

## 9. 提交说明

    提交说明：feat: 实现订阅与结账会话业务
    查看提交：git log -1 --format='%H %s'

## 对应提交

    feat: 实现订阅与结账会话业务
    dbe667c
