# 第 92 步：告警规则与 Grafana 仪表盘

Prometheus 已抓取 11 个目标，但只有数据源、没有告警规则与仪表盘，
故障时无人知晓。本步补齐最小可用的告警与总览看板。

## 1. 告警规则

`infrastructure/prometheus/alerts.yml`：

1. `BareZenServiceDown`：`up == 0` 持续 2 分钟，严重。
2. `BareZenHighErrorRate`：5xx 请求占比超过 5% 持续 5 分钟，严重。
3. `BareZenHighLatency`：P95 延迟超过 1 秒持续 5 分钟，警告。
4. `BareZenJvmHeapHigh`：堆使用率超过 90% 持续 10 分钟，警告。

Prometheus 配置增加 `rule_files`，Compose 挂载规则文件。

## 2. Grafana 仪表盘

1. 数据源固定 `uid: prometheus`，看板通过 uid 引用。
2. `provisioning/dashboards/dashboards.yml` 从
   `/var/lib/grafana/dashboards` 自动加载。
3. `dashboards/barezen-overview.json` 包含：
   - 服务可用数（stat）
   - 请求速率（按服务）
   - 5xx 速率（按服务）
   - P95 延迟（按服务）
   - JVM 堆使用（按服务）

Compose 将 `grafana/dashboards` 挂载为只读目录。

## 3. 指标来源

服务通过 Actuator 暴露 `/actuator/prometheus`，使用 Micrometer 标准指标：

| 指标 | 用途 |
|---|---|
| `up` | 抓取目标可用性 |
| `http_server_requests_seconds_count` | 请求数与状态码 |
| `http_server_requests_seconds_bucket` | 延迟分位 |
| `jvm_memory_used_bytes{area="heap"}` | 堆使用 |
| `jvm_memory_max_bytes{area="heap"}` | 堆上限 |

## 4. 验证

1. `docker compose --profile infra up -d` 启动 Prometheus 与 Grafana。
2. Prometheus 的 Rules 页面能看到 `barezen-service` 规则组。
3. Grafana 的 BareZen 文件夹出现「BareZen 概览」看板，面板有数据。
4. 停止一个服务，2 分钟后 `BareZenServiceDown` 进入 firing。

## 5. 设计取舍

1. 只保留四条高信噪比规则，避免告警疲劳；按需再补业务指标。
2. 仪表盘用标准 Micrometer 指标，不绑定具体服务实现。
3. 规则与看板都以文件形式入库，随 Compose 启动自动生效。

## 6. 对应提交

    9d42ebb feat: 添加 Prometheus 告警规则与 Grafana 概览看板
