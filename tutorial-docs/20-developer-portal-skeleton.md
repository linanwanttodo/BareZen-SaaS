# 第 20 步：添加开发者门户骨架

> 本步只完成服务骨架，不是完整业务实现。只有工作区与文档入口，不创建业务页面。

## 1. 本步目标

1. 新增 `frontend/apps/developer-portal`：Vue 3 + Vite + Vue Router。
2. Workspace 布局：侧边导航、环境选择区、内容区与文档入口。
3. 环境切换读取真实的平台环境端点；只有开发环境时只显示一个真实选项。
4. 展示 API Base 与文档地址；`/docs` 在新标签页打开文档站。
5. Playwright 冒烟：两个页面可访问，移动端 360px 不横向溢出。

## 2. 非目标

1. 不实现注册登录、应用管理、API Key 管理。
2. 不展示或伪造 API Key、密钥和租户业务数据。
3. 不创建产品、套餐、订阅等业务页面。

## 3. 前置条件

1. 已完成第 01 至 19 步。
2. 在 `frontend/` 目录执行 pnpm 命令。

## 4. 新增或修改的文件

```text
frontend/
├── playwright.config.ts                        修改：加 developer-portal 项目
├── tests/e2e/developer-portal.spec.ts          新增
└── apps/developer-portal/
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
            ├── WorkspacePage.vue
            └── DocsPage.vue

tutorial-docs/
├── 20-developer-portal-skeleton.md             新增
├── README.md                                   更新步骤索引
└── COMMIT_LEDGER.md                            更新第 20 步状态
```

## 5. 执行命令

### 5.1 布局与环境

`App.vue` 组合侧边导航与环境选择器。环境数据来自
`GET /platform-api/v1/system/environment`；加载失败时环境选择区显示 Error 与重试，
`main` 区域的内容页也各自处理 Loading/Empty/Error。

环境选择器使用原生 `select` 并绑定 `label`，键盘可操作；
只有开发环境时选项只有一个真实值，不伪造多环境。

### 5.2 端口与路由

```text
dev / preview 端口：5131
路由：/workspace 与 /docs
```

### 5.3 Playwright

1. 两个页面 `h1` 与非空 `main` 断言。
2. 360px 视口下 `body.scrollWidth <= clientWidth`（无横向溢出）。
3. 每个 spec 用 `test.skip` 限定自己的 project，避免交叉运行误报。

### 5.4 构建与测试

```bash
pnpm --dir frontend --filter @barezen/developer-portal build
pnpm --dir frontend exec playwright test
```

## 6. 预期输出

构建：

```text
dist/index.html                  0.41 kB
dist/assets/index-*.css          6.04 kB
dist/assets/index-*.js          99.56 kB
✓ built in <毫秒>
```

冒烟：

```text
✓  1 [admin-console] › admin-console.spec.ts:9:1
✓  2 [developer-portal] › developer-portal.spec.ts:8:1
✓  6 [developer-portal] › developer-portal.spec.ts:21:1
3 skipped / 3 passed
```

## 7. 验证命令

```bash
pnpm --dir frontend --filter @barezen/developer-portal build
pnpm --dir frontend exec playwright test
```

## 8. 常见问题

**冒烟测试把另一个应用的 spec 也跑了。**
Playwright 默认每个 project 运行所有 testDir 下的用例。
在 spec 内用 `test.skip(test.info().project.name !== "<project>")` 限定，
或把 spec 放到各 project 的独立 testDir。

**环境选择器显示加载失败。**
网关未启动时预期如此；启动网关后重试按钮可用。

**360px 出现横向滚动。**
检查根元素与表格/代码块是否设置了 `max-width: 100%` 与 `overflow-wrap: break-word`。

## 9. 提交说明

```text
提交说明：feat: 添加开发者门户骨架
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加开发者门户骨架
    47beb41
