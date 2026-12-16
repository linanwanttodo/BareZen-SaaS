# 第 145 步：网关容器改为非 root 运行

上线审计 P1（配置与运维第 1 条）：网关镜像直接以 root 运行，与其他服务不一致。

## 1. 修复

`backend/gateway/barezen-gateway/Dockerfile` 增加与业务服务相同的处理：
创建 uid 10001 的 `app` 用户、复制 jar、`chown`、`USER 10001`。

## 2. 验证

重建镜像并启动后执行 `docker exec barezen-gateway id`：
输出 `uid=10001(app) gid=101(app)`；容器 health 正常。

## 3. 文件

    backend/gateway/barezen-gateway/Dockerfile

## 4. 对应提交

- build: 网关容器改为非 root 运行
- docs: 补充网关容器权限教程
