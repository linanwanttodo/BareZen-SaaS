# 第 81 步：用量事件作废与聚合修正

计量计费要求「上报过的用量可以纠正」。误报、重复上报或测试数据会污染
聚合与账单，需要一种不破坏审计链的更正方式。本步引入用量事件软作废：
保留原始记录，只在计费聚合中排除。

## 1. 数据模型

新增迁移 `V4__usage_events_voided.sql`：

    ALTER TABLE usage_events ADD COLUMN voided_at timestamptz;
    ALTER TABLE usage_events ADD COLUMN void_reason varchar(200);

    CREATE INDEX idx_usage_events_active
        ON usage_events (meter_id, customer_id, occurred_at)
        WHERE voided_at IS NULL;

1. `voided_at` 为空表示有效事件，非空表示已作废；`void_reason` 记录原因。
2. 部分索引只覆盖有效行，聚合查询走它；历史索引
   `idx_usage_events_lookup` 仍保留，因为事件列表需要包含已作废行。
3. 实体新增两列与读写方法，JPA 建表与生产迁移一致。

## 2. 业务规则

`UsageRules`：

1. `normalizeVoidReason`：空或空白返回 null；非空去空白后不能超过 200 字符。

`UsageService`：

1. `voidEvent(eventId, reason)`：事件不存在 404；已作废再作废幂等返回当前视图（200），
   不覆盖首次的 `voidedAt` 与原因；首次作废写入 `voidedAt` 与归一化原因。
2. `recordEvent`：命中已存在事件时，若该事件已作废，返回 409
   `幂等键对应事件已作废`。否则沿用原有幂等语义（内容一致返回已有事件，不一致 409）。
   这一点很关键：若把已作废事件当成功返回，调用方会以为上报生效，实际不计入聚合。
3. `aggregate`：`UsageEventRepository.aggregate` 的 JPQL 增加
   `and e.voidedAt is null`，`total` 与 `eventCount` 同时排除作废事件。
4. `listEvents` 不过滤作废事件，作废行仍可查询并带 `voidedAt`、`voidReason`。

`UsageEventView` 增加 `voidedAt`、`voidReason` 两个字段。

## 3. 接口

    POST /admin-api/v1/usage/events/{id}/void

请求体可选：`{"reason": "重复上报"}`，需要 `USAGE.WRITE`。
网关已把 `/admin-api/v1/usage/**` 重写到 `/internal-api/v1/usage/**`，无需新增路由。

## 4. 测试

`UsageRulesTest` 新增 1 个用例：

1. `normalizesVoidReasonWithinLimit`：null/空白 -> null，去空白，200 字符边界，
   201 字符 `COMMON_INVALID_ARGUMENT`。

`UsageApiTest` 新增 4 个真实 HTTP 用例：

1. `voidingEventDropsItFromAggregateButKeepsItInList`：作废后 `total` 与
   `eventCount` 下降；事件列表仍返回该行且带 `voidedAt`、`voidReason`。
2. `voidingTwiceIsIdempotent`：重复作废 200，原因保持首次值。
3. `voidingUnknownEventReturnsNotFound`：404 `COMMON_NOT_FOUND`。
4. `reportingSameIdempotencyKeyAfterVoidReturnsConflict`：作废后用同一幂等键重报 409。

## 5. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"

    ./mvnw -pl backend/services/barezen-usage-service -am test
    ./mvnw verify

## 6. 预期输出

usage 模块 29 个测试通过；全量 440 个测试通过。

## 7. 手工验证

    # 记录一条事件
    curl -s -X POST localhost:8080/admin-api/v1/usage/events \
      -H 'Content-Type: application/json' \
      -d '{"meterId":"<id>","customerId":"<id>","quantity":5,
           "occurredAt":"2026-11-01T00:00:00Z","idempotencyKey":"demo-key-001"}'

    # 作废
    curl -s -X POST localhost:8080/admin-api/v1/usage/events/<eventId>/void \
      -H 'Content-Type: application/json' -d '{"reason":"重复上报"}'

    # 聚合对比：作废前后 total 与 eventCount 减少
    curl -s "localhost:8080/admin-api/v1/usage/aggregate?meterId=<id>&customerId=<id>&from=...&to=..."

1. 作废后 `agg` 的 total 与 eventCount 下降，事件列表仍能看到该行且状态为已作废。
2. 重复作废返回 200；作废不存在的事件返回 404。
3. 用同一幂等键重报返回 409。

## 8. 设计取舍

1. 软作废而不是负数冲正事件。用量数量规则限定为正数，冲正事件要放开负数并额外
   关联原事件，会把「用量」和「调整」混进一张表，幂等键语义也变得含糊。
2. 保留历史索引并新增部分索引。列表查询需要覆盖作废行，聚合只需要有效行，
   两个查询各用各的索引；不为了省一个索引牺牲列表性能。
3. 重复作废幂等 200，而不是 409。作废是更正操作，重试安全更重要；
   与订阅过期处理保持一致。
4. 作废后再报同一幂等键返回 409 而非静默成功。避免调用方误以为上报生效。
5. 聚合读时过滤。不使用物化视图，作废后无需回填，读取时排除即可。

## 9. 对应提交

    a27e8e2 feat: 用量事件支持作废与聚合修正