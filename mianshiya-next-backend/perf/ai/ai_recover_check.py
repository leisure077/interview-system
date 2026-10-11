"""B5-3 验证脚本 3：熔断窗口过后的自动恢复（half-open 探测）。

上一个脚本把 questionAiExplain 打成了熔断态，规则还原后等熔断时长（timeWindow=60s）过完，
下一次请求应当放过去真的生成一次；生成成功就把断路器关掉，恢复正常。
"""
import json
import time
import urllib.request

BASE = "http://127.0.0.1:8101/api"
TOKEN_NAME = "mianshiya"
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
    http("/user/register", {"userAccount": account, "userPassword": "12345678",
                           "checkPassword": "12345678", "userName": account})
    body, headers = http("/user/login", {"userAccount": account, "userPassword": "12345678"})
    assert json.loads(body).get("code") == 0, body
    for raw in headers.get_all("Set-Cookie") or []:
        for part in raw.split(";"):
            part = part.strip()
            if part.startswith(f"{TOKEN_NAME}="):
                _token = part.split("=", 1)[1]


def stream(qid):
    body, _ = http(f"/question/ai/explain/stream?questionId={qid}", method="GET")
    provider, failed, len_ms = None, None, 0
    event = None
    for line in body.splitlines():
        if line.startswith("event:"):
            event = line.split(":", 1)[1].strip()
        elif line.startswith("data:") and event:
            payload = json.loads(line.split(":", 1)[1].strip())
            if event == "delta":
                len_ms += len(payload.get("delta", ""))
            elif event == "done":
                provider = payload.get("provider")
            elif event == "failed":
                failed = payload.get("message")
    return provider, len_ms, failed


def main():
    register_and_login("ai_recover_test")
    body, _ = http("/question/list/page/vo", {"current": 1, "pageSize": 20})
    ids = [int(r["id"]) for r in (json.loads(body)["data"]["records"] or [])]
    for attempt, qid in enumerate(ids[9:13], start=1):
        start = time.time()
        provider, text_len, failed = stream(qid)
        cost = int((time.time() - start) * 1000)
        print(f"第 {attempt} 次探测 题目 {qid}: {cost}ms, provider={provider}, 正文 {text_len} 字"
              + (f", failed={failed}" if failed else ""))


if __name__ == "__main__":
    main()
