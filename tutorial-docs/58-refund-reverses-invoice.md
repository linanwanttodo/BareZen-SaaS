# 第 58 步：全额退款冲正账单

本步让账单服务消费退款成功事件：全额退款时把最近一张匹配金额的 PAID 账单
标记为 REFUNDED；部分退款不修改账单。

## 1. 本步目标

1. 账单状态新增 `REFUNDED`。
2. 账单服务新增退款队列，订阅 `payment.refund.succeeded`。
3. 只有 `fullRefund=true` 才冲正。
4. 按客户、已付金额与 PAID 状态匹配最近一张账单。
5. 命中后状态改为 REFUNDED，保留金额与历史。
6. 未命中只记录日志，不伪造冲正。
7. 实机验证：支付后账单 PAID，全额退款后变为 REFUNDED。

## 2. 非目标

1. 不实现部分退款的账单状态。
2. 不实现已退款金额字段。
3. 不实现退款后重新开票。
4. 不实现账单 PDF 或客户通知。

## 3. 匹配规则

    customer_id = 事件客户
    total = 事件 paidAmount
    status = PAID
    取 created_at 最新的一条

金额与状态同时匹配，避免误冲正其他账单。

## 4. 新增或修改的文件

    backend/services/barezen-billing-service/
    ├── src/main/java/.../invoice/InvoiceStatus.java
    ├── src/main/java/.../invoice/InvoiceRepository.java
    ├── src/main/java/.../service/RefundInvoiceService.java
    ├── src/main/java/.../messaging/RefundSucceededBillingListener.java
    ├── src/main/java/.../messaging/BillingMessagingConfiguration.java
    └── src/test/java/.../RefundInvoiceServiceTest.java

## 5. 处理流程

1. 支付服务全额退款成功，事件携带 `paidAmount` 与 `fullRefund=true`。
2. 账单退款队列接收事件。
3. 非全额退款直接确认。
4. 校验客户 ID 与金额。
5. 查询最近一张金额匹配的 PAID 账单。
6. 存在则改为 REFUNDED，更新更新时间。
7. 不存在记录警告，不创建新账单。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-billing-service -am test

## 7. 预期输出

账单模块 36 个测试通过，全量 `./mvnw verify` 为 BUILD SUCCESS。

新增 `RefundInvoiceServiceTest` 3 个用例：

- 全额退款命中 PAID 账单并保存。
- 部分退款不修改账单。
- 未找到匹配账单返回 false。

## 8. 手工验证

1. 完成一次托管结账。
2. 查询账单，状态 PAID，金额等于目录价格。
3. 对支付金额发起全额退款。
4. 等待事件消费，查询账单，状态 REFUNDED。
5. 对另一笔支付发起部分退款，账单保持 PAID。

实机输出：

    invoice before=PAID after=REFUNDED

## 9. 设计取舍

1. 只处理全额退款，部分退款状态语义复杂，留待后续。
2. 金额与状态共同匹配，降低误冲正风险。
3. 不删除账单与金额，保留财务历史。
4. 账单与权益由退款事件独立消费，互不阻塞。

## 10. 已知限制

1. 同一客户存在多张同金额 PAID 账单时只冲正最近一张。
2. 未记录退款金额与退款 ID 到账单。
3. 部分退款不改变账单状态。
4. 未实现账单退款通知与 PDF。

## 11. 对应提交

    feat: 全额退款冲正账单
    52cb6bc
