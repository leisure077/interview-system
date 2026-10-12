"""可信来源白名单对 AI 讲解限流的效果对照。

同一个登录用户连打 14 次 /question/ai/explain（规则：单用户 10 次/分钟）：
  不带 WHITELIST_IPS      -> 前 10 次放行，第 11 次起被热点参数限流拒掉
  WHITELIST_IPS=127.0.0.1 -> 14 次全放行：来源命中白名单就不进 SphU.entry

两次跑法要换账号，否则后一次会被前一分钟的配额拖住（脚本按 run1/run2 用不同账号）。
"""
import json
import os
import sys
import urllib.request

# 对照组用两个实例跑：默认 8101（WHITELIST_IPS 为空，一切按配额走），
# 实验组另起一个 8102 并带上 WHITELIST_IPS=127.0.0.1，免得动用户 IDE 里那个实例
BASE = os.environ.get("AI_CHECK_BASE", "http://127.0.0.1:8101") + "/api"
ACCOUNTS = {"run1": "ai_wl_plain", "run2": "ai_wl_whitelisted"}
ROUNDS = 14


def call(path, payload=None, method="POST", token=None):
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Cookie", f"mianshiya={token}")
    with urllib.request.urlopen(req, timeout=60) as resp:
        return resp.read().decode("utf-8", "replace"), resp.headers


def token_of(account):
    call("/user/register", {"userAccount": account, "userPassword": "12345678",
                            "checkPassword": "12345678", "userName": account})
    _, headers = call("/user/login", {"userAccount": account, "userPassword": "12345678"})
    for raw in headers.get_all("Set-Cookie") or []:
        for part in raw.split(";"):
            part = part.strip()
            if part.startswith("mianshiya="):
                return part.split("=", 1)[1]
    raise AssertionError("登录没有返回 token")


def main():
    run = sys.argv[1] if len(sys.argv) > 1 else "run1"
    account = ACCOUNTS[run]
    token = token_of(account)
    passed = 0
    reasons = set()
    for _ in range(ROUNDS):
        body, _ = call("/question/ai/explain?questionId=1", method="GET", token=token)
        payload = json.loads(body)
        if payload.get("code") == 0:
            passed += 1
        else:
            reasons.add(payload.get("message"))
    detail = f"，拒绝 {ROUNDS - passed} 次（{' / '.join(r for r in reasons if r)}）" if passed < ROUNDS else ""
    print(f"{run} 账号 {account}：{ROUNDS} 次请求，放行 {passed} 次{detail}")


if __name__ == "__main__":
    main()
