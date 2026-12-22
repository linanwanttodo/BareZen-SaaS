#!/usr/bin/env node
/**
 * 轻量压测脚本：固定并发向同一路径发请求，输出延迟分位与吞吐。
 *
 * 用法:
 *   node scripts/load-smoke.mjs http://127.0.0.1:8080 /platform-api/v1/system/environment 1000 50
 *
 * 参数: base-url path 总请求数 并发数（默认 500 / 20）。
 * 只依赖 Node 内置 fetch，不引入第三方压测工具。
 */

const [baseUrl = "http://127.0.0.1:8080",
  path = "/platform-api/v1/system/environment",
  totalArg = "500",
  concurrencyArg = "20"] = process.argv.slice(2);

const total = Math.max(1, Number.parseInt(totalArg, 10) || 500);
const concurrency = Math.max(1, Math.min(total, Number.parseInt(concurrencyArg, 10) || 20));
const url = baseUrl.replace(/\/$/, "") + path;

const latencies = [];
let errors = 0;
let sent = 0;

async function worker() {
  while (true) {
    const index = sent++;
    if (index >= total) {
      return;
    }
    const startedAt = performance.now();
    try {
      const response = await fetch(url, { signal: AbortSignal.timeout(10_000) });
      await response.arrayBuffer();
      if (!response.ok) {
        errors += 1;
      }
    } catch {
      errors += 1;
    }
    latencies.push(performance.now() - startedAt);
  }
}

function percentile(sorted, ratio) {
  const index = Math.min(sorted.length - 1, Math.max(0, Math.ceil(sorted.length * ratio) - 1));
  return sorted[index];
}

const startedAt = performance.now();
await Promise.all(Array.from({ length: concurrency }, () => worker()));
const elapsed = performance.now() - startedAt;
latencies.sort((left, right) => left - right);

const summary = {
  url,
  total,
  concurrency,
  errors,
  requestsPerSecond: Number((latencies.length / (elapsed / 1000)).toFixed(1)),
  p50Ms: Number(percentile(latencies, 0.5).toFixed(1)),
  p95Ms: Number(percentile(latencies, 0.95).toFixed(1)),
  p99Ms: Number(percentile(latencies, 0.99).toFixed(1)),
  maxMs: Number(latencies[latencies.length - 1].toFixed(1)),
  elapsedMs: Math.round(elapsed)
};

console.log(JSON.stringify(summary, null, 2));
process.exitCode = errors === 0 ? 0 : 1;
