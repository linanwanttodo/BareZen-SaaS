# 第 117 步：门户与结账页统一控制台风格

第 116 步只重做了管理台。开发者门户与托管结账虽然跟着共享 Token 变色，
但布局仍是旧结构：门户侧栏是整列文字导航、工作区是三张竖排配置条，
结账页品牌区是居中的粗体标题、按钮还是品牌蓝。本步把两个应用统一到同一套
控制台语言，并补上门户注册与验证页的视觉一致性。

## 1. 开发者门户外壳

1. 侧栏品牌区加方形标记与「开发者」标签胶囊。
2. 导航分「工作台 / 资料」两组，分组标题为 12px 灰字。
3. 环境选择移入侧栏底部卡片，下拉高度 30px。
4. 内容区限宽 1280px，底部留白；窄屏下导航横向滚动，分组标题与环境卡片隐藏。

## 2. 门户公共样式

`app.css` 增加页面级公共类：`page-title`、`page-note`、`section-title`、
`data-table`（无外框、表头浅灰、行 hover 浅蓝）、`mono`（12px 等宽）、
主按钮近黑色。

工作区页把三张竖排配置条改为三列统计卡片，与仪表盘一致。

## 3. 托管结账

1. 卡片圆角改为 12px，与门户卡片一致。
2. 品牌区改为「方形标记 + BareZen 安全结账」的小号灰字居中行，
   不再用粗体大标题压住商品信息。
3. 金额字号提升到 30px 并收紧字距，强化价格层级。
4. 主按钮改为近黑色，hover 用深一档的近黑色。

## 4. 文件

    frontend/apps/developer-portal/src/App.vue
    frontend/apps/developer-portal/src/styles/app.css
    frontend/apps/developer-portal/src/pages/WorkspacePage.vue
    frontend/apps/hosted-checkout/src/pages/CheckoutPage.vue

## 5. 验证

    cd frontend
    pnpm -r typecheck
    pnpm -r test
    pnpm --filter @barezen/developer-portal build
    pnpm --filter @barezen/hosted-checkout build

结果：typecheck 通过，37 个前端单元测试通过，两个应用构建成功。

浏览器实测（1440x900，Playwright 截图，截图存 `~/桌面/barezen-ui-artex/`）：

    门户登录   白底卡片 + 近黑登录按钮 + 「没有账号？注册」入口
    门户注册   邮箱 / 显示名称 / 密码三字段，提交后显示受理提示
    工作区     三张配置卡片 + 应用表格（API Key 前缀、状态胶囊、轮换密钥）
    客户与订阅 租户与客户选择器 + 订阅表格 + 四张用量卡片
    托管结账   品牌小字行 + 商品名 + 30px 金额 + 明细行 + 近黑确认按钮
    无效会话   软底空状态卡片，不显示价格

## 6. 已知限制

1. 未引入图表库，工作区与用量仍是数字卡片。
2. 结账页仍只有浅色主题。
3. 门户未做租户级权限区分，登录用户能看到所属租户的应用与资源。

## 对应提交

| 提交 | 说明 |
|---|---|
| 99eb4ce | feat: 门户与结账页统一控制台风格 |
| （本教程提交） | docs: 补充门户与结账风格教程 |