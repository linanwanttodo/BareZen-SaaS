# 第 71 步：结账回跳与前端会话状态修正

本步修正托管结账与两个前端外壳的真实缺陷：

1. 渠道支付回跳后页面不自动确认，用户不再点击就不会创建订阅。
2. 支付回跳后渠道被重置为 `manual`，再点支付会报“结账会话已过期”。
3. 微信轮询在冲突、过期与页面卸载后不会停止。
4. 管理后台子页面先于外壳续期发起请求，过期令牌导致首屏 401。
5. 开发者门户没有续期，退出也不撤销刷新令牌，登录后顶栏仍显示“登录”。
6. 账单添加明细后详情面板消失；已付清账单仍显示“记录付款”。
7. 切换租户或计量项后保留旧状态；通知模板下拉每次加载被重置。

## 1. 结账回跳自动确认

原流程：

1. 用户选择渠道，点击确认支付。
2. 服务端创建支付意图与渠道支付页，返回 `PENDING` 与跳转地址。
3. 浏览器跳转到渠道。
4. 渠道回调把支付意图置为成功，然后跳回：

       /checkout/{sessionId}?paid=1&provider=alipay

5. 原页面挂载后只加载会话，不调用支付接口，页面仍显示“确认支付”。
6. 用户如果不再次点击，订阅、账单、权益都不会生成。

修正后挂载流程：

    onMounted(async () => {
      // 读取平台环境，决定是否展示手工渠道
      // 从 query 恢复 provider
      await loadSession();
      if (route.query.paid === "1" && pageState.value === "ready") {
        await pay(true);
      }
    });

`pay(true)` 表示“从渠道返回”，语义与首次支付不同：

1. 调支付服务同步或确认支付意图。
2. 已成功则完成结账并显示成功页。
3. 仍是 `PENDING` 时不再次跳转渠道，改为每 3 秒轮询。
4. 轮询期间显示“支付结果确认中，请稍候，不要关闭页面。”

这样无论回调先到还是后到，用户回到页面后都会收敛到成功或明确的失败状态。

## 2. 恢复渠道，避免“已过期”

服务端在回跳地址写入 `provider`。原页面从不读取 query，`provider` 固定为 `manual`，
对同一结账会话第二次支付时渠道不一致，服务端返回 `COMMON_CONFLICT`，
页面把它当作过期处理。

修正：

    const returnedProvider = route.query.provider;
    if (typeof returnedProvider === "string"
        && ["manual", "alipay", "wechat", "stripe"].includes(returnedProvider)) {
      provider.value = returnedProvider;
    }

只接受四个已知渠道，避免把任意 query 值传给服务端。

## 3. 轮询终止

原实现只在支付成功时调用 `stopPolling`。冲突、过期、组件卸载都不会清理定时器，
用户离开页面后仍每 3 秒请求一次。

修正：

1. `catch` 分支先 `stopPolling`，再处理冲突或错误。
2. 新增 `onUnmounted(stopPolling)`。
3. 微信与回跳等待统一设置 `awaitingConfirmation`，避免轮询中的 `pay()` 再次跳转渠道。

## 4. 手工渠道只在 dev 展示

托管页加载 `/platform-api/v1/system/environment`：

1. `environment === "dev"` 时显示“本地测试渠道”，默认选中。
2. 其他环境不显示该选项，默认不选任何渠道。
3. 未选择渠道时点击支付，直接提示“请选择支付渠道”，不发请求。

后端同时已在第 70 步关闭生产手工渠道，前后端形成双重保护。

## 5. 管理后台先续期再挂载

Vue 中子组件的 `mounted` 先于父组件执行。原外壳在 `App.onMounted` 才续期，
页面已经用旧令牌发出了第一批请求，401 后不会自动重试。

修正：把续期放到路由守卫，首次导航前完成：

    router.beforeEach(async (to) => {
      if (to.name === "login") {
        return true;
      }
      const session = readSession();
      if (!session || session.expiresAt - Date.now() > 120_000) {
        return true;
      }
      if (session.refreshExpiresAt <= Date.now()) {
        clearSession();
        return { name: "login" };
      }
      try {
        saveSession(await refreshLogin(apiBase, session.refreshToken));
        return true;
      } catch {
        clearSession();
        return { name: "login" };
      }
    });

规则：

1. 令牌剩余超过 120 秒直接放行。
2. 剩余不足 120 秒先刷新，再进入页面。
3. 刷新失败清除会话并跳转登录。
4. 登录页不触发续期，避免循环。

外壳中的 30 秒定时续期保留，负责长时间停留场景。

## 6. 开发者门户会话

修正三点：

1. 与后台相同的路由守卫，进入工作区前完成续期。
2. `router.afterEach` 重新读取会话，登录成功跳转后顶栏立即显示用户名与退出按钮。
3. 退出时调用 `logoutSession` 撤销服务端刷新令牌，再清理本地会话；
   服务不可用时仍清理本地。

## 7. 账单页

### 7.1 添加明细

本步提交时的初步修正是前端把 `addInvoiceLine` 类型改为明细视图并在添加后按账单 ID 重拉。
随后第 73 步（058d1f1、d94b4d3）把契约反转并固定为最终形态：
**后端 `POST /invoices/{id}/lines` 直接返回添加后的完整账单 `InvoiceView`，
并在草稿阶段实时重算合计**；前端 `addInvoiceLine` 返回 `Promise<InvoiceView>`，
页面把返回值直接赋给选中的账单，不再额外请求。

按当前代码复现时以此为准，不要按本步的中间状态实现；最终契约见第 73 步教程。

### 7.2 记录付款

已付清账单的待付金额为 0，点击“记录付款”必然触发后端参数校验错误。

修正：

1. 只有 `OPEN` 且 `total > amountPaid` 时显示按钮。
2. `pay()` 对待付金额小于等于 0 直接提示，不发请求。

## 8. 列表页状态复位

1. 租户页切换租户时清空 API Key 提示、审计对象与审计列表。
2. 用量页重新查询计量项时清空 `meterId`、聚合与事件；计量项列表变化时同步清空。
3. Webhook 页加载端点时清空选中端点与投递记录；切换端点先清空旧投递。
4. 通知页只在模板不在当前列表时才重置下拉，保留用户选择。

## 9. 分页器在空页保持可见

分页器原来只在当前页有数据时渲染。总数恰好是页大小整数倍时，翻到空页后分页器消失，
用户无法返回上一页。

修正为“当前页有数据或页码大于 0”时渲染：

    <div v-if="messages.length > 0 || messagePage > 0" class="pager">

九个管理页面的分页器统一调整。

## 10. 修改的文件

    frontend/apps/hosted-checkout/src/pages/CheckoutPage.vue
    frontend/apps/admin-console/src/main.ts
    frontend/apps/admin-console/src/pages/BillingPage.vue
    frontend/apps/admin-console/src/pages/CatalogPage.vue
    frontend/apps/admin-console/src/pages/EntitlementsPage.vue
    frontend/apps/admin-console/src/pages/NotificationsPage.vue
    frontend/apps/admin-console/src/pages/PaymentsPage.vue
    frontend/apps/admin-console/src/pages/SubscriptionsPage.vue
    frontend/apps/admin-console/src/pages/TenantsPage.vue
    frontend/apps/admin-console/src/pages/UsagePage.vue
    frontend/apps/admin-console/src/pages/WebhooksPage.vue
    frontend/apps/developer-portal/src/App.vue
    frontend/apps/developer-portal/src/main.ts
    frontend/packages/api-client/src/index.ts

## 11. 执行命令

    cd frontend
    pnpm --filter @barezen/admin-console build
    pnpm --filter @barezen/developer-portal build
    pnpm --filter @barezen/hosted-checkout build
    pnpm --filter @barezen/api-client test

## 12. 预期输出

三个应用 `vue-tsc --noEmit` 与 `vite build` 均通过：

    admin-console     76 modules  built
    developer-portal  49 modules  built
    hosted-checkout   40 modules  built

API 客户端测试：

    Test Files  2 passed (2)
    Tests       11 passed (11)

后端全量：

    ./mvnw verify
    total tests=405 failures=0 errors=0

## 13. 手工验证

1. 用支付宝或 Stripe 完成支付并回跳，页面自动显示成功，无需再次点击。
2. 回调延迟时停在“支付结果确认中”，回调到达后自动变为成功。
3. 回跳后渠道保持原值，不再出现“结账会话已过期”。
4. 微信支付离开页面后，网络面板不再持续出现支付请求。
5. 生产环境结账页不显示手工渠道。
6. 访问令牌过期后刷新管理后台，页面直接加载成功，不出现首屏 401。
7. 开发者门户登录后顶栏立即显示用户名；退出后服务端刷新令牌失效。
8. 账单添加明细后详情面板保留并显示新明细；已付清账单不显示“记录付款”。
9. 切换租户后不再看到上一租户的 API Key 与审计记录。
10. 翻到空页后分页器仍可见，可以返回上一页。

## 14. 设计取舍

1. 回跳自动确认依赖服务端同步支付状态，不信任前端 `paid=1`。前端只是触发同步，
   最终状态以支付服务查询渠道的结果为准。
2. 轮询间隔保持 3 秒，没有加退避。支付页生命周期短，固定间隔更易理解；
   后续可加最大轮询次数与指数退避。
3. 续期放在路由守卫而不是请求拦截器。改动小、覆盖首屏；请求级 401 重试留到后续。
4. 分页器尚未读取 `X-Total-Count`，末页判断仍按当前页条数。空页保持可见是当前最小修复，
   总数接入统一客户端后再精确禁用下一页。
5. 手工渠道只按环境显示，不根据支付服务实际注册的渠道动态渲染。渠道列表接口留到后续。

## 15. 对应提交

    29ee4a7 fix: 修正结账回跳与前端会话状态
    0b4976d docs: 修正支付与分页相关说明
