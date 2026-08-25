# 第 125 步：管理台外壳重构与移动端修复

上线体检与使用反馈：旧外壳是纯文字侧边栏，页面多时不易扫读；顶栏与侧边栏
重复展示用户名；登录页只有一个小图标；仪表盘切换租户时整块内容替换造成屏闪；
文档站 API 参考页打包后丢失样式。本步重构外壳并修复上述问题。

## 1. 应用外壳

1. 侧边栏改为图标导航：每个页面一个 Lucide 图标（`@lucide/vue`），业务与系统
   分组保持不变；顶栏左侧提供折叠按钮，收起后宽度 64px，状态存 sessionStorage。
2. 侧边栏底部改为账户菜单：头像、显示名与角色（ADMIN/PLATFORM_ADMIN 显示
   「平台管理员」，其余角色原样展示），展开后提供退出动作；Esc 或路由切换关闭。
3. 顶栏只保留折叠按钮、当前页面标题（路由 `meta.title`）、环境徽章、
   dev 提示与文档入口；文档链接来自 `/system/environment` 的 `docsUrl`。
4. 布局改为 `height: 100vh`，内容区 `overflow-y: auto` 独立滚动；
   窄屏（<=900px）侧边栏固定为图标栏，隐藏文字与账户信息。

## 2. 登录页

1. 左侧改为整幅视觉图（`public/login-visual.png`）加品牌说明，
   右侧为登录表单；窄屏隐藏视觉区，表单占满整行。
2. 表单行为不变：只提交真实登录接口，失败显示统一错误，不伪造成功。

## 3. 仪表盘

1. 切换指标租户时保留旧数据，只做局部加载态与错误提示；
   用递增序号丢弃过期响应，旧响应不会覆盖新选择。
2. 业务指标与趋势区块各自独立容错，一个接口失败不影响另一块。
3. `section-head` 在窄屏换行，租户选择器占满整行，select 取消 200px 最小宽。

## 4. 其他修复

1. 趋势图日期标签改为「从最后一天向前每 N 个取一个」，保证最新日期始终显示。
2. 文档站 API 参考页显式引入 `@scalar/api-reference/style.css`：
   打包后的 JS 不内联 CSS，缺少该行页面只剩无样式骨架。
3. 图标依赖使用 `@lucide/vue`（`lucide-vue-next` 已被官方废弃）。
4. 移动端顶栏文字加 `white-space: nowrap`，dev 长提示在窄屏隐藏。
5. 全页面响应式审计：用脚本在 390/500/620/760/900/1440 六档宽度遍历全部
   13 个页面，横向溢出均为 0；再用高度阈值检测竖排文字，修复两处：
   - 用户页表格窄屏转为卡片（与其他页面同一套 data-label 约定），
     「角色与登录记录」按钮不再被压成竖排；
   - 全局按钮 `white-space: nowrap`，页头允许换行，刷新按钮在 390px
     换到标题下一行而非被压缩。

## 5. 文件

    frontend/apps/admin-console/package.json
    frontend/apps/admin-console/public/logo.png
    frontend/apps/admin-console/public/login-visual.png
    frontend/apps/admin-console/src/App.vue
    frontend/apps/admin-console/src/main.ts
    frontend/apps/admin-console/src/pages/LoginPage.vue
    frontend/apps/admin-console/src/pages/DashboardPage.vue
    frontend/apps/admin-console/src/components/TrendBars.vue
    frontend/apps/admin-console/src/components/TrendLine.vue
    frontend/apps/admin-console/src/styles/app.css
    frontend/packages/ui/src/styles/tokens.css
    frontend/apps/docs/reference/index.html
    frontend/pnpm-lock.yaml

## 6. 验证

    cd frontend
    pnpm install --frozen-lockfile
    pnpm --filter @barezen/admin-console typecheck
    pnpm --filter @barezen/admin-console test
    pnpm --filter @barezen/admin-console build
    pnpm --filter @barezen/docs build:reference
    pnpm test:e2e

结果：类型检查通过；单测 4 个通过；构建成功；参考页构建成功；
端到端 8 通过、0 失败。

人工核验（Playwright，390x844 与 1440x960）：

1. 桌面端：侧边栏 236px、收起 64px，账户菜单展开/退出正常，控制台无错误。
2. 移动端：顶栏「仪表盘」「文档」单行显示，dev 提示隐藏；
   「业务指标」标题单行，租户选择器整行；横向溢出 0px。
3. 趋势图 x 轴最后一个日期始终为当天。

## 7. 复现步骤

1. 启动后端与前端开发服务：

        bash scripts/up.sh
        cd frontend && pnpm install --frozen-lockfile
        pnpm --filter @barezen/admin-console dev

2. 浏览器打开 http://127.0.0.1:5130，用 README 中的演示账号登录。
3. DevTools 响应式模式依次切到 390 / 500 / 620 / 760 / 900 / 1440 宽度，
   逐页打开 13 个页面，确认：
   - 页面无横向滚动条（`document.documentElement.scrollWidth` 等于 `clientWidth`）；
   - 标题、按钮、表格操作链接均为横排，不出现单字竖排；
   - 390px 下用户页表格转为「标签: 值」卡片，刷新按钮在标题下方一行。
4. 对照本教程第 6 节的自动化命令与输出，结果应一致。

## 8. 对应提交

| 提交 | 说明 |
|---|---|
| e92bdb2 | feat: 管理台外壳改为图标导航并修复移动端布局 |
| 76c7d41 | docs: 补充管理台外壳教程 |
| （本教程提交） | docs: 补充管理台外壳修改记录 |
