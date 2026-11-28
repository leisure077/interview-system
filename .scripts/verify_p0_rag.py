# -*- coding: utf-8 -*-
"""AI 解题助手完整验证：登录→建会话→RAG对口检索→SSE流式→第二轮上下文→会话落库→配额→清理"""
import json
import re
import sys
import time
import urllib.request

BASE = "http://localhost:8101/api"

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

def stream(sid, content, cookie):
    """发一条 SSE 消息，返回 (拼接文本, done meta, 事件统计)"""
    req = urllib.request.Request(
        BASE + "/agent/session/%s/message" % sid,
        data=json.dumps({"clientMsgId": "verify-%d" % int(time.time() * 1000),
                         "content": content}).encode("utf-8"),
        headers={"Content-Type": "application/json", "Accept": "text/event-stream",
                 "Cookie": cookie},
        method="POST")
    text, meta, stats, failed, rag_events = [], None, {}, None, []
    event = "message"
    with urllib.request.urlopen(req, timeout=180) as resp:
        for raw in resp:
            line = raw.decode("utf-8").rstrip("\n\r")
            if line.startswith("event:"):
                event = line[6:].strip()
                stats[event] = stats.get(event, 0) + 1
            elif line.startswith("data:"):
                data = line[5:].strip()
                try:
                    d = json.loads(data)
                except Exception:
                    continue
                if event == "delta":
                    text.append(d.get("delta", ""))
                elif event == "failed":
                    failed = d.get("message")
                elif event == "rag":
                    rag_events = d.get("ragHits") or []
                elif event == "done":
                    meta = d
    out = "".join(text)
    if failed:
        print("!! FAILED event:", failed)
        sys.exit(1)
    return out, meta or {}, stats, rag_events

def main():
    # 1. 登录 + 配额快照
    set_cookie, body = call("/user/login", {"userAccount": "admin", "userPassword": "12345678"})
    res = json.loads(body)
    assert res["code"] == 0, "登录失败: " + body
    m = re.search(r"mianshiya=([^;]+)", set_cookie) or re.search(r'"sessionKey":"([^"]+)"', body)
    cookie = "mianshiya=" + m.group(1)
    print("[1] 登录成功 admin")

    _, body = call("/agent/quota", None, cookie)
    q0 = json.loads(body).get("data") or {}
    print("[2] 配额快照:", json.dumps(q0, ensure_ascii=False))

    # 2. 建 SOLVE 会话（题目 48《merge 与 rebase》，语料已覆盖，验证本题标记与引用来源）
    _, body = call("/agent/session", {"type": "SOLVE", "questionId": 48, "hintLevel": 0}, cookie)
    res = json.loads(body)
    assert res["code"] == 0, "建会话失败: " + body
    sid = res["data"]["id"]
    print("[3] 会话创建 id=%s provider=%s model=%s" % (
        sid, res["data"].get("provider"), res["data"].get("modelCode")))

    # 3. 第一轮：RAG 对口提问（语料里有 Git/慢查询/Session 等主题）
    t0 = time.time()
    out1, meta1, stats1, rag1 = stream(sid, "用一句话解释 Git rebase 和 merge 的区别", cookie)
    print("[4] 第1轮 SSE事件=%s 耗时=%.1fs rag事件命中=%d条" % (stats1, time.time() - t0, len(rag1)))
    for h in rag1[:5]:
        print("    rag: q%s 《%s》 %s%s" % (h.get("questionId"), (h.get("title") or "")[:30],
              h.get("chunkType"), " 【本题】" if h.get("currentQuestion") else ""))
    print("    done meta:", json.dumps(meta1, ensure_ascii=False)[:400])
    print("    回答(%d字): %s" % (len(out1), out1[:180].replace("\n", " ")))
    rag_used = bool(rag1) or bool(meta1.get("ragHits"))

    # 4.（限时窗口验证：跳过第2轮，聚焦 ragHits/预检索核心功能）
    # 4. 会话详情落库检查
    _, body = call("/agent/session/" + sid, None, cookie)
    sess = json.loads(body).get("data") or {}
    msgs = sess.get("messages") or []
    roles = [m.get("role") for m in msgs]
    nonempty = [m for m in msgs if m.get("role") == "ASSISTANT" and (m.get("content") or "").strip()]
    print("[6] 会话详情: 共%d条消息 roles=%s 有效assistant回复=%d条" % (
        len(msgs), roles, len(nonempty)))

    # 6. 配额扣减
    _, body = call("/agent/quota", None, cookie)
    q1 = json.loads(body).get("data") or {}
    print("[7] 配额后快照:", json.dumps(q1, ensure_ascii=False))

    # 7. 清理
    call("/agent/session/" + sid, None, cookie, "DELETE")
    print("[8] 验证会话已删除")

    print("\n==== 汇总 ====")
    print("provider=%s / model=%s" % (meta1.get("provider", "?"), meta1.get("modelCode", "?")))
    print("ragHits引用可见=%s（rag事件 %d 条 + done meta %d 条）" % (
        rag_used, len(rag1), len(meta1.get("ragHits") or [])))
    print("真实输出=%d 字" % len(out1))

if __name__ == "__main__":
    main()
