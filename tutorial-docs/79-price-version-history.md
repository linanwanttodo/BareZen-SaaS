# 第 79 步：价格支持版本历史

此前 catalog 的 `UNIQUE (plan_id, currency, type)` 约束让同一套餐、同币种、
同类型只能有一条价格记录，改价只能覆盖旧值，没有历史。本步引入价格版本：

## 1. 数据模型

新增迁移 `V3__price_versions.sql`（编号 V2 已被开发种子
`V2__catalog_seed.sql` 占用，Flyway 将 `db/migration` 与 `db/seed`
放在同一版本号空间）：

    ALTER TABLE prices DROP CONSTRAINT prices_plan_id_currency_type_key;
    CREATE INDEX idx_prices_plan_active ON prices (plan_id, currency, type)
        WHERE status = 'ACTIVE';

1. 删除全表唯一约束，允许同一组合存在多条价格（历史版本）。
2. 部分唯一索引保证「每种组合最多一条 ACTIVE 价格」，
   并发创建重复生效价格会在数据库层被拒绝。
3. 实体同步删除 `@UniqueConstraint`，测试的 JPA 建表与生产迁移行为一致。

## 2. 业务规则

`CatalogService`：

1. `createPrice`：冲突判定从「组合已存在」改为「组合已有 ACTIVE 价格」，
   归档后可以重新创建新版本。
2. 新增 `archivePrice(planId, priceId)`：只有 ACTIVE 价格可以归档，
   重复归档 409，价格不属于该套餐 404。归档保留数据，不物理删除。
3. 新增 `findActivePrice(planId, currency, type)`：按组合读取当前生效价格，
   供结账与订阅续费路径使用。

## 3. 接口

    POST /internal-api/v1/catalog/plans/{planId}/prices/{priceId}/archive
    GET  /internal-api/v1/catalog/plans/{planId}/active-price?currency=CNY&type=RECURRING

归档需要 `CATALOG.WRITE` 权限，查询需要 `CATALOG.READ`。

## 4. 测试

新增 3 个用例：

1. `archivesPriceAndAllowsNewVersion`：归档旧价（ARCHIVED）后可创建新价（ACTIVE），
   列表按创建时间正序展示两个版本。
2. `duplicateActivePriceConflictsButArchivedDoesNot`：同组合第二个 ACTIVE 价格 409；
   归档后 `active-price` 接口返回剩余生效价格。
3. `archiveTwiceReturnsConflict`：重复归档 409。

## 5. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-catalog-service -am test
    ./mvnw verify

## 6. 预期输出

catalog 模块 36 个测试通过；全量 421 个测试通过。

## 7. 手工验证

1. dev 启动 catalog 服务，Flyway 执行 V2，确认约束删除、部分索引存在。
2. 创建价格，归档，再创建同组合新价：列表出现 ARCHIVED 与 ACTIVE 两条。
3. 对同一组合创建第二个生效价格：返回 409。
4. 归档价格后调用 `active-price`：返回新生效价格；未归档前调用返回旧价格。

## 8. 设计取舍

1. 部分唯一索引而不是应用层检查。应用检查处理可读路径，
   数据库索引兜住并发写入，两层缺一不可。
2. 归档而不是删除。结账与账单引用历史价格，删除会破坏审计链。
3. 列表接口返回全部版本（含 ARCHIVED），由调用方按 status 过滤；
   `active-price` 是给结账链路的精确读取入口。
4. 不引入独立的版本号字段，按 `created_at` 排序已足够表达版本顺序；
   需要显式版本号时再迁移。

## 9. 对应提交

    5c89c77 feat: 价格支持版本历史
