# 第 149 步：生产 Prometheus 使用 prod 环境标签

上线审计 P1（配置与运维第 4 条）：生产指标仍标记 `environment: dev`。

## 1. 修复

1. 新增 `infrastructure/prometheus/prometheus-prod.yml`：与基础配置一致，
   `external_labels.environment` 改为 `prod`。
2. 生产 compose 覆盖 prometheus 挂载该文件；开发仍使用 dev 配置。

## 2. 验证

`docker compose -f docker-compose.yml -f docker-compose.prod.yml config -q`
校验通过（生产必填项齐全）。

## 3. 文件

    infrastructure/prometheus/prometheus-prod.yml
    infrastructure/docker-compose.prod.yml

## 4. 对应提交

- build: 生产 Prometheus 使用 prod 环境标签
- docs: 补充 Prometheus 环境标签教程
