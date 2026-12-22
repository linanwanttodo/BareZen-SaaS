# 第 193 步：前端接入 ESLint 并纳入 CI

审计 A-060：前端 CI 只有构建、单元测试与端到端冒烟，类型检查已在 CI 中，
但 `@barezen/eslint-config` 没有任何消费脚本或 lint 步骤，ESLint 依赖也没有安装，
代码风格与常见错误无法在 CI 暴露。

## 1. 改动

1. 根工作区安装并声明 ESLint 工具链：`eslint`、`@eslint/js`、
   `typescript-eslint`、`eslint-plugin-vue`、`vue-eslint-parser`、`globals`，
   并把 `@barezen/eslint-config` 链接为工作区依赖。
2. 新增 `frontend/eslint.config.mjs`（Flat Config）：
   - 推荐 JS/TS 规则与 Vue essential 规则；
   - `.vue` 使用 `vue-eslint-parser` 并以 `typescript-eslint` 解析
     `<script lang="ts">`；
   - 合并 `@barezen/eslint-config` 的共享规则（`no-console`、`eqeqeq`、
     `prefer-const`）；
   - 忽略 `dist`、`.vitepress` 构建产物、测试报告与覆盖率目录。
3. 根 `package.json` 增加 `lint` 脚本：`eslint . --max-warnings=0`；
   `.github/workflows/ci.yml` 前端任务在类型检查前执行 `pnpm lint`。
4. 修复首次 lint 暴露的问题：两个 `auth.ts` 中 `outcome` 的多余初始赋值、
   `shared-utils` 中 `payload` 的多余初始赋值、开发者门户资源页未使用的导入。

## 2. 验证

    export PATH=/home/lin/.nvm/versions/node/v24.15.0/bin:$PATH
    cd frontend
    pnpm lint
    pnpm -r typecheck
    pnpm -r test
    pnpm build
    pnpm audit --audit-level=high

结果：lint 0 错误 0 警告；全部工作区类型检查、单元测试与构建通过；
依赖审计仅剩 2 个 moderate 级问题（未达到 high 阻断阈值）。

## 3. 文件

    frontend/eslint.config.mjs
    frontend/package.json
    frontend/pnpm-lock.yaml
    frontend/apps/admin-console/src/auth.ts
    frontend/apps/developer-portal/src/auth.ts
    frontend/apps/developer-portal/src/pages/ResourcesPage.vue
    frontend/packages/shared-utils/src/index.ts
    .github/workflows/ci.yml

## 4. 对应提交

- ci: 前端接入 ESLint 并纳入持续集成
