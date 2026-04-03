# 第 29 步：账单与明细

本步实现账单服务的草稿、明细、finalize、付款登记与作废。

## 1. 本步目标

1. billing_db 建立 invoices、invoice_lines 与 invoice_counters。
2. 草稿账单可加减明细，finalize 生成正式编号并进入待支付。
3. 支持部分付款与全额付款，禁止超额付款与作废后付款。
4. 按客户与编号查询账单，详情包含明细。

## 2. 非目标

1. 不实现税费、折扣、多币种换算。
2. 不自动生成周期账单，不接支付渠道。
3. 不实现账单 PDF 与邮件发送。
4. 不跨服务读取客户或订阅表。

## 3. 前置条件

1. 已完成第 28 步。
2. billing_db 所有者是 billing_user。

## 4. 新增或修改的文件

    backend/services/barezen-billing-service/
    ├── pom.xml                                     补充 Spring Data JPA
    ├── src/main/java/.../invoice/                  账单、明细、计数器与仓库
    ├── src/main/java/.../service/                  规则与业务服务
    ├── src/main/java/.../web/                      内部接口与视图
    ├── src/main/resources/db/migration/V1__billing_schema.sql
    ├── src/main/resources/application.yml
    ├── src/main/resources/application-prod.yml
    └── src/test/java/.../BillingApiTest.java       真实端口接口测试

## 5. 执行命令

### 5.1 表结构

    invoices(id, tenant_id, customer_id, subscription_id, number unique,
             status, currency, subtotal, total, amount_paid,
             period_start, period_end, due_at, created_at, updated_at)
    invoice_lines(id, invoice_id, description, quantity, unit_amount, amount, created_at)
    invoice_counters(period, next_value)

### 5.2 接口

    POST /internal-api/v1/billing/invoices
    GET  /internal-api/v1/billing/invoices/{id}
    GET  /internal-api/v1/billing/invoices?customerId=...
    GET  /internal-api/v1/billing/invoices?number=...
    POST /internal-api/v1/billing/invoices/{id}/lines
    DELETE /internal-api/v1/billing/invoices/{id}/lines/{lineId}
    POST /internal-api/v1/billing/invoices/{id}/finalize
    POST /internal-api/v1/billing/invoices/{id}/mark-paid
    POST /internal-api/v1/billing/invoices/{id}/void

编号格式 INV-YYYYMM-000001，按账单周期自增。

### 5.3 构建与验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-billing-service -am test
    ./mvnw verify
    bash scripts/up.sh

    curl -s http://127.0.0.1:8080/admin-api/v1/billing/invoices?customerId=00000000-0000-0000-0000-000000000211

## 6. 预期输出

    Tests run: 29, Failures: 0, Errors: 0, Skipped: 0
    BUILD SUCCESS

billing_db 出现 flyway_schema_history、invoices、invoice_lines、invoice_counters；
finalize 后编号为 INV-YYYYMM-000001 形式，部分付款累计到 total 后状态为 PAID。

## 7. 验证命令

    docker exec barezen-postgres psql -U postgres -d billing_db -c '\dt'

## 8. 常见问题

**finalize 返回冲突。**
只有 DRAFT 可以 finalize，且至少需要一条明细。

**付款金额超额。**
累计已付不能超过总额；全额后状态为 PAID。

**作废后还能付款。**
作废账单不允许付款，接口返回 409。

## 9. 提交说明

    提交说明：feat: 实现账单与明细业务
    查看提交：git log -1 --format='%H %s'

## 对应提交

    feat: 实现账单与明细业务
    c56020a
