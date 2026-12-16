# 第 168 步：网关压测基线

上线审计遗留：从未做负载验证。新增仓库内轻量压测脚本并实测网关基线。

## 1. 脚本

`scripts/load-smoke.mjs`：固定并发发送请求，输出吞吐、p50/p95/p99、最大值
与错误数；只依赖 Node 内置 fetch。

## 2. 实测

    node scripts/load-smoke.mjs http://127.0.0.1:8080 \
      /platform-api/v1/system/environment 1000 50

结果：1000 请求、并发 50、0 错误、约 1983 rps、
p50 19.9ms / p95 54.2ms / p99 85.7ms。

## 3. 说明

基线只覆盖网关转发与序列化，不含数据库与下游；目标环境应对登录、
目录查询与结账支付路径复测。命令与基线写入 DEPLOYMENT.md 5.4。

## 4. 文件

    scripts/load-smoke.mjs
    docs/DEPLOYMENT.md

## 5. 对应提交

- perf: 增加网关压测脚本与基线
