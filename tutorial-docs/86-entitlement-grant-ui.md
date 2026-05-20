# 第 86 步：管理端权益授权表单

`grantEntitlement` 早已在 api-client 中封装，但管理端没有入口，
运营只能通过接口手工授权。本步补齐权益页的手工授权表单。

## 1. 表单

新增「手工授权」区域，字段：

1. 租户 ID：默认开发演示租户，可修改。
2. 功能编码：必填，取已定义功能。
3. 额度：数字，留空表示不限量。
4. 周期开始、结束：`datetime-local`，默认当前时间到 30 天后。

客户 ID 复用页面上方的查询条件，不再重复输入；提交成功后重新加载权益列表。

## 2. 时间转换

浏览器 `datetime-local` 返回本地时间字符串，提交前转成 ISO：

    periodStart: new Date(grantStart.value).toISOString()
    periodEnd:   new Date(grantEnd.value).toISOString()

后端按 `Instant` 接收，与数据库 `timestamptz` 一致。

## 3. 交互细节

1. 提交中禁用按钮，避免重复授权。
2. 失败展示后端错误文案；成功刷新列表。
3. 表单沿用页面既有工具栏样式，不引入新的视觉元素。

## 4. 测试

1. `admin-console` 构建与类型检查通过。
2. Playwright 冒烟 8 个用例通过，权益页正常渲染。

## 5. 对应提交

    713ebeb feat: 管理端支持手工授予权益
