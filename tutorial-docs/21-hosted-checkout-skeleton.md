# 第 21 步：添加托管结账骨架

> 本步只完成服务骨架，不是完整业务实现。结账会话 API 尚未实现，页面只显示明确的「尚未接入」状态。

## 1. 本步目标

1. 新增 `frontend/apps/hosted-checkout`：Vue 3 + Vite + Vue Router，独立结账布局。
2. 路由 `/checkout/:sessionId?`，Session ID 格式校验（字母数字与连字符，8-64 位）。
3. 状态优先级：环境 Loading -> 环境 Error（带重试）-> Session 无效 -> 尚未接入。
4. 合法 Session 只显示「结账会话尚未接入」，不伪造商品、金额或支付结果。
5. 不收集卡号、CVV 或任何支付敏感信息。
6. Playwright 冒烟：无效 Session、尚未接入状态、360px 无横向溢出。

## 2. 非目标

1. 不实现支付会话 API 的对接（后端尚未提供）。
2. 不显示任何价格或商品信息。
3. 不实现支付方式选择、支付处理中或结果页。

## 3. 前置条件

1. 已完成第 01 至 20 步。
2. 在 `frontend/` 目录执行 pnpm 命令。

## 4. 新增或修改的文件

```text
frontend/
├── playwright.config.ts                        修改：加 hosted-checkout 项目
├── tests/e2e/hosted-checkout.spec.ts           新增
└── apps/hosted-checkout/
    ├── package.json
    ├── vite.config.ts
    ├── tsconfig.json
    ├── index.html
    └── src/
        ├── main.ts
        ├── App.vue
        ├── env.d.ts
        ├── styles/app.css
        └── pages/CheckoutPage.vue

tutorial-docs/
├── 21-hosted-checkout-skeleton.md              新增
├── README.md                                   更新步骤索引
└── COMMIT_LEDGER.md                            更新第 21 步状态
```

## 5. 执行命令

### 5.1 结账布局

`App.vue` 只有一个居中的内容壳，没有侧边栏与后台导航。
页面标题「BareZen 安全结账」，错误提示与返回入口清晰。

### 5.2 Session 校验

```ts
const sessionId = computed(() => {
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (!value) return null;
  return /^[A-Za-z0-9_-]{8,64}$/.test(value) ? value : null;
});
```

无效或缺失时显示「Session 无效或已过期」，不显示价格。

### 5.3 端口与冒烟

```text
dev / preview 端口：5132
```

冒烟断言允许两种合法渲染：网关未启动时的「结账环境加载失败」与
网关可用时的「Session 无效或已过期」/「结账会话尚未接入」。
两种情况下都断言页面不出现价格文本和卡号输入框。

### 5.4 构建与测试

```bash
pnpm --dir frontend --filter @barezen/hosted-checkout build
pnpm --dir frontend exec playwright test
```

## 6. 预期输出

构建：

```text
dist/index.html                  0.40 kB
dist/assets/index-*.css          2.84 kB
dist/assets/index-*.js          95.25 kB
✓ built in <毫秒>
```

冒烟：

```text
6 passed (4.1s) / 12 skipped
```

## 7. 验证命令

```bash
pnpm --dir frontend --filter @barezen/hosted-checkout build
pnpm --dir frontend exec playwright test
```

## 8. 常见问题

**冒烟测试失败，页面显示「结账环境加载失败」。**
网关未启动时的合法状态。测试用 `.or()` 同时接受两种渲染；
如果希望看到「尚未接入」状态，先启动网关。

**页面出现了价格。**
这是禁止行为。结账页只允许展示服务端确认的数据；
骨架阶段没有支付会话 API，任何价格都是伪造。

**为什么没有 44px 触控区域断言。**
本步没有主操作按钮（不能有无行为按钮），业务阶段添加支付按钮时
补充触控区域断言。

## 9. 提交说明

```text
提交说明：feat: 添加托管结账骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加托管结账骨架
    1de3786
