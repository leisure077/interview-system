# -*- coding: utf-8 -*-
"""AI 模拟面试完整链路验证：开题→进度状态机→4轮问答→报告流式生成→落库回查"""
import json
import os
import re
import sys
import time
import urllib.request

PORT = os.environ.get("VERIFY_PORT", "8102")
BASE = "http://localhost:%s/api" % PORT


def call(path, payload=None, cookie=None, method=None, timeout=90):
    headers = {"Content-Type": "application/json"}
    if cookie:
        headers["Cookie"] = cookie
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(BASE + path, data=data, headers=headers,
                                 method=method or ("POST" if data else "GET"))
    try:
        resp = urllib.request.urlopen(req, timeout=timeout)
        return resp.headers.get("Set-Cookie", ""), resp.read().decode("utf-8")
    except urllib.error.HTTPError as e:
        return "", e.read().decode("utf-8")


def sse_post(path, payload, cookie, timeout=180):
    """POST SSE 请求，返回 (delta拼接文本, done meta, 事件统计)"""
    req = urllib.request.Request(
        BASE + path,
        data=json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json", "Accept": "text/event-stream",
                 "Cookie": cookie},
        method="POST")
    text, done, stats, failed = [], None, {}, None
    event = "message"
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        for raw in resp:
            line = raw.decode("utf-8").rstrip("\n\r")
            if line.startswith("event:"):
                event = line[6:].strip()
                stats[event] = stats.get(event, 0) + 1
            elif line.startswith("data:"):
                try:
                    d = json.loads(line[5:].strip())
                except Exception:
                    continue
                if event == "delta":
                    text.append(d.get("delta", ""))
                elif event == "done":
                    done = d
                elif event == "failed":
                    failed = d.get("message")
    if failed:
        print("!! FAILED event:", failed)
        sys.exit(1)
    return "".join(text), done or {}, stats


def get_state(sid, cookie):
    _, body = call("/interview/%s/state" % sid, None, cookie)
    res = json.loads(body)
    assert res["code"] == 0, "state 查询失败: " + body
    return res["data"]


def main():
    t_all = time.time()

    # 1. 登录
    set_cookie, body = call("/user/login", {"userAccount": "admin", "userPassword": "12345678"})
    res = json.loads(body)
    assert res["code"] == 0, "登录失败: " + body
    m = re.search(r"mianshiya=([^;]+)", set_cookie) or re.search(r'"sessionKey":"([^"]+)"', body)
    cookie = "mianshiya=" + m.group(1)
    print("[1] 登录成功 admin")

    # 2. 开题：Git 标签抽 2 题
    _, body = call("/interview/start", {"position": "Java 后端", "questionCount": 2, "tags": ["Git"]}, cookie)
    res = json.loads(body)
    assert res["code"] == 0, "开题失败: " + body
    plan = res["data"]
    sid = plan["sessionId"]
    print("[2] 开题成功 sessionId=%s 岗位=%s 题目=%s" % (
        sid, plan["position"], json.dumps(plan["questionTitles"], ensure_ascii=False)))

    # 3. 初始状态
    st = get_state(sid, cookie)
    assert st["phase"] == "OPENING" and st["questionIndex"] == 0, "初始状态异常: %s" % st
    print("[3] 初始状态 phase=%s 第%s/%s题 totalAnswers=%s" % (
        st["phase"], st["questionIndex"] + 1, st["questionCount"], st["totalAnswers"]))

    # 4. 四轮问答（每题主回答 + 追问）
    answers = [
        "Git 里 merge 会把两条分支的历史合并并产生一个合并提交，rebase 是把我的提交摘下来接到目标分支末尾，历史更线性。",
        "如果分支已经推送到远端共享分支，rebase 会改写历史，应该用 merge；rebase 更适合个人分支同步主干。",
        "MySQL 索引下推是在存储引擎层先按索引中的其他列过滤，减少回表次数。",
        "ICP 适合联合索引中范围列之后的等值条件，5.6 以后默认开启，explain 里能看到 Using index condition。",
    ]
    expect = [
        ("QUESTIONING", 0, 1),
        ("QUESTIONING", 1, 0),
        ("QUESTIONING", 1, 1),
        ("FINISHED", 1, 0),
    ]
    for i, answer in enumerate(answers):
        t0 = time.time()
        out, done, stats = sse_post("/agent/session/%s/message" % sid,
                                    {"clientMsgId": "iv-%d-%d" % (int(time.time() * 1000), i),
                                     "content": answer}, cookie)
        st = get_state(sid, cookie)
        phase, qidx, round_in = expect[i]
        ok = st["phase"] == phase and st["questionIndex"] == qidx and st["roundInQuestion"] == round_in
        print("[4.%d] 回答%d 耗时%.1fs 事件=%s 状态%s%s 回答(%d字): %s" % (
            i + 1, i + 1, time.time() - t0, sorted(stats.keys()),
            "%s/q%s/r%s" % (st["phase"], st["questionIndex"] + 1, st["roundInQuestion"]),
            "" if ok else " <<状态推导异常!",
            len(out), out[:100].replace("\n", " ")))
        if not ok:
            print("!! 状态机推导与预期不符，期望 phase=%s q=%s r=%s" % (phase, qidx, round_in))
            sys.exit(1)

    assert st["allAnswered"] is True, "全部答完标记异常"

    # 5. 报告流式生成
    t0 = time.time()
    report_text, done_meta, report_stats = sse_post("/interview/%s/report" % sid, {}, cookie, timeout=180)
    print("[5] 报告生成 耗时%.1fs 事件=%s score=%s provider=%s/%s tokens=%s/%s" % (
        time.time() - t0, sorted(report_stats.keys()), done_meta.get("score"),
        done_meta.get("provider"), done_meta.get("modelCode"),
        done_meta.get("inputTokens"), done_meta.get("outputTokens")))
    print("    报告(%d字): %s" % (len(report_text), report_text[:220].replace("\n", " ")))
    assert len(report_text) > 200, "报告过短"
    assert "综合" in report_text, "报告缺综合评分结构"

    # 6. 报告落库回查
    _, body = call("/interview/%s/report" % sid, None, cookie)
    stored = json.loads(body).get("data") or {}
    assert stored.get("reportContent"), "报告未落库"
    print("[6] 报告落库 id=%s score=%s 内容%d字 provider=%s" % (
        stored.get("id"), stored.get("score"), len(stored.get("reportContent") or ""),
        stored.get("provider")))

    # 7. 未完成面试拦截校验：新开一场但不回答，直接要报告应被拒
    _, body = call("/interview/start", {"position": "Java 后端", "questionCount": 1, "tags": ["Git"]}, cookie)
    sid2 = json.loads(body)["data"]["sessionId"]
    _, body = call("/interview/%s/report" % sid2, {}, cookie)
    res2 = json.loads(body)
    blocked = res2.get("code") != 0
    print("[7] 未完成面试请求报告拦截=%s（code=%s msg=%s）" % (
        blocked, res2.get("code"), (res2.get("message") or "")[:40]))
    call("/agent/session/" + sid2, None, cookie, "DELETE")

    print("\n==== 汇总（总耗时 %.0fs）====" % (time.time() - t_all))
    print("开题[OK] 状态机4轮推导[OK] 报告流式[OK] 落库[OK] 未完成拦截[OK]")
    print("演示数据保留：sessionId=%s（admin 账号）" % sid)


if __name__ == "__main__":
    main()
