# -*- coding: utf-8 -*-
"""长会话压缩端到端验证（真实模型）。

流程：第 1 轮埋一个"必须记住"的信息（Redis 持久化）→ 第 2~13 轮灌无关 filler 把它挤出 6 轮滑窗
      → 第 14 轮触发阈值（>12 轮）生成摘要 → 第 14/15 轮回头问早期信息，能答出 Redis 说明摘要接住了上下文。
校验：会话 id 写入 .workbuddy/tmp/summary-session.txt，由外层用 SQL 查 ai_session.historySummary 落库。

用法：python verify_summary.py [BASE]
"""
import json
import sys
import time
import urllib.request

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8101/api"
OUT = r"C:/Users/16078/.workbuddy/tmp/summary-session.txt"
results = []
COOKIE = [""]


def call(path, payload=None, cookie=None, method=None):
    headers = {"Content-Type": "application/json"}
    if cookie:
        headers["Cookie"] = cookie
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(BASE + path, data=data, headers=headers,
                                 method=method or ("POST" if data else "GET"))
    try:
        resp = urllib.request.urlopen(req, timeout=90)
        return resp.headers.get("Set-Cookie", ""), resp.read().decode("utf-8")
    except urllib.error.HTTPError as e:
        return "", e.read().decode("utf-8")


def stream(sid, content):
    req = urllib.request.Request(
        BASE + "/agent/session/%s/message" % sid,
        data=json.dumps({"clientMsgId": "sum-%d" % int(time.time() * 1000), "content": content}).encode("utf-8"),
        headers={"Content-Type": "application/json", "Accept": "text/event-stream", "Cookie": COOKIE[0]},
        method="POST")
    text, failed, event = [], None, "message"
    with urllib.request.urlopen(req, timeout=180) as resp:
        for raw in resp:
            line = raw.decode("utf-8").rstrip("\n\r")
            if line.startswith("event:"):
                event = line[6:].strip()
            elif line.startswith("data:"):
                try:
                    d = json.loads(line[5:].strip())
                except Exception:
                    continue
                if event == "delta":
                    text.append(d.get("delta", ""))
                elif event == "failed":
                    failed = d.get("message")
    return "".join(text), failed


def check(name, ok, detail):
    results.append(ok)
    print("%s %s -- %s" % ("[PASS]" if ok else "[FAIL]", name, detail))


def main():
    cookie, body = call("/user/login", {"userAccount": "admin", "userPassword": "12345678"})
    assert json.loads(body).get("code") == 0, "login failed"
    COOKIE[0] = cookie
    _, body = call("/agent/session", {"type": "CHAT", "title": "长会话压缩验证"}, cookie)
    sid = json.loads(body)["data"]["id"]
    open(OUT, "w").write(sid)
    print("session", sid)

    t0 = time.time()
    a, f = stream(sid, "我最近在重点准备 Redis 持久化（RDB 和 AOF 的区别）这块，请记住这一点，后面的回答优先围绕它。现在先简单回应一句即可。")
    check("T1 埋入早期信息", f is None and len(a) > 5, "len=%d" % len(a))
    for i in range(2, 14):
        a, f = stream(sid, "换个话题：用一句话说一个 Java 集合框架的知识点（第 %d 个，不要提 Redis）。" % i)
        if f:
            print("  filler %d failed: %s" % (i, f))
    print("12 轮 filler 完成，用时 %ds" % int(time.time() - t0))

    a, f = stream(sid, "回到正题：我在这次对话最开始告诉你我重点准备的是什么？只回答关键词。")
    check("T14 第 14 轮（触发摘要）能回忆第 1 轮信息", f is None and "Redis" in a, "len=%d failed=%s -> %s" % (len(a), f, a[:60].replace("\n", " ")))
    a, f = stream(sid, "我让你记住的重点是什么？只回答那几个关键词，不要解释、不要展开。")
    check("T15 第 15 轮再次回忆（闭式，不提示关键词）", f is None and "Redis" in a and "集合" not in a,
          "len=%d -> %s" % (len(a), a[:60].replace("\n", " ")))

    passed = sum(results)
    print("SUMMARY pass=%d fail=%d" % (passed, len(results) - passed))
    sys.exit(0 if all(results) else 1)


if __name__ == "__main__":
    main()
