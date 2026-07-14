#!/usr/bin/env python3
"""从 RabbitMQ 死信队列重放事件到原交换机。

环境变量：
  RABBITMQ_MGMT_URL   管理接口地址，默认 http://127.0.0.1:15672
  RABBITMQ_USER       管理接口用户
  RABBITMQ_PASSWORD   管理接口口令
  RABBITMQ_VHOST      虚拟主机，默认 /

用法：
  python3 scripts/replay-dlq.py --list
  python3 scripts/replay-dlq.py --queue <dlq> --dry-run
  python3 scripts/replay-dlq.py --queue <dlq> --yes --limit 100

默认只预览，必须显式 --yes 才会消费并重放消息。发布失败时已消费的消息
会写入当前目录的 dlq-replay-failed-*.json，便于人工恢复。
"""
import argparse
import base64
import json
import os
import sys
import time
import urllib.parse
import urllib.request


def api(method: str, path: str, body: dict | None = None):
    base = os.environ.get("RABBITMQ_MGMT_URL", "http://127.0.0.1:15672").rstrip("/")
    user = (os.environ.get("RABBITMQ_USER")
            or os.environ.get("BAREZEN_RABBITMQ_USERNAME") or "barezen")
    password = (os.environ.get("RABBITMQ_PASSWORD")
                or os.environ.get("BAREZEN_RABBITMQ_PASSWORD"))
    if not password:
        sys.exit("请设置 RABBITMQ_PASSWORD 或 BAREZEN_RABBITMQ_PASSWORD 环境变量")
    data = None if body is None else json.dumps(body).encode()
    request = urllib.request.Request(base + path, data=data, method=method,
                                     headers={"Content-Type": "application/json"})
    token = base64.b64encode(f"{user}:{password}".encode()).decode()
    request.add_header("Authorization", "Basic " + token)
    with urllib.request.urlopen(request, timeout=15) as response:
        raw = response.read()
        return json.loads(raw) if raw else None


def vhost() -> str:
    return urllib.parse.quote(os.environ.get("RABBITMQ_VHOST", "/"), safe="")


def dlq_names() -> list[str]:
    items = api("GET", f"/api/queues/{vhost()}") or []
    return sorted(item["name"] for item in items
                  if "dlq" in item["name"].lower() or "dead" in item["name"].lower())


def get_one(queue: str, requeue: bool) -> list[dict]:
    quoted = urllib.parse.quote(queue, safe="")
    body = {
        "count": 1,
        "ackmode": "ack_requeue_true" if requeue else "ack_requeue_false",
        "encoding": "auto",
    }
    return api("POST", f"/api/queues/{vhost()}/{quoted}/get", body) or []


def publish(exchange: str, routing_key: str, payload: str,
           headers: dict | None = None) -> dict:
    quoted = urllib.parse.quote(exchange, safe="")
    body: dict = {
        "properties": {"delivery_mode": 2},
        "routing_key": routing_key,
        "payload": base64.b64encode(payload.encode()).decode(),
        "payload_encoding": "base64",
    }
    if headers:
        # 管理接口只从 properties.headers 读取消息头，顶层字段会被静默忽略
        body["properties"]["headers"] = headers
    return api("POST", f"/api/exchanges/{vhost()}/{quoted}/publish", body) or {}


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--list", action="store_true")
    parser.add_argument("--queue")
    parser.add_argument("--limit", type=int, default=50)
    parser.add_argument("--yes", action="store_true")
    args = parser.parse_args()

    if args.list or not args.queue:
        for name in dlq_names():
            print(name)
        return 0

    if not args.yes:
        print("未加 --yes，只读预览（不会消费消息）")

    moved = 0
    failed: list[dict] = []
    for _ in range(max(1, args.limit)):
        messages = get_one(args.queue, requeue=not args.yes)
        if not messages:
            break
        message = messages[0]
        headers = (message.get("properties") or {}).get("headers") or {}
        deaths = headers.get("x-death") or []
        if not deaths:
            print("消息缺少 x-death 头，停止重放，请人工检查", file=sys.stderr)
            break
        death = deaths[0]
        exchange = death.get("exchange") or "amq.default"
        routing_keys = death.get("routing-keys") or []
        routing_key = routing_keys[0] if routing_keys else message.get("routing_key", "")
        payload = message.get("payload", "")
        # 原样带回事件标识头；x-death 是死信机制自身的元数据，不能随重放带回
        original_headers = {key: value for key, value in headers.items() if key != "x-death"}
        if not args.yes:
            print(f"[dry-run] {exchange} <- {routing_key} ({len(payload)} bytes, "
                  f"{len(original_headers)} 个头)")
            continue
        try:
            result = publish(exchange, routing_key, payload, original_headers)
            if not result.get("routed", False):
                # 消息已被消费但未路由，同样要落盘保留，不能静默丢失
                failed.append({"exchange": exchange, "routing_key": routing_key,
                               "headers": original_headers,
                               "payload": payload, "error": "not routed"})
                print(f"未路由: {exchange}/{routing_key}", file=sys.stderr)
                continue
        except Exception as exception:  # noqa: BLE001
            failed.append({"exchange": exchange, "routing_key": routing_key,
                           "headers": original_headers,
                           "payload": payload, "error": str(exception)})
            print(f"发布失败，停止: {exception}", file=sys.stderr)
            break
        moved += 1

    if failed:
        path = f"dlq-replay-failed-{int(time.time())}.json"
        with open(path, "w", encoding="utf-8") as output:
            json.dump(failed, output, ensure_ascii=False, indent=2)
        print(f"失败消息已保存到 {path}", file=sys.stderr)
        return 1

    print(f"完成，重放 {moved} 条" if args.yes else "预览完成")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
