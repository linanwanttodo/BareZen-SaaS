# 第 18 步：添加前端工作区与共享包

> 本步只完成 pnpm Workspace、设计 Token 和共享包，不创建任何前端应用页面。

## 1. 本步目标

1. 建立 `frontend/` pnpm Workspace。
2. 建立共享包：`shared-types`、`shared-utils`、`api-client`、`ui`、`eslint-config`。
3. 共享设计 Token（颜色、字体、间距、圆角），中性色为主、蓝色单一强调色。
4. 共享状态组件：状态徽标、加载/空/错误状态（错误状态带重试按钮）。
5. `api-client` 只封装已存在的 `/platform-api/v1` 端点，包含错误处理测试。

## 2. 非目标

1. 不创建 admin-console、developer-portal、hosted-checkout、docs 应用，第 19-22 步再建。
2. 不引入 Element Plus、VitePress、Scalar、Playwright。
3. 不伪造任何业务数据或业务页面。
4. 前端不进入 Maven Reactor。

## 3. 前置条件

1. 已完成第 01 至 17 步。
2. Node.js 24.15.0 与 pnpm 12.21.0：

```bash
node --version
pnpm --version
```

## 4. 新增或修改的文件

```text
frontend/
├── package.json                    工作区脚本
├── pnpm-workspace.yaml             工作区成员与 allowBuilds
├── pnpm-lock.yaml                  锁定版本（由 pnpm install 生成）
├── .npmrc                          注册表配置
├── .gitignore                      忽略 node_modules、dist
└── packages/
    ├── shared-types/               平台 API 类型
    ├── shared-utils/               统一请求与错误解包
    ├── api-client/                 平台状态与环境 API + 测试
    ├── ui/                         设计 Token 与共享组件
    └── eslint-config/              共享规则

tutorial-docs/
├── 18-frontend-workspace.md        新增
├── README.md                       更新步骤索引
└── COMMIT_LEDGER.md                更新第 18 步状态
```

## 5. 执行命令

### 5.1 初始化工作区

`pnpm-workspace.yaml`：

```yaml
packages:
  - "apps/*"
  - "packages/*"

allowBuilds:
  esbuild: true
```

pnpm 12 要求显式允许 esbuild 执行安装脚本，否则 `pnpm install` 以
`ERR_PNPM_IGNORED_BUILDS` 退出。该配置写在 `pnpm-workspace.yaml`，
不再写在 `package.json` 的 `pnpm` 字段（pnpm 12 已不再读取该字段）。

### 5.2 共享类型

`shared-types` 定义与后端一致的类型：`PlatformServiceStatus`、
`ServiceStatusItem`、`ServiceStatusResponse`、`PlatformEnvironmentResponse`、
`ApiError`、`ApiResponse<T>`。

### 5.3 共享请求

`shared-utils` 的 `fetchPlatformApi<T>`：

1. 只接受 2xx 响应，非 2xx 抛出 `HTTP <status>`。
2. 错误载荷转换为 `PlatformApiError`。
3. `data` 为空时抛错，不返回假数据。

### 5.4 共享 UI

`ui` 包提供：

1. `tokens.css`：颜色、字体、间距、圆角变量。中性色为主，
   蓝色是唯一交互强调色；无渐变、无玻璃拟态、无装饰动画。
2. `StatusBadge`：三种状态色，文字与后端枚举一致。
3. `StateBlock`：loading/empty/error 三态，error 带重试按钮，
   通过 `retry` 事件交给页面绑定真实逻辑。

### 5.5 安装、构建与测试

```bash
pnpm install
pnpm build
pnpm test
```

## 6. 预期输出

`pnpm install`：

```text
Done in <秒> using pnpm v12.21.0
```

`pnpm build`：

```text
packages/ui build: dist/barezen-ui.css  1.55 kB
packages/ui build: dist/barezen-ui.js   1.99 kB
packages/ui build: Done
```

`pnpm test`：

```text
Test Files  1 passed (1)
     Tests  3 passed (3)
```

## 7. 验证命令

```bash
pnpm --dir frontend install --frozen-lockfile
pnpm --dir frontend build
pnpm --dir frontend test
```

## 8. 常见问题

**`pnpm install` 报 `ERR_PNPM_IGNORED_BUILDS`。**
在 `pnpm-workspace.yaml` 中添加 `allowBuilds: esbuild: true`。
只放在 `package.json` 的 `pnpm` 字段对 pnpm 12 无效。

**workspace 包之间解析失败。**
依赖必须用 `workspace:*` 协议声明，例如
`"@barezen/shared-types": "workspace:*"`。

**`--frozen-lockfile` 失败。**
先运行 `pnpm install` 更新 `pnpm-lock.yaml` 并提交，再使用 frozen 模式。

**UI 包构建产物里包含 Vue。**
`vite.config.ts` 的 `rollupOptions.external` 需要排除 `vue`，
运行时由宿主应用提供。

## 9. 提交说明

```text
提交说明：build: 添加前端工作区与共享包
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    build: 添加前端工作区与共享包
    df2784e
