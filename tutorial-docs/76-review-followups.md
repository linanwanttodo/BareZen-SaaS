# 第 76 步：复核发现修复（支付币种、续期竞态、轮询上限）

第 70-71 步提交后，复核工作流（3 个维度审查 + 逐条对抗验证，12 个代理）
确认了 9 条真实问题。文档类 3 条已在 b259ef2 修复，本步修复其余 6 条代码问题。

## 1. 支付宝回调币种是编造的（中）

**问题**：`AlipayProvider.verifyNotify` 用 `getOrDefault("currency", "CNY")` 编造币种，
而支付宝异步通知根本不携带币种。业务层严格比较币种，于是任何非 CNY 的支付宝支付
（目录允许创建 USD 价格）收到真实回调后必然 409，
钱已付但支付意图永远停在待确认。

**修复**：

1. `PaymentNotification` 新增占位币种常量与判断：

       public static final String PLACEHOLDER_CURRENCY = "*";
       public boolean isCurrencyPlaceholder() { ... }

2. 支付宝通知使用占位值；Stripe、微信继续携带真实币种。
3. `PaymentService.confirmByCallback` 拆成两条规则：渠道携带币种且不一致时 409；
   占位币种跳过币种比对，金额仍然严格相等。

## 2. 支付宝通知金额为 0 时 500（低）

**问题**：`total_amount=0.00` 能通过 BigDecimal 解析，
`PaymentNotification` 构造器抛出的 `IllegalArgumentException` 无人捕获，
回调返回 500 而不是约定的 400 failure。

**修复**：支付宝解析金额后增加 `amount <= 0` 检查，与微信、Stripe 一致，
不合法直接返回空，控制器回 400。

## 3. 手工渠道 fail-open（低）

**问题**：`@ConditionalOnProperty(matchIfMissing = true)` 意味着任何环境漏配
开关时手工渠道都可用。仓库自带的 compose 用 dev profile 没问题，
但任何没有 prod profile 的部署都会带着假渠道上线。

**修复**：改为 `matchIfMissing = false`（fail-closed），只有 dev profile 的
`application-dev.yml` 显式 `barezen.payments.manual.enabled: true`。

## 4. 续期竞态：路由守卫与外壳定时器并发刷新（中）

**问题**：`main.ts` 路由守卫与 `App.vue` 的 30 秒定时器各自调用 `refreshLogin`。
刷新令牌是一次性的：首次导航时守卫与 `App.onMounted` 几乎同时读同一个旧令牌，
后到的一方 401 后清除会话并把刚续期成功的用户踢回登录页。

**修复**：`auth.ts` 增加全局唯一的 `ensureRefreshed(apiBase, onInvalid)`：

    let refreshPromise: Promise<void> | null = null;
    export function ensureRefreshed(apiBase, onInvalid) {
      const session = readSession();
      if (!session || session.expiresAt - Date.now() > 120_000) return Promise.resolve();
      if (!refreshPromise) {
        refreshPromise = refreshLogin(apiBase, session.refreshToken)
          .then(saveSession).catch(clear + onInvalid).finally(reset);
      }
      return refreshPromise;
    }

路由守卫与定时器都改用它：并发时第二个调用方直接复用进行中的 Promise，
不再发出第二个刷新请求。

## 5. 通知模板下拉被翻页重置（低）

**问题**：模板翻页后 `load()` 用当前页数据检查选中编码，
不在当前页就重置为第一个模板，21 个以上模板时翻页会静默改掉用户选择。

**修复**：只在 `messageTemplate` 为空时设置默认值，翻页不重置；
初始值从硬编码 `welcome-email` 改为空。

## 6. 结账轮询无上限（低）

**问题**：3 秒轮询没有次数上限与退避，渠道长期 PENDING 时
每次 tick 都触发一次真实的渠道查询 HTTP 请求（Stripe/支付宝），
用户离开页面靠卸载钩子兜底，页面停留则无限轮询。

**修复**：轮询上限 100 次（约 5 分钟），超限停止轮询、
退出等待态并提示「确认支付超时，请稍后回到本页面重试」。

## 7. 修改的文件

    backend/services/barezen-payment-service/
    ├── src/main/java/.../provider/PaymentNotification.java
    ├── src/main/java/.../provider/AlipayProvider.java
    ├── src/main/java/.../provider/ManualPaymentProvider.java
    ├── src/main/java/.../service/PaymentService.java
    ├── src/main/resources/application-dev.yml
    ├── src/test/java/.../provider/ChannelProviderTest.java
    └── src/test/java/.../service/PaymentCallbackValidationTest.java

    frontend/apps/admin-console/src/auth.ts
    frontend/apps/admin-console/src/main.ts
    frontend/apps/admin-console/src/App.vue
    frontend/apps/admin-console/src/pages/NotificationsPage.vue
    frontend/apps/hosted-checkout/src/pages/CheckoutPage.vue

## 8. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw verify

    cd frontend
    pnpm --filter @barezen/admin-console build
    pnpm --filter @barezen/hosted-checkout build

## 9. 预期输出

后端全量 408 个测试通过，支付模块 45 个（新增占位币种两个用例）。
前端两个应用构建通过。

## 10. 手工验证

1. 用 dev 启动支付服务，手工渠道可用；不带 dev profile 启动则不可用。
2. 非 CNY 意图收到支付宝回调后正常确认成功（不再因编造币种 409）。
3. 管理后台把访问令牌耗到 120 秒内刷新页面，只出现一次 /auth/refresh 请求。
4. 模板超过 20 个时翻页，消息模板下拉保持用户选择。
5. 微信/渠道支付停留在 PENDING 超过约 5 分钟，页面停止轮询并显示超时提示。

## 11. 对应提交

    b6f0472 fix: 回调币种占位与手工渠道默认关闭
    d81dce3 fix: 会话续期去重与轮询上限
