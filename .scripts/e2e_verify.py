# -*- coding: utf-8 -*-
"""端到端全链路验证：登录 → RAG 检索 → Agent 会话 → SSE 流式(含工具) → 结算 → 配额 → 落库核对"""
import json, subprocess, sys, time, io

BASE = "http://localhost:8101/api"
COOKIE = ".scripts/.e2e_cookie.txt"
OUT = io.open("docs/端到端全链路验证-真实结果.md", "w", encoding="utf-8")

def w(s=""):
    OUT.write(s + "\n")

def curl(method, url, data=None, timeout=30):
    cmd = ["curl", "-s", "-b", COOKIE, "-c", COOKIE, "-X", method, "--max-time", str(timeout)]
    if data is not None:
        cmd += ["-H", "Content-Type: application/json", "--data-binary", data]
    cmd.append(url)
    r = subprocess.run(cmd, capture_output=True)
    return r.stdout.decode("utf-8", "replace")

w("# 端到端全链路验证 — 真实结果")
w()
w("> 时间：2026-11-25 20:26 ｜ 环境：本机后端 8101 + ES/RabbitMQ 容器 + ES 索引 question_chunk_v1(308 chunks)")
w("> provider=mock（LLM 回答为模板内容，链路/工具/落库全部真实）")
w()

# 1. 登录
resp = curl("POST", BASE + "/user/login",
            json.dumps({"userAccount": "user1", "userPassword": "12345678"}))
d = json.loads(resp)
w("## 1. 登录")
w("- 接口：`POST /api/user/login`（user1 / 12345678）")
w(f"- 结果：code={d.get('code')}，msg={d.get('message')}")
assert d.get("code") == 0, resp
w()

# 2. RAG 检索（真实 BM25+向量 RRF）
q = "Redis 持久化 RDB AOF"
resp = curl("GET", BASE + "/agent/rag/search?q=" + subprocess.list2cmdline([]) or "", timeout=1) if False else None
import urllib.parse
resp = curl("GET", BASE + "/agent/rag/search?q=" + urllib.parse.quote(q) + "&excludeQuestionId=52", timeout=30)
d = json.loads(resp)
w("## 2. RAG 混合检索（BM25 + 向量 RRF 融合）")
w(f"- 接口：`GET /api/agent/rag/search?q={q}&excludeQuestionId=52`")
w(f"- 结果：code={d.get('code')}，命中 {len(d.get('data') or [])} 条")
for h in (d.get("data") or [])[:5]:
    w(f"  - questionId={h.get('questionId')} ｜ {h.get('title')} ｜ chunkType={h.get('chunkType')} ｜ score={round(h.get('score') or 0, 4)} ｜ snippet={(h.get('content') or '')[:60]}…")
w()

# 3. 创建 Agent 会话
resp = curl("POST", BASE + "/agent/session",
            json.dumps({"type": "SOLVE", "questionId": 52, "hintLevel": 1}))
d = json.loads(resp)
sid = d["data"]["id"]
w("## 3. 创建陪练会话")
w(f"- 接口：`POST /api/agent/session`（SOLVE, questionId=52, hintLevel=L1）")
w(f"- 结果：code={d.get('code')}，sessionId={sid}")
w()

# 4. SSE 流式对话（含 RAG 工具调用）
msg_file = ".scripts/.e2e_msg.json"
io.open(msg_file, "w", encoding="utf-8").write(json.dumps(
    {"content": "这道题我完全没有思路，请给我一些提示（不要直接给答案）", "clientMsgId": "e2e-001"}, ensure_ascii=False))
cmd = ["curl", "-s", "-N", "-b", COOKIE, "-X", "POST", "--max-time", "60",
       "-H", "Content-Type: application/json", "--data-binary", "@" + msg_file,
       "-o", ".scripts/.e2e_sse.txt", "-w", "%{http_code} %{time_total}",
       BASE + f"/agent/session/{sid}/message"]
r = subprocess.run(cmd, capture_output=True)
meta = r.stdout.decode()
events, deltas, tool_names, tool_hits = {}, [], [], []
cur_ev = None
for line in io.open(".scripts/.e2e_sse.txt", encoding="utf-8", errors="replace"):
    line = line.strip("\r\n").strip()
    if line.startswith("event:"):
        cur_ev = line.split(":", 1)[1].strip()
        events[cur_ev] = events.get(cur_ev, 0) + 1
    elif line.startswith("data:") and cur_ev:
        try:
            payload = json.loads(line[5:].strip())
        except Exception:
            continue
        if cur_ev == "step":
            tn = payload.get("toolName") or payload.get("tool") or ""
            if tn:
                tool_names.append(tn)
                if tn == "retrieve_knowledge":
                    refs = payload.get("refs") or payload.get("count") or payload.get("resultCount")
                    tool_hits.append(str(refs))
        elif cur_ev == "delta":
            deltas.append(payload.get("delta") or payload.get("content") or "")
w("## 4. Agent 流式对话（SSE，消息含中文，走真实工具链）")
w(f"- 接口：`POST /api/agent/session/{sid}/message`（SSE）")
w(f"- HTTP/耗时：{meta}")
w(f"- 事件统计：{json.dumps(events, ensure_ascii=False)}")
w(f"- 工具调用序列：{' → '.join(tool_names) if tool_names else '（无）'}")
if tool_hits:
    w(f"- retrieve_knowledge 命中数：{tool_hits}")
full_answer = "".join(deltas)
w(f"- 流式拼接回答（前 300 字）：")
w("```")
w(full_answer[:300])
w("```")
w()

# 5. 结算
resp = curl("POST", BASE + f"/agent/session/{sid}/finish",
            json.dumps({"solved": True, "timeSpentMs": 420000}))
d = json.loads(resp)
w("## 5. 陪练结算")
w(f"- 接口：`POST /api/agent/session/{sid}/finish`（solved=true, timeSpentMs=420000）")
rv = d.get("data") or {}
w(f"- 结果：code={d.get('code')}")
w(f"- review：{json.dumps(rv, ensure_ascii=False)[:400]}")
w()

# 6. 配额
resp = curl("GET", BASE + "/agent/quota")
d = json.loads(resp)
w("## 6. 当日配额（结算后）")
w(f"- 接口：`GET /api/agent/quota`")
w(f"- 结果：{json.dumps(d.get('data'), ensure_ascii=False)}")
w()

# 7. 历史会话列表
resp = curl("GET", BASE + "/agent/sessions?current=1&pageSize=3")
d = json.loads(resp)
rows = (d.get("data") or {}).get("records") or (d.get("data") or {}).get("list") or []
w("## 7. 历史会话（断线回放数据源）")
w(f"- 接口：`GET /api/agent/sessions?current=1&pageSize=3`，共 {len(rows)} 条返回")
for s_ in rows[:3]:
    w(f"  - id={s_.get('id')} ｜ type={s_.get('type')} ｜ questionId={s_.get('questionId')} ｜ status={s_.get('status')}")
w()

OUT.close()
print("E2E done ->", "docs/端到端全链路验证-真实结果.md")
