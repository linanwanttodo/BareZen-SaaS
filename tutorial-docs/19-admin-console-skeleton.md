# 第 19 步：添加管理后台骨架

> 本步只完成服务骨架，不是完整业务实现。只有仪表盘与系统服务两个真实页面，不创建业务菜单。

## 1. 本步目标

1. 新增 `frontend/apps/admin-console`：Vue 3 + Vite + Vue Router + TypeScript。
2. 应用外壳：侧边栏、顶栏、内容区；导航只有两个真实页面。
3. `/dashboard`：展示真实的平台环境与运行中服务汇总，数据来自网关。
4. `/system/services`：展示真实服务名、三态状态与检查时间，窄屏转卡片。
5. 完整的 Loading/Empty/Error 状态；dev 环境显示认证关闭提示。
6. Playwright 冒烟：两个页面可访问、无空白页、导航只有两个入口。

## 2. 非目标

1. 不创建租户、用户、账单等尚未实现的菜单。
2. 不实现登录；认证未接入前不伪造登录态。
3. 不展示 Nacos IP、端口、实例 ID 或数据库信息。
4. 不使用 Element Plus（本步只依赖共享包与 Vue 生态）。

## 3. 前置条件

1. 已完成第 01 至 18 步。
2. 在 `frontend/` 目录执行 pnpm 命令。

## 4. 新增或修改的文件

```text
frontend/
├── package.json                                修改：加 Playwright
├── playwright.config.ts                        新增
├── tests/e2e/admin-console.spec.ts             新增
└── apps/admin-console/
    ├── package.json
    ├── vite.config.ts
    ├── tsconfig.json
    ├── index.html
    └── src/
        ├── main.ts
        ├── App.vue
        ├── env.d.ts
        ├── styles/app.css
        └── pages/
            ├── DashboardPage.vue
            └── ServicesPage.vue

tutorial-docs/
├── 19-admin-console-skeleton.md                新增
├── README.md                                   更新步骤索引
└── COMMIT_LEDGER.md                            更新第 19 步状态
```

## 5. 执行命令

### 5.1 页面数据来源

两个页面都通过 `@barezen/api-client` 请求网关：

```text
GET /platform-api/v1/system/environment   环境、API 地址、文档地址
GET /platform-api/v1/system/services      服务状态聚合
```

开发代理在 `vite.config.ts` 中把 `/platform-api` 转发到 `http://127.0.0.1:8080`。
网关不可用时页面显示 Error 与重试按钮，不用假数据填充。

### 5.2 布局与响应式

侧边栏 220px，窄屏（小于 720px）折叠为顶部横向导航；
服务表格在窄屏转为卡片列表，`td::before` 显示字段名。
焦点样式统一由 `:focus-visible` 提供。

### 5.3 本地端口

```text
dev / preview 端口：5130
```

开发端口避开 5173：本机 5173 可能被其他项目占用，端口冲突不是本项目要解决的问题。

### 5.4 Playwright 冒烟

`playwright.config.ts` 启动 `vite preview` 后验证：

1. `/dashboard` 与 `/system/services` 的 `h1` 标题正确。
2. `main` 不为空（错误状态也算渲染成功）。
3. 导航链接恰好 2 个，不存在业务菜单。

### 5.5 构建与测试

```bash
pnpm --dir frontend install
pnpm --dir frontend --filter @barezen/admin-console build
pnpm --dir frontend exec playwright test
```

## 6. 预期输出

构建：

```text
dist/index.html                  0.41 kB
dist/assets/index-*.css          7.15 kB
dist/assets/index-*.js          98.79 kB
✓ built in <毫秒>
```

冒烟：

```text
✓  1 [admin-console] › tests/e2e/admin-console.spec.ts:9:1 › 管理后台渲染两个页面且无空白页
  1 passed
```

## 7. 验证命令

```bash
pnpm --dir frontend --filter @barezen/admin-console build
pnpm --dir frontend exec playwright test
```

## 8. 常见问题

**冒烟测试打开的是另一个项目的页面。**
本机 5173 被其他项目占用时，`reuseExistingServer: true` 会复用它。本项目固定使用 5130，
且 `reuseExistingServer: false`，避免测试到错误的应用。

**`Cannot find module 'node:url'`。**
Vite 配置使用 Node API，需要 `@types/node` 开发依赖。

**页面显示「未知」环境或 Error。**
网关未启动时这是预期行为。启动网关后刷新即显示真实数据；
不要为消除 Error 状态而伪造数据。

**Playwright 浏览器未安装。**
执行 `pnpm --dir frontend exec playwright install chromium`。

## 9. 提交说明

```text
提交说明：feat: 添加管理后台骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加管理后台骨架
    1152084
