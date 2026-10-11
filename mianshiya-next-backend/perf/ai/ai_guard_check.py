"""B5-3 验证脚本：AI 讲解接口的按用户热点参数限流 + 熔断降级。

只用标准库，避开 curl/PowerShell 在本机上的编码坑。
"""
import json
import time
import urllib.request
import urllib.error
from http.cookies import SimpleCookie

BASE = "http://127.0.0.1:8101/api"
TOKEN_NAME = "mianshiya"
_token = None


def call(path, payload=None, method="POST", send_token=True, raw=False):
    url = BASE + path
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if send_token and _token:
        req.add_header("Cookie", f"{TOKEN_NAME}={_token}")
    try:
        with urllib.request.urlopen(req, timeout=90) as resp:
            body = resp.read().decode("utf-8", "replace")
            headers = resp.headers
            if raw:
                return body
            return json.loads(body), headers
    except urllib.error.HTTPError as e:
        return {"code": e.code, "message": e.read().decode("utf-8", "replace")[:200]}, e.headers


def login(account, password):
    global _token
    resp, headers = call("/user/login", {"userAccount": account, "userPassword": password}, send_token=False)
    assert resp.get("code") == 0, resp
    values = headers.get_all("Set-Cookie") or []
    # 不用 SimpleCookie 解析：Expires 里的逗号会让它把一条 cookie 切成两段
    for raw in values:
        for part in raw.split(";"):
            part = part.strip()
            if part.startswith(f"{TOKEN_NAME}="):
                _token = part.split("=", 1)[1]
    assert _token, f"登录响应里没有 {TOKEN_NAME} cookie：{values}"
    return resp["data"]


def question_ids(n=8):
    resp, _ = call("/question/list/page/vo", {"current": 1, "pageSize": n})
    records = (resp.get("data") or {}).get("records") or []
    return [(int(r["id"]), r.get("title", "")) for r in records]


def explain(qid):
    resp, _ = call(f"/question/ai/explain?questionId={qid}", method="GET")
    return resp


def main():
    user = login("ai_fallback_test", "12345678")
    print(f"登录用户 id={user['id']}")
    ids = question_ids()
    print(f"可测题目 {len(ids)} 个：{[q for q, _ in ids]}")

    # 1) 正常路径：第一次生成，provider 应该是 mock
    first = explain(ids[0][0])
    vo = first.get("data") or {}
    print(f"[1] 首次讲解 code={first.get('code')} provider={vo.get('provider')} "
          f"model={vo.get('modelCode')} token_out={vo.get('outputTokens')} costMs={vo.get('costMs')}")

    # 2) 同一用户连打到超过配额（规则：10 次/分钟），看第 11 次是否被限流
    results = []
    for i in range(1, 14):
        r = explain(ids[0][0])
        results.append((i, r.get("code"), r.get("message")))
    for i, code, msg in results:
        print(f"[2] 第 {i + 1} 次请求 code={code} message={msg}")

    blocked = [i for i, code, _ in results if code != 0]
    if blocked:
        print(f"[2] 结论：第 {min(blocked) + 1} 次起被拒，共拒绝 {len(blocked)} 次")
    else:
        print("[2] 结论：全部放行，限流未生效")


if __name__ == "__main__":
    main()
