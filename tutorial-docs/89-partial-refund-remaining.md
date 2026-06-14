# 第 89 步：部分退款与已退金额

支付意图此前只返回原始金额，前端无法得知已退多少。部分退款后再次退款只能
按全额提交，后端因超过剩余可退金额而拒绝；页面因此只好隐藏该按钮。
本步在视图补充 `refundedAmount`，并支持按剩余金额继续退款。

## 1. 后端

1. `PaymentIntentView` 增加 `refundedAmount`。
2. `RefundRepository` 增加批量汇总：
   `sumAmountsByPaymentIntentIds(ids, SUCCEEDED)`，按支付意图分组求和。
3. `PaymentService`：
   - 单条视图查询一次已退金额（只统计 `SUCCEEDED` 退款）。
   - 分页列表用一次批量查询，避免逐条 N+1。
4. 退款金额校验逻辑不变：累计退款不得超过原始金额。

## 2. 前端

1. `PaymentIntentView` 类型增加 `refundedAmount`。
2. 支付表格增加「已退」列，无退款显示 `-`。
3. 退款按钮对 `SUCCEEDED` 与 `PARTIALLY_REFUNDED` 且剩余金额大于 0 时显示。
4. 退款请求金额改为 `amount - refundedAmount`，确认文案显示本次退款金额。

## 3. 测试

`PaymentApiTest.partialRefundMarksIntentPartiallyRefunded` 扩展：

1. 部分退款 400 后 `refundedAmount=400`。
2. 再退剩余 600 成功，状态变为 `REFUNDED`，`refundedAmount=1000`。

## 4. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-payment-service -am test
    ./mvnw verify

    cd frontend
    pnpm --filter admin-console build
    pnpm test:e2e

## 5. 预期输出

全量 460 个测试通过；e2e 冒烟 8 个用例通过。

## 6. 手工验证

1. 支付 1000，退 400：列表显示已退 4.00，状态「部分退款」。
2. 再次点击退款：提交剩余 600，成功后状态「已退款」，已退 10.00。
3. 已全额退款的记录不再显示退款按钮。

> 第 98 步后管理端支持直接输入退款金额：留空退剩余（全额），填写则部分退款。

## 7. 设计取舍

1. 只汇总 `SUCCEEDED` 退款，失败或处理中不计入已退金额。
2. 列表使用一次批量聚合，避免每行一次查询；单条查询保持简单。
3. 前端按剩余金额提交而不是让后端默认全额，语义明确且便于部分退款。
4. 退款金额仍以最小货币单位传输，展示由前端格式化。

## 8. 对应提交

    f0de824 feat: 支付视图返回已退金额并支持继续部分退款
    f3d0e82 feat: 管理端支持按剩余金额退款
