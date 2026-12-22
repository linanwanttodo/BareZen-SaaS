# 第 192 步：前端多标签页续期协调与 401 重试令牌更新

审计 A-045：管理后台与开发者门户的会话存放在 sessionStorage，浏览器复制标签页
会复制同一份单次刷新令牌；两个标签页的定时续期同时触发时，先到者轮换成功并
作废旧令牌，另一标签页收到 401 被清会话退出。同时 401 续期回调绕过了续期
单例，且续期后的重试仍携带请求发起时捕获的旧访问令牌。

## 1. 改动

1. `@barezen/shared-utils` 新增跨标签页能力：
   - `withTabLock`：优先使用 Web Locks API 互斥，不支持时退回 localStorage
     租约锁；
   - `readSharedRefreshResult` / `writeSharedRefreshResult` /
     `subscribeSharedRefreshResult`：续期结果按源刷新令牌短暂共享（10 秒过期），
     其他标签页通过 storage 事件接收；
   - `setAccessTokenProvider`：`fetchPlatformEnvelope` 在构造请求头时用当前
     访问令牌替换 `Authorization`，确保 401 续期后的重试使用新令牌。
2. 管理后台和开发者门户 `auth.ts` 统一续期流程：
   - 同一标签页内路由守卫、定时器与 401 重试共享同一个刷新 Promise；
   - 续期前先检查共享结果，已有其他标签页用同一旧刷新令牌完成续期时直接采纳；
   - 需要调用后端时先拿跨标签页锁，锁内再次检查会话与共享结果，只由一个标签页
     调用 `refreshLogin`，成功后写入共享结果；
   - 失败时清理当前会话并通过回调通知调用方；
   - 两个 `main.ts` 注册 `refreshSession` 作为 401 续期回调，并注册访问令牌
     提供器。
3. 测试：
   - 管理后台 `authRefresh.test.ts`（jsdom）覆盖复制标签页复用共享结果、
     storage 事件更新会话、同标签页并发合流、刷新失败清理会话、同锁任务串行；
   - `shared-utils` 增加 401 后用新访问令牌重试原请求的测试。

## 2. 验证

    export PATH=/home/lin/.nvm/versions/node/v24.15.0/bin:$PATH
    cd frontend
    pnpm -r typecheck
    pnpm -r test
    pnpm -r build

结果：全部工作区 typecheck、测试与构建通过（admin-console 9 个测试、
shared-utils 11 个测试、api-client 14 个测试、hosted-checkout 9 个测试）。

## 3. 文件

    frontend/packages/shared-utils/src/tabRefresh.ts
    frontend/packages/shared-utils/src/index.ts
    frontend/packages/shared-utils/test/token-refresh.test.ts
    frontend/apps/admin-console/src/auth.ts
    frontend/apps/admin-console/src/main.ts
    frontend/apps/admin-console/test/authRefresh.test.ts
    frontend/apps/developer-portal/src/auth.ts
    frontend/apps/developer-portal/src/main.ts

## 4. 对应提交

- fix: 前端多标签页续期协调并更新 401 重试令牌
