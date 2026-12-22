# 第 184 步：依赖漏洞扫描改为阻断并审计前端依赖

审计 A-030：后端 `dependency-check` 步骤设置了 `continue-on-error: true`，
`--failOnCVSS 11` 永远不可能触发失败（CVSS 上限 10），action 还指向可变的
`@main`；前端 CI 只跑 install/build/test/e2e，没有任何依赖漏洞审计，
仓库也没有 Dependabot 配置。

## 1. CI 与依赖升级

1. `dependency-check/Dependency-Check_Action` 固定到提交
   `1e54355a8b4c8abaa8cc7d0b70aa655a3bb15a6c`，删除 `continue-on-error`，
   `--failOnCVSS` 改为 9。
2. 前端 job 在安装依赖后执行 `pnpm audit --audit-level=high`。
3. 新增 `.github/dependabot.yml`，每周检查 Maven、前端 npm 与 GitHub Actions 更新。
4. 为让前端审计真正通过，同时修复现有高危依赖：
   - 所有 workspace 的 `vitest` 从 `^3.0.5` 升到 `^5.1.2`（移除含 critical
     漏洞的 `tinypool 1.1.1`）；
   - `apps/admin-console` 的 `jsdom` 从 `^26.0.0` 升到 `^31.3.0`（移除含 high
     漏洞的 `parse5 7.3.0`）；
   - `pnpm-workspace.yaml` 增加 `overrides.vite = 6.4.6`，让 vitepress 内嵌的
     `vite 5.4.21` 统一到已修复版本。

升级前 `pnpm audit` 报告 18 个漏洞（3 critical、2 high）；升级后只剩 2 个
moderate，`--audit-level=high` 返回 0。

## 2. 验证

    export PATH=/home/lin/.nvm/versions/node/v24.15.0/bin:$PATH
    cd frontend
    pnpm install
    pnpm audit --audit-level=high
    pnpm typecheck
    pnpm test
    pnpm build

`pnpm audit --audit-level=high` 退出码 0（仅剩 2 个 moderate）；typecheck 全部通过；
admin-console 4 个、hosted-checkout 9 个单元测试通过；四个应用与文档站构建成功。
另外用 PyYAML 解析 `.github/workflows/ci.yml` 与 `.github/dependabot.yml` 通过。

## 3. 文件

    .github/workflows/ci.yml
    .github/dependabot.yml
    frontend/pnpm-workspace.yaml
    frontend/pnpm-lock.yaml
    frontend/apps/admin-console/package.json
    frontend/apps/developer-portal/package.json
    frontend/apps/docs/package.json
    frontend/apps/hosted-checkout/package.json
    frontend/packages/api-client/package.json
    frontend/packages/shared-types/package.json
    frontend/packages/shared-utils/package.json
    frontend/packages/ui/package.json

## 4. 对应提交

- ci: 依赖漏洞扫描改为阻断并审计前端依赖
