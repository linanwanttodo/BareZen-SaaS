# 第 73 步：账单明细返回与破坏性操作确认

本步收尾两处前端体验缺陷：

1. 账单添加明细后详情面板消失。
2. 轮换密钥、停用应用、立即取消订阅、全额退款、作废账单、停用 Webhook 端点
   全部一击即中，没有任何二次确认。

## 1. 账单添加明细

后端 `POST /admin-api/v1/billing/invoices/{id}/lines` 原来返回 `InvoiceLineView`，
前端类型与页面却按 `InvoiceView` 处理，把明细记录赋给选中的账单，
随后按明细 ID 在账单列表中查找失败，详情面板被清空。

修正分两端：

1. 后端 `BillingService.addLine` 改为返回添加后的完整账单视图，
   同时在草稿阶段重算 `subtotal` 与 `total`，与定稿逻辑共用口径。
2. 前端 `addInvoiceLine` 返回 `InvoiceView`，页面直接把返回值赋给选中账单，不再额外请求。

配套调整：

1. `BillingApiTest.addsLineWithComputedAmount` 改为断言返回体是账单，
   `id` 等于账单 ID，`total=1500`，明细金额 1500。
2. `deletesDraftLine` 从账单视图的 `lines` 数组取明细 ID，不再把返回体当明细。
3. 删除明细后总额同步回退（测试断言账单总额始终与明细一致）。

新增行为约定：草稿账单的 `subtotal`/`total` 始终等于明细合计；
定稿使用同一合计生成正式编号，不再出现“添加明细后总额仍为 0”。

## 2. 破坏性操作确认

管理后台新增统一确认助手：

    function confirmThen(action: () => Promise<void> | void, message: string): void {
      if (window.confirm(message)) {
        void action();
      }
    }

接入的按钮：

| 页面 | 操作 | 确认文案 |
|---|---|---|
| 租户 | 轮换密钥 | 轮换该应用密钥？旧密钥立即失效。 |
| 租户 | 停用应用 | 停用该应用？停用后调用立即失败。 |
| 订阅 | 立即取消 | 立即取消该订阅？取消后不再扣费。 |
| 支付 | 退款 | 退款 {金额}？该操作立即执行。 |
| 账单 | 作废 | 作废该账单？作废后不可恢复。 |
| Webhook | 停用 | 停用该端点？停用后不再投递事件。 |

到期取消、恢复订阅、续费等可逆操作保持一键执行，不打扰正常流程。

## 3. 修改的文件

    backend/services/barezen-billing-service/
    ├── src/main/java/.../service/BillingService.java
    ├── src/main/java/.../web/InternalBillingController.java
    └── src/test/java/.../BillingApiTest.java

    frontend/packages/api-client/src/index.ts
    frontend/apps/admin-console/src/pages/BillingPage.vue
    frontend/apps/admin-console/src/pages/PaymentsPage.vue
    frontend/apps/admin-console/src/pages/TenantsPage.vue
    frontend/apps/admin-console/src/pages/SubscriptionsPage.vue
    frontend/apps/admin-console/src/pages/WebhooksPage.vue

## 4. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw verify

    cd frontend
    pnpm --filter @barezen/admin-console build
    pnpm test:e2e

## 5. 预期输出

后端全量：

    total=405  failures=0  errors=0

（含身份模块第 75 步之前为 20 个测试；本步提交时全量为 405。）

前端：

    admin-console build 通过
    api-client 11 tests passed
    e2e 8 passed / 16 skipped / 0 failed

## 6. 手工验证

1. 创建草稿账单，添加明细：详情面板保持打开，总额立即更新。
2. 再次定稿：编号与总额正常生成。
3. 点击“立即取消”：出现确认框，取消后订阅状态不变。
4. 点击“退款”：确认文案包含金额，确认后退款执行。
5. 点击“轮换密钥”：确认后旧密钥失效，新密钥提示条只出现一次。
6. 点击“作废”：确认后账单状态变为已作废。

## 7. 设计取舍

1. 用原生 `window.confirm` 而不是自定义弹层。管理后台现有组件没有弹窗体系，
   原生确认零依赖、键盘可用；后续如需要统一样式再封装组件。
2. 后端返回完整账单而不是明细，减少一次往返，也让“草稿总额实时正确”
   成为接口契约的一部分。
3. 确认文案写明后果与不可逆性，不写“确定要继续吗”这类无信息提示。

## 8. 对应提交

    058d1f1 fix: 账单添加明细返回完整账单
    d94b4d3 fix: 前端按账单视图添加明细
    c31a481 feat: 破坏性操作增加确认
