# 第 57 步：全额退款撤销客户权益

本步让权益服务消费退款成功事件：全额退款时撤销客户当前有效权益，
部分退款保留权益；历史记录只改状态，不删除。

## 1. 本步目标

1. 退款成功事件新增 `paidAmount` 与 `fullRefund`。
2. 权益服务新增退款队列，订阅 `payment.refund.succeeded`。
3. 只有 `fullRefund=true` 才撤销权益。
4. 撤销当前所有 ACTIVE 权益，状态改为 REVOKED。
5. 部分退款不修改权益。
6. 撤销量、客户 ID 写入日志，便于排查。
7. 实机验证：支付后权益 ACTIVE，全额退款后变为 REVOKED。

## 2. 非目标

1. 不实现权益恢复或重新授予。
2. 不实现按退款比例扣减已用量。
3. 不实现账单同步冲正。
4. 不实现撤销通知。

## 3. 事件变化

`payment.refund.succeeded` 的 `data` 新增：

| 字段 | 说明 |
|---|---|
| `paidAmount` | 原支付金额 |
| `fullRefund` | 累计退款是否达到原支付金额 |

`fullRefund` 由支付服务计算，消费端不自行比较金额。

## 4. 新增或修改的文件

    backend/services/barezen-payment-service/
    └── src/main/java/.../messaging/PaymentEventPublisher.java

    backend/services/barezen-entitlement-service/
    ├── src/main/java/.../service/EntitlementRules.java             REVOKED
    ├── src/main/java/.../grant/CustomerEntitlementRepository.java
    ├── src/main/java/.../service/RefundRevocationService.java
    ├── src/main/java/.../messaging/RefundSucceededListener.java
    ├── src/main/java/.../messaging/EntitlementMessagingConfiguration.java
    └── src/test/java/.../RefundRevocationServiceTest.java

## 5. 处理流程

1. 支付服务退款成功，累计退款金额与支付金额比较，写入 `fullRefund`。
2. Outbox 投递退款成功事件。
3. 权益服务退款队列接收事件。
4. 非全额退款直接确认，不修改权益。
5. 全额退款按客户查询 ACTIVE 权益。
6. 逐条改为 REVOKED，更新更新时间。
7. 日志记录撤销数量与客户 ID。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-payment-service,backend/services/barezen-entitlement-service -am test

## 7. 预期输出

- 支付模块 36 个测试通过。
- 权益模块 32 个测试通过。
- 全量 `./mvnw verify` 为 BUILD SUCCESS。

## 8. 手工验证

1. 创建功能并绑定套餐。
2. 完成该套餐的托管结账。
3. 查询权益，状态为 ACTIVE。
4. 对支付金额发起全额退款。
5. 等待事件消费，查询权益，状态为 REVOKED。
6. 对另一笔支付发起部分退款，权益保持 ACTIVE。

## 9. 设计取舍

1. `fullRefund` 由支付服务计算，避免各消费端重复金额逻辑。
2. 只修改状态，保留权益历史，便于审计。
3. 部分退款不撤销，避免误伤仍在履约的订阅。
4. 撤销失败向上抛出，事件进入死信队列保留现场。

## 10. 已知限制

1. 未实现按退款金额比例扣减配额。
2. 未实现账单冲正与退款通知。
3. 撤销后无法自动恢复，需要重新授权或新订阅。
4. 未实现审计日志与操作人记录。

## 11. 对应提交

    feat: 全额退款撤销客户权益
    57966d9
