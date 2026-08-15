# 第 116 步：管理台界面按控制台分层重做

第 115 步之后功能已补齐，但界面层次偏平：整块深色侧栏、纯白表格、单一蓝色按钮，
缺少控制台产品常见的信息层次。本步参考开源渗透测试平台 ARTEX 的界面语言
（白底分组侧栏、统计卡片、软底色状态胶囊、近黑色主按钮、无外框细线表格），
重做共享设计 Token 与管理台样式。仅改样式，不改数据与交互。

## 1. 设计 Token

`tokens.css` 重新定义层次与色彩：

1. 表面：页面底 `#f5f6f8`、卡片白、内嵌浅灰 `#f7f8fa`、芯片底 `#f1f3f6`。
2. 侧栏改为白底 + 右侧细边框，导航项文字 `#3f4653`，选中为浅灰底，
   分组标题为 12px 灰字。
3. 文本三级：`#16181d` / `#5c6470` / `#9aa1ae`。
4. 主按钮改为近黑色 `#1a1d23`，链接仍用蓝色 `#2b6ef6`。
5. 状态色配套软底：成功 `#e7f6ec`、失败 `#fdecec`、警告 `#fdf6e3`。
6. 卡片默认无阴影，只有浮层使用轻阴影；新增胶囊圆角与布局尺寸变量。

## 2. 状态展示

`StatusLabel` 与 `StatusBadge` 改为软底胶囊：小圆点 + 文字，颜色按状态族
（正向、负向、警告、中性）归并，未登记的状态自动落到中性灰，避免出现无样式
的裸文字。

## 3. 管理台外壳

1. 侧栏白底分组：业务组与系统组，底部显示当前用户头像与名称。
2. 顶栏显示环境名与 dev 提示胶囊，右侧用户与退出。
3. 内容区限制最大宽度 1440px，底部留白；窄屏下侧栏折叠为横向滚动导航。

## 4. 页面公共样式

`app.css` 统一页面级组件：

1. `page-header`：标题与说明分行，右侧可放操作。
2. `summary-card`：小标签 + 22px 数字，用于仪表盘与服务页统计。
3. `toolbar`：白底卡片式内联表单，标签 12px 灰字，输入高 32px。
4. 主按钮近黑色、次级按钮描边、危险按钮红色，三态 hover/disabled 统一。
5. 表格去掉外框阴影，表头浅灰底、行 hover 浅蓝、末行无分隔线。
6. `mono` 改为 12px 等宽，用于 ID 与密钥前缀。

页面内重复的 `.page-title`、`.page-note`、`.data-table`、`.pager`、
`.link-button`、`.form-error`、`.mono` 等 scoped 样式全部删除，改用公共样式，
减少 13 个页面的重复 CSS。

## 5. 文件

    frontend/packages/ui/src/styles/tokens.css
    frontend/packages/ui/src/StatusLabel.vue
    frontend/packages/ui/src/StatusBadge.vue

    frontend/apps/admin-console/src/App.vue
    frontend/apps/admin-console/src/styles/app.css
    frontend/apps/admin-console/src/pages/DashboardPage.vue
    frontend/apps/admin-console/src/pages/LoginPage.vue
    frontend/apps/admin-console/src/pages/TenantsPage.vue
    frontend/apps/admin-console/src/pages/UsersPage.vue
    frontend/apps/admin-console/src/pages/CustomersPage.vue
    frontend/apps/admin-console/src/pages/CatalogPage.vue
    frontend/apps/admin-console/src/pages/SubscriptionsPage.vue
    frontend/apps/admin-console/src/pages/PaymentsPage.vue
    frontend/apps/admin-console/src/pages/BillingPage.vue
    frontend/apps/admin-console/src/pages/UsagePage.vue
    frontend/apps/admin-console/src/pages/EntitlementsPage.vue
    frontend/apps/admin-console/src/pages/WebhooksPage.vue
    frontend/apps/admin-console/src/pages/NotificationsPage.vue

## 6. 验证

    cd frontend
    pnpm -r typecheck
    pnpm -r test
    pnpm --filter @barezen/admin-console build
    pnpm --filter @barezen/admin-console dev

结果：

    typecheck 全部通过，37 个前端单元测试通过，管理台构建成功。

浏览器实测（1440x900，Playwright 截图）：

    登录页   浅灰品牌区 + 近黑登录按钮
    总览     三张环境卡片 + 七张业务指标卡片，数字 22px
    租户     工具栏卡片 + 无外框表格 + 软底状态胶囊
    用户     用户列表、软底胶囊、分页
    产品目录 租户选择器 + 三列表单卡片，按钮近黑色

截图保存在 `~/桌面/barezen-ui-artex/`。

## 7. 已知限制

1. 只改了管理台；开发者门户与托管结账仍用旧 Token 变量，配色随 Token 自动变化，
   但布局未按控制台重做。
2. 未引入图表库，仪表盘只有数字卡片，没有趋势图。
3. 未做深色模式；ARTEX 有主题切换，本步不做。

## 对应提交

| 提交 | 说明 |
|---|---|
| 544aaea | feat: 管理台界面改为控制台分层风格 |
| （本教程提交） | docs: 补充界面重做教程 |