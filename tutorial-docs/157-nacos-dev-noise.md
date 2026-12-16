# 第 157 步：去掉开发栈 Nacos 登录噪声

上线审计 P1（配置与运维第 3 条）：dev 栈每个服务每 5 秒打印一次
`login failed: /nacos/v3/auth/user/login`，8 分钟约 140 条/服务。

## 1. 修复

根因是基础 compose 给所有服务注入了 Nacos 用户名/口令，
而本地 Nacos 关闭认证，客户端仍尝试登录并失败。

1. 基础 compose 移除 `SPRING_CLOUD_NACOS_USERNAME/PASSWORD`（22 行）；
2. 生产覆盖文件继续通过 `x-prod-env` 注入同名变量，行为不变。

## 2. 验证

- `docker compose config -q` 通过；
- 重建网关后 1 分钟内 `login failed` 日志条数为 0；
- 生产覆盖文件配置校验通过。

## 3. 文件

    infrastructure/docker-compose.yml

## 4. 对应提交

- build: 开发栈不再注入 Nacos 凭据
- docs: 补充 Nacos 日志噪声教程
