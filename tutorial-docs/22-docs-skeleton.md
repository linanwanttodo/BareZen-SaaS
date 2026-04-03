# 第 22 步：添加文档站与 OpenAPI

> 本步只搭建文档站与 API 参考页，只描述已经存在的平台端点，不编写未实现业务的文档。

## 1. 本步目标

1. 新增 `frontend/apps/docs`：VitePress 文档站，端口 5176。
2. 编写概览、架构、平台 API 参考三个页面。
3. 新增 `openapi/platform-api.yaml`，只包含已实现的两个平台端点。
4. 使用本地 `@scalar/api-reference` 依赖渲染 OpenAPI，不加载远程 CDN。
5. 文档站与 API 参考页一次构建输出到同一个 `dist` 目录。
6. 类型检查、静态构建、页面访问全部验证通过。

## 2. 非目标

1. 不编写业务 API 文档（产品、订阅、支付等尚未实现）。
2. 不接入 CI 自动部署。
3. 不添加搜索服务、评论、多语言切换。
4. 不把 Scalar 组件嵌进 Markdown 页面（原因见第 8 节）。

## 3. 前置条件

1. 已完成第 01 至 21 步。
2. 在 `frontend/` 目录执行 pnpm 命令。

## 4. 新增或修改的文件

```text
frontend/
├── pnpm-workspace.yaml                         修改：允许 vue-demi 构建脚本
├── pnpm-lock.yaml                              修改：安装文档站依赖
└── apps/docs/
    ├── package.json                            新增
    ├── tsconfig.json                           新增
    ├── .gitignore                              新增
    ├── .vitepress/config.mts                   新增
    ├── docs/index.md                           新增
    ├── docs/architecture.md                    新增
    ├── docs/api-reference.md                   新增
    ├── openapi/platform-api.yaml               新增
    ├── public/favicon.svg                      新增
    ├── reference/index.html                    新增
    └── vite.reference.config.ts                新增

tutorial-docs/
├── 22-docs-skeleton.md                         新增
├── README.md                                   更新步骤索引
└── COMMIT_LEDGER.md                            更新第 22 步状态
```

## 5. 执行命令

### 5.1 安装依赖

```bash
pnpm --dir frontend --filter @barezen/docs install
```

`@scalar/api-reference` 依赖 `vue-demi`，pnpm 12 默认拦截安装脚本，
在 `pnpm-workspace.yaml` 中显式允许：

```yaml
allowBuilds:
  esbuild: true
  vue-demi: true
```

### 5.2 文档站配置

`srcDir` 指向 `docs/`，`.vitepress` 放在应用根目录，页面地址保持根路径：

```ts
export default defineConfig({
  lang: "zh-CN",
  srcDir: "docs",
  title: "BareZen-SaaS 文档",
  themeConfig: {
    nav: [
      { text: "概览", link: "/" },
      { text: "架构", link: "/architecture" },
      { text: "API 参考", link: "/api-reference" },
    ],
  },
});
```

`vite.publicDir` 使用绝对路径，避免相对解析落到 `docs/public`。

### 5.3 OpenAPI 与 Scalar 参考页

OpenAPI 只写两个真实端点：

```text
GET /platform-api/v1/system/services
GET /platform-api/v1/system/environment
```

字段名与后端 Jackson 默认输出一致（camelCase），响应统一为 `{ data, error }`。

参考页是独立静态页，用本地依赖渲染：

```js
import { createApiReference } from "@scalar/api-reference";

createApiReference(document.getElementById("api-reference"), {
  url: "platform-api.yaml",
});
```

`vite.reference.config.ts` 把 `openapi/` 作为 `publicDir`，产物直接写入
`.vitepress/dist/reference`，部署时只有一个目录：

```ts
export default defineConfig({
  root: "reference",
  base: "/reference/",
  publicDir: fileURLToPath(new URL("./openapi", import.meta.url)),
  build: { outDir: "../.vitepress/dist/reference", emptyOutDir: true },
});
```

### 5.4 构建与验证

```bash
pnpm --dir frontend/apps/docs typecheck
pnpm --dir frontend/apps/docs build
pnpm --dir frontend/apps/docs preview
```

## 6. 预期输出

类型检查无输出即通过。构建：

```text
vitepress v1.6.4
build complete in 2.07s.

../.vitepress/dist/reference/assets/index-*.js  3,654.69 kB │ gzip: 1,107.18 kB
✓ built in 10.29s
```

产物：

```text
.vitepress/dist/
├── index.html
├── architecture.html
├── api-reference.html
├── 404.html
├── favicon.svg
├── assets/
└── reference/
    ├── index.html
    ├── platform-api.yaml
    └── assets/
```

预览服务下逐个请求：

```text
/                          -> 200
/api-reference.html        -> 200
/architecture.html         -> 200
/reference/index.html      -> 200
/reference/platform-api.yaml -> 200
```

## 7. 验证命令

```bash
pnpm --dir frontend/apps/docs typecheck
pnpm --dir frontend/apps/docs build
test -f frontend/apps/docs/.vitepress/dist/index.html
test -f frontend/apps/docs/.vitepress/dist/reference/index.html
test -f frontend/apps/docs/.vitepress/dist/reference/platform-api.yaml
```

启动预览后访问 `http://127.0.0.1:5176/`、`/api-reference.html` 与
`/reference/index.html`，确认页面能打开、参考页显示两个端点。

## 8. 常见问题

**在 Markdown 里写 `<ApiReference />` 组件，构建时报 `Maximum call stack size exceeded`。**
VitePress 在服务端渲染阶段解析 Markdown 中的自定义组件标签，
Scalar 的组件在这个渲染路径下会递归导致栈溢出，换成最小组件同样复现。
本步改用独立静态页，Markdown 页面只放说明文字和一个普通 `<a>` 链接，
构建稳定，参考页功能不受影响。

**Markdown 链接 `/reference/index.html` 被判为死链。**
VitePress 死链检查会把链接当作文档页面解析。参考页不属于文档页面，
改用原始 HTML `<a>` 标签即可跳过该检查。

**页面被输出到 `/docs/` 前缀下。**
`.vitepress` 目录位置决定站点根目录，`srcDir` 决定 Markdown 目录。
把 `.vitepress` 放在应用根目录、`srcDir` 设为 `docs`，页面地址才是根路径。

**`publicDir` 设置了但静态文件没有复制。**
`vite.publicDir` 的相对路径按站点根目录解析。用
`fileURLToPath(new URL("../public", import.meta.url))` 给出绝对路径。

## 9. 提交说明

```text
提交说明：docs: 添加文档站与 OpenAPI
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    docs: 添加文档站与 OpenAPI
    7805418
