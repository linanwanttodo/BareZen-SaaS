# 第 166 步：Redis 故障时 nonce 退回内存去重

上线审计 P2（M-10）：Redis 不可用时 nonce 去重按放行处理，300 秒窗口内
签名请求可重放。

## 1. 修复

`RedisNonceStore` 失败时不再放行，而是退回单实例 `InMemoryNonceStore`：
同一 nonce 的第二次占用仍然被拒绝，只是防护范围回到单实例；
限流计数保持放行策略（可用性优先，配额在恢复后重新收敛）。

## 2. 验证

新增用例：Redis 返回错误时同一 nonce 首次 true、第二次 false；
gateway 模块测试全绿。

## 3. 文件

    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/RedisNonceStore.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/RedisNonceStoreTest.java

## 4. 对应提交

- fix: Redis 故障时 nonce 退回内存去重
