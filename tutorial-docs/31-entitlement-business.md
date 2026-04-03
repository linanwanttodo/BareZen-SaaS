# 第 31 步：功能与配额

本步实现权益服务：功能定义、套餐绑定、客户授权、检查与消费。

## 1. 本步目标

1. entitlement_db 建立 features、plan_features、customer_entitlements。
2. 提供功能创建、套餐功能绑定、客户授权、检查与消费接口。
3. 消费使用行锁，额度不足返回 409，不限量用 null 表示。
4. 开发环境种入 api_calls 功能与套餐额度。

## 2. 非目标

1. 不实现按量计费出账与超额后付费。
2. 不实现功能级权限（RBAC）。
3. 不自动续期权益周期。
4. 不跨服务读取套餐或订阅数据。

## 3. 前置条件

1. 已完成第 30 步。
2. entitlement_db 所有者是 entitlement_user。

## 4. 新增或修改的文件

    backend/services/barezen-entitlement-service/
    ├── pom.xml                                     补充 Spring Data JPA
    ├── src/main/java/.../feature/                  功能与套餐功能实体
    ├── src/main/java/.../entitlement/              客户权益实体与仓库
    ├── src/main/java/.../service/                  规则与业务服务
    ├── src/main/java/.../web/                      内部接口与视图
    ├── src/main/resources/db/migration/V1__entitlement_schema.sql
    ├── src/main/resources/db/seed/V2__entitlement_seed.sql
    ├── src/main/resources/application.yml
    ├── src/main/resources/application-prod.yml
    └── src/test/java/.../EntitlementApiTest.java   真实端口接口测试

## 5. 执行命令

### 5.1 表结构

    features(id, code unique, name, type, created_at)
    plan_features(id, plan_id, feature_code, limit_value, created_at,
                  unique(plan_id, feature_code))
    customer_entitlements(id, tenant_id, customer_id, feature_code, limit_value,
                          used_value, period_start, period_end, status, ...,
                          unique(customer_id, feature_code, period_start))

### 5.2 接口

    POST /internal-api/v1/entitlements/features
    GET  /internal-api/v1/entitlements/features
    GET  /internal-api/v1/entitlements/features/{code}
    POST /internal-api/v1/entitlements/plans/{planId}/features
    GET  /internal-api/v1/entitlements/plans/{planId}/features
    POST /internal-api/v1/entitlements/entitlements/grant
    GET  /internal-api/v1/entitlements/entitlements?customerId=...
    POST /internal-api/v1/entitlements/entitlements/check
    POST /internal-api/v1/entitlements/entitlements/consume

消费按客户与功能找到 ACTIVE 且周期内的权益，行锁内累加 used_value；
超过 limit 返回 COMMON_CONFLICT；limit 为 null 表示不限量。

### 5.3 构建与验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-entitlement-service -am test
    ./mvnw verify
    bash scripts/up.sh

    curl -s http://127.0.0.1:8080/admin-api/v1/entitlements/features

## 6. 预期输出

    Tests run: 28, Failures: 0, Errors: 0, Skipped: 0
    BUILD SUCCESS

entitlement_db 出现 flyway_schema_history 与三张业务表；
api_calls 功能存在，授权后可检查与消费，超限返回 409。

## 7. 验证命令

    docker exec barezen-postgres psql -U postgres -d entitlement_db -c '\dt'

## 8. 常见问题

**check 返回 allowed=false。**
客户没有对应周期的 ACTIVE 权益，或权益已过期。

**consume 返回冲突。**
累计用量会超过 limit；不限量权益 limit 为 null。

**BOOLEAN 功能消费失败。**
BOOLEAN 只用于开关判断，不支持消费数量。

## 9. 提交说明

    提交说明：feat: 实现功能与配额业务
    查看提交：git log -1 --format='%H %s'

## 对应提交

    feat: 实现功能与配额业务
    9b45bce
