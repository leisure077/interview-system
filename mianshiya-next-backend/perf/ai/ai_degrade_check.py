"""B5-3 验证脚本 2：AI 讲解的慢调用熔断 -> 静态题解降级。

做法是改运行时的 sentinel/DegradeRule.json（文件数据源 1 秒刷新，等价于 Dashboard 上改规则），
把 questionAiExplain 的慢调用阈值压到 500ms。mock provider 的非流式生成是瞬间返回的，
只有流式接口会真的按 40ms 一块出字，所以这里测 /explain/stream。
跑完把规则文件还原。
"""
import json
import sys
import time
import urllib.request
import urllib.error
from pathlib import Path

BASE = "http://127.0.0.1:8101/api"
TOKEN_NAME = "mianshiya"
RULE_FILE = Path(__file__).resolve().parents[2] / "sentinel" / "DegradeRule.json"
_token = None


def http(path, payload=None, method="POST"):
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if _token:
        req.add_header("Cookie", f"{TOKEN_NAME}={_token}")
    with urllib.request.urlopen(req, timeout=120) as resp:
        return resp.read().decode("utf-8", "replace"), resp.headers


def register_and_login(account):
    global _token
    body, _ = http("/user/register", {"userAccount": account, "userPassword": "12345678",
                                      "checkPassword": "12345678", "userName": account}, method="POST")
    print(f"注册 {account}: {json.loads(body).get('message')}")
    body, headers = http("/user/login", {"userAccount": account, "userPassword": "12345678"}, method="POST")
    assert json.loads(body).get("code") == 0, body
    for raw in headers.get_all("Set-Cookie") or []:
        for part in raw.split(";"):
            part = part.strip()
            if part.startswith(f"{TOKEN_NAME}="):
                _token = part.split("=", 1)[1]
    assert _token


def question_ids(n=20):
    body, _ = http("/question/list/page/vo", {"current": 1, "pageSize": n})
    return [int(r["id"]) for r in (json.loads(body)["data"]["records"] or [])]


def stream_explain(qid):
    """读一段 SSE，返回 (耗时 ms, done 事件里的 provider, 正文长度)"""
    start = time.time()
    body, _ = http(f"/question/ai/explain/stream?questionId={qid}", method="GET")
    cost_ms = int((time.time() - start) * 1000)
    provider, text_len, failed = None, 0, None
    current_event = None
    for line in body.splitlines():
        if line.startswith("event:"):
            current_event = line.split(":", 1)[1].strip()
        elif line.startswith("data:") and current_event:
            payload = json.loads(line.split(":", 1)[1].strip())
            if current_event == "delta":
                text_len += len(payload.get("delta", ""))
            elif current_event == "done":
                provider = payload.get("provider")
            elif current_event == "failed":
                failed = payload.get("message")
    return cost_ms, provider, text_len, failed


def tighten_slow_rule():
    original = RULE_FILE.read_text(encoding="utf-8")
    rules = json.loads(original)
    for rule in rules:
        if rule["resource"] == "questionAiExplain" and rule["grade"] == 0:
            rule["count"] = 250.0          # mock 流式一次生成约 320ms，压到 250ms 才会被算成慢调用
            rule["minRequestAmount"] = 3   # 3 个请求就能触发统计
            rule["slowRatioThreshold"] = 0.5
    RULE_FILE.write_text(json.dumps(rules), encoding="utf-8")
    print("已把 questionAiExplain 的慢调用阈值压到 250ms（等文件数据源刷新）")
    return original


def main():
    original = tighten_slow_rule()
    # 每次跑都要换一个新用户 + 一批没生成过的题目：老用户配额已被上一轮用掉，
    # 已生成过的题目走的是秒回的缓存回放，不会被算进慢调用比例
    start = int(sys.argv[1]) if len(sys.argv) > 1 else 2
    try:
        time.sleep(3)
        register_and_login(f"ai_degrade_test_{start}")
        ids = question_ids()
        fresh = ids[start:start + 8]
        print(f"用 {len(fresh)} 道没生成过讲解的题目连续请求流式接口：{fresh}")
        for qid in fresh:
            cost_ms, provider, text_len, failed = stream_explain(qid)
            kind = "模型生成" if provider == "mock" else ("降级题解" if provider == "fallback" else provider)
            print(f"  题目 {qid}: 客户端耗时 {cost_ms}ms, provider={provider}（{kind}）, 正文 {text_len} 字"
                  + (f", failed={failed}" if failed else ""))
    finally:
        RULE_FILE.write_text(original, encoding="utf-8")
        time.sleep(2)
        print("规则文件已还原")


if __name__ == "__main__":
    main()
