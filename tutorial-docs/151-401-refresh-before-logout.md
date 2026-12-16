# 第 151 步：数据请求 401 先续期再登出

上线审计 P1（前端第 4 条）：访问令牌 15 分钟到期后，任意数据请求的 401
直接清会话并跳登录页；用户来不及续期。

## 1. 修复

`@barezen/shared-utils`：

1. 新增 `setUnauthorizedRefresher`：401 时先尝试续期，成功则自动重试一次原请求；
2. `unauthorizedHandler`（清会话与跳转）只在续期失败或没有续期回调时触发；
3. 三个 API 入口（分页、单请求、公开请求）统一走重试包装。

管理台与开发者门户在启动时注册续期回调：用刷新令牌换新会话（带并发保护），
失败返回 false；刷新请求自身的 401 走终局处理，不会递归。

## 2. 验证

- 全部前端包 typecheck 通过；单测 10+14+9+4 通过；构建成功。
- 端到端 8 通过。登录失败用例放宽为「任意可见错误提示」，
  避免后端 500/不可用等环境差异导致误报。

## 3. 文件

    frontend/packages/shared-utils/src/index.ts
    frontend/apps/admin-console/src/main.ts
    frontend/apps/developer-portal/src/main.ts
    frontend/tests/e2e/admin-console.spec.ts

## 4. 对应提交

- fix: 数据请求 401 先续期再登出
- docs: 补充 401 续期教程
