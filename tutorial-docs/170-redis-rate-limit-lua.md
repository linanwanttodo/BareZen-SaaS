# 第 170 步：Redis 限流计数改为原子脚本

上线审计 P2（M-10 后半）：`INCR` 与首次 `EXPIRE` 分两次调用，
并发或中途失败时窗口可能永不过期。

## 1. 修复

`RedisRateLimitStore` 改为单个 Lua 脚本：

    local c = redis.call('INCR', KEYS[1])
    if c == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
    return c

计数与过期原子执行；窗口秒数由调用方按毫秒换算（最小 1 秒）。
Redis 不可用时仍按放行处理（可用性优先，已在安全文档记录）。

## 2. 验证

新增用例：脚本返回 1 放行、返回 4（上限 3）拒绝；gateway 测试全绿。

## 3. 文件

    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/RedisRateLimitStore.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/RedisRateLimitStoreTest.java

## 4. 对应提交

- fix: Redis 限流计数改为原子脚本
