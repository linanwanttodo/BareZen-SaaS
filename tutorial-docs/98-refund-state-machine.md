# 第 98 步：退款状态机与渠道对账

退款涉及真实资金，不能依赖「调用渠道后落库」的顺序，
也不能只靠一次性预登记。本步按支付行业通行方案重构为完整状态机：
持久化意图、渠道幂等键、独立事务落库、渠道查询对账与 Outbox 事件。

## 1. 数据模型

`V6__refund_pending.sql`：

1. `refunds` 增加 `provider_reference`，保存渠道退款号。
2. 增加 `(status, next_retry_at)` 索引，支撑重试与对账扫描。

`RefundStatus` 增加 `PENDING`：已预占额度、渠道结果未确认。
实体与视图同步。

## 2. 渠道能力

三家渠道都以本地退款 ID 作为幂等键：

| 渠道 | 幂等键 | 查询方式 |
|---|---|---|
| Stripe | `Idempotency-Key` = 退款 ID；同时写入 `metadata[local_refund_id]` | 按退款号查询或按支付意图列出退款后匹配 metadata |
| 支付宝 | `out_request_no` = 退款 ID | `alipay.trade.fastpay.refund.query` |
| 微信支付 | `out_refund_no` = 退款 ID | `GET /v3/refund/domestic/refunds/{out_refund_no}` |

`PaymentProvider` 的退款方法返回 `RefundOutcome`（成功/处理中/失败 + 渠道退款号），
并增加默认空的 `queryRefund`；三家渠道均实现查询。
手工渠道直接返回成功。

## 3. 状态机

`RefundStateService` 使用独立事务（`REQUIRES_NEW`）执行三步：

1. `reserve`：锁定支付意图；校验支付可退；按「已成功 + 处理中」汇总已占额度；
   同一幂等键已成功直接返回，已失败则重新核对剩余额度后转 PENDING。
   不可退款的支付意图会停止该失败记录的重试。
2. 渠道调用在数据库事务之外执行，不长期持有行锁。
3. `finalizeSuccess` / `markPending` / `markFailed`：锁定退款与支付意图，
   更新状态、渠道退款号、累计退款额与支付意图状态；成功/失败事件在同一事务写入 Outbox。

关键约束：

1. PENDING 计入可退余额，防止并发或连续退款超额。
2. 失败退款重试前重新核对余额，余额不足则停止重试并留痕。
3. 渠道结果未知（超时、5xx）进入 PENDING，不直接判失败。

## 4. 对账

1. `RefundReconciliationService` 按 `next_retry_at` 扫描 PENDING 退款。
2. 先查询渠道：成功则落成功；处理中继续等待；失败按退避重试。
3. 查无记录且超过等待期时，用同一退款号幂等重发渠道请求。
4. 超过 24 小时仍未确定或自动核对次数耗尽，标记为需人工核对并停止自动重试。
5. `RefundRetryScheduler` 每轮先重试到期失败退款，再执行 PENDING 对账。

原 `RefundRegistrationService` 与 `RefundFailureRecorder` 已删除，
其职责由状态机取代。

## 5. 测试

1. `RefundStateServiceTest` 8 个用例：预占、PENDING 计入额度、
   幂等重放、成功落库与事件、失败退避、不可退款停止重试、余额不足停止重试。
2. `PaymentApiTest`：PENDING 预占阻止超额退款；对账任务把 PENDING 收敛为成功，
   支付意图变为部分退款且已退金额正确。
3. Stripe/支付宝/微信渠道测试补充退款结果与查询解析。
4. 全量 503 个测试通过。

## 6. 管理端操作

退款金额输入留空时退剩余金额（全额退款）；填写金额时按部分退款执行，
累计退款等于原金额后支付意图自动变为 `REFUNDED`。输入超过剩余可退金额会被拒绝。

## 7. 设计取舍

1. 自研状态机而不是引入工作流引擎。退款只有四五个状态，
   用数据库事务、行锁与定时对账即可保证一致性，运维成本最低。
2. 渠道幂等键与本地退款 ID 绑定；Stripe 额外写 metadata，
   解决幂等键过期后的查询匹配。
3. 渠道调用移出数据库事务，避免网络抖动长期占用连接与行锁。
4. 未知结果进入 PENDING 而非 FAILED，避免「渠道已退款、本地判失败」。
5. 失败重试前必须查询渠道，避免幂等键过期后重复退款。

## 8. 对应提交

    ab26a8c feat: 退款改为幂等状态机与渠道对账
    fd87bec feat: 管理端支持全额与部分退款
    e4352dd test: 补充退款幂等与重试测试
