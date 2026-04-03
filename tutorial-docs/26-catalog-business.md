# 第 26 步：产品、套餐与价格

本步实现目录服务：产品、套餐、价格，价格以最小货币单位保存。

## 1. 本步目标

1. catalog_db 建立 products、plans、prices 三张表。
2. 提供产品、套餐、价格的创建与查询接口，以及一次返回产品详情的聚合接口。
3. code、计费周期、金额、币种规则可测试，冲突返回 409。
4. 开发环境种入 starter 产品、月度套餐与 CNY 价格。

## 2. 非目标

1. 不实现分页、归档、修改价格。
2. 不实现优惠券、试用期、税率。
3. 不跨服务读取租户或订阅数据。
4. 不接入支付渠道。

## 3. 前置条件

1. 已完成第 25 步。
2. catalog_db 所有者是 catalog_user。

## 4. 新增或修改的文件

    backend/services/barezen-catalog-service/
    ├── pom.xml                                     补充 Spring Data JPA
    ├── src/main/java/.../product/                  产品实体、状态与仓库
    ├── src/main/java/.../plan/                     套餐实体、计费周期与仓库
    ├── src/main/java/.../price/                    价格实体、类型与仓库
    ├── src/main/java/.../catalog/                  规则与业务服务
    ├── src/main/java/.../web/                      内部接口与视图
    ├── src/main/resources/db/migration/V1__catalog_schema.sql
    ├── src/main/resources/db/seed/V2__catalog_seed.sql
    ├── src/main/resources/application.yml
    ├── src/main/resources/application-prod.yml
    └── src/test/java/.../CatalogApiTest.java       真实端口接口测试

## 5. 执行命令

### 5.1 表结构

    products(id, code unique, name, description, status, created_at, updated_at)
    plans(id, product_id, code, name, billing_interval, interval_count,
          status, created_at, updated_at, unique(product_id, code))
    prices(id, plan_id, currency, unit_amount, type, status, created_at,
           unique(plan_id, currency, type))

### 5.2 接口

    POST /internal-api/v1/catalog/products
    GET  /internal-api/v1/catalog/products
    GET  /internal-api/v1/catalog/products/{id}
    GET  /internal-api/v1/catalog/products?code=...
    GET  /internal-api/v1/catalog/products/{id}/detail
    POST /internal-api/v1/catalog/products/{productId}/plans
    GET  /internal-api/v1/catalog/products/{productId}/plans
    POST /internal-api/v1/catalog/plans/{planId}/prices
    GET  /internal-api/v1/catalog/plans/{planId}/prices

规则：code 为 2-49 位小写字母、数字或连字符且以字母开头；
计费周期 MONTH/YEAR；金额为正整数分；币种为三位大写字母。

### 5.3 构建与验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-catalog-service -am test
    ./mvnw verify
    bash scripts/up.sh

    curl 经网关（dev 认证关闭）：
    curl -s http://127.0.0.1:8080/admin-api/v1/catalog/products

## 6. 预期输出

    Tests run: 26, Failures: 0, Errors: 0, Skipped: 0
    BUILD SUCCESS

catalog_db 出现 flyway_schema_history、products、plans、prices，
所有者为 catalog_user；starter 产品与月度价格可查询。

## 7. 验证命令

    docker exec barezen-postgres psql -U postgres -d catalog_db -c '\dt'
    curl -s http://127.0.0.1:8080/admin-api/v1/catalog/products
    curl -s http://127.0.0.1:8080/admin-api/v1/catalog/products?code=starter

预期产品列表包含 seed 产品，重复 code 返回 409。

## 8. 常见问题

**detail 接口返回空套餐。**
套餐需要显式创建；seed 只包含 starter-monthly 套餐及其价格。

**金额显示为 9900。**
接口以分为单位返回，前端展示时除以 100。

**网关返回 404。**
确认网关配置包含 catalog-admin 路由，且 BAREZEN_CATALOG_URI 指向目录服务。

## 9. 提交说明

    提交说明：feat: 实现产品目录业务
    查看提交：git log -1 --format='%H %s'

## 对应提交

    feat: 实现产品目录业务
    9935ebc
