# -*- coding: utf-8 -*-
"""MCP 端点验证：SSE 建连 → initialize → tools/list → tools/call，含 Bearer 鉴权矩阵。

覆盖 tasks.md 的 TR-6.1 ~ TR-6.4：
- 站内 cookie 走全链路；
- 无鉴权被拒；
- 有效 Bearer（无 cookie）走全链路；
- 无效 Bearer 被拒。
"""
import json
import os
import sys
import urllib.error
import urllib.request

PORT = os.environ.get("VERIFY_PORT", "8101")
BASE = "http://localhost:%s/api" % PORT
API_KEY = os.environ.get("MCP_API_KEY", "local-dev-mcp-key")


def call(path, payload=None, cookie=None, headers=None, method=None, timeout=30):
    hdrs = {"Content-Type": "application/json"}
    if cookie:
        hdrs["Cookie"] = cookie
    if headers:
        hdrs.update(headers)
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(BASE + path, data=data, headers=hdrs,
                                 method=method or ("POST" if data else "GET"))
    try:
        resp = urllib.request.urlopen(req, timeout=timeout)
        return resp.status, resp.headers.get("Set-Cookie", ""), resp.read().decode("utf-8")
    except urllib.error.HTTPError as e:
        return e.code, "", e.read().decode("utf-8")


def login(account="user3", password="12345678"):
    _status, cookie, body = call("/user/login", {"userAccount": account, "userPassword": password})
    assert json.loads(body).get("code") == 0, "登录失败: " + body
    return cookie.split(";")[0]


class SseCursor:
    """一条 SSE 连接：持有响应流与 POST endpoint"""

    def __init__(self, resp, endpoint):
        self.resp = resp
        self.endpoint = endpoint

    def read_message(self, want_id, timeout_lines=600):
        event = "message"
        for _ in range(timeout_lines):
            raw = self.resp.readline()
            if not raw:
                return None
            line = raw.decode("utf-8").rstrip("\n\r")
            if line.startswith("event:"):
                event = line[6:].strip()
            elif line.startswith("data:") and event == "message":
                try:
                    payload = json.loads(line[5:].strip())
                except Exception:
                    continue
                if want_id is None or payload.get("id") == want_id:
                    return payload
        return None


def open_sse(cookie=None, bearer=None):
    headers = {"Accept": "text/event-stream"}
    if cookie:
        headers["Cookie"] = cookie
    if bearer:
        headers["Authorization"] = "Bearer " + bearer
    req = urllib.request.Request(BASE + "/mcp/sse", headers=headers, method="GET")
    try:
        resp = urllib.request.urlopen(req, timeout=30)
    except urllib.error.HTTPError as e:
        return None, e.code, e.read().decode("utf-8")
    event = "message"
    first = None
    while True:
        raw = resp.readline()
        if not raw:
            return None, 200, (first or "SSE 未下发 endpoint 事件")
        line = raw.decode("utf-8").rstrip("\n\r")
        if first is None:
            first = line
        if line.startswith("event:"):
            event = line[6:].strip()
        elif line.startswith("data:") and event == "endpoint":
            return SseCursor(resp, line[5:].strip()), 200, ""
        elif line.startswith("{"):
            return None, 200, line + resp.read().decode("utf-8")


def post_rpc(cursor, payload, cookie=None, bearer=None):
    headers = {"Content-Type": "application/json"}
    if cookie:
        headers["Cookie"] = cookie
    if bearer:
        headers["Authorization"] = "Bearer " + bearer
    endpoint = cursor.endpoint
    if endpoint.startswith("/api"):
        url = "http://localhost:%s%s" % (PORT, endpoint)
    else:
        url = BASE + "/" + endpoint.lstrip("/")
    req = urllib.request.Request(url, data=json.dumps(payload).encode("utf-8"),
                                 headers=headers, method="POST")
    try:
        resp = urllib.request.urlopen(req, timeout=60)
        return resp.status
    except urllib.error.HTTPError as e:
        return e.code


def rpc(cursor, rpc_id, method, params=None, cookie=None, bearer=None):
    payload = {"jsonrpc": "2.0", "id": rpc_id, "method": method}
    if params is not None:
        payload["params"] = params
    status = post_rpc(cursor, payload, cookie=cookie, bearer=bearer)
    assert status == 202, "POST 应返回 202，实际 %s" % status
    resp = cursor.read_message(rpc_id)
    assert resp is not None, "SSE 未收到 id=%s 的响应" % rpc_id
    return resp


def expect_reject(label, **kwargs):
    cursor, status, body = open_sse(**kwargs)
    assert cursor is None, "%s：不应建立 SSE 连接" % label
    assert status != 200 or "code" in body, "%s：未返回鉴权错误 %s %s" % (label, status, body)
    print("[OK] %s 被拒: %s" % (label, body[:120]))


def main():
    cookie = login()
    print("[OK] 登录成功")

    # TR-6.1 全链路（cookie）
    cursor, status, body = open_sse(cookie=cookie)
    assert cursor is not None, "SSE 建连失败 %s %s" % (status, body)
    print("[OK] SSE 建连，endpoint =", cursor.endpoint)

    init = rpc(cursor, 1, "initialize",
               {"protocolVersion": "2024-11-05", "capabilities": {},
                "clientInfo": {"name": "verify", "version": "0.1"}}, cookie=cookie)
    assert init.get("result", {}).get("serverInfo", {}).get("name") == "mianshiya-mcp", init
    print("[OK] initialize:", init["result"]["serverInfo"])

    tools = rpc(cursor, 2, "tools/list", cookie=cookie)
    names = [t["name"] for t in tools["result"]["tools"]]
    assert set(names) >= {"list_question_banks", "get_question_bank", "create_question_bank"}, names
    print("[OK] tools/list:", names)

    listed = rpc(cursor, 3, "tools/call",
                 {"name": "list_question_banks", "arguments": {"keyword": "Java", "limit": 3}}, cookie=cookie)
    assert listed.get("result", {}).get("isError") is False, listed
    text = listed["result"]["content"][0]["text"]
    assert "items" in text, text
    print("[OK] tools/call list_question_banks:", text[:160])

    created = rpc(cursor, 4, "tools/call",
                  {"name": "create_question_bank",
                   "arguments": {"title": "MCP 验证题库", "description": "自动化验证生成"}}, cookie=cookie)
    ctext = created["result"]["content"][0]["text"]
    assert created["result"]["isError"] is False, ctext
    assert "/bank/" in ctext, ctext
    print("[OK] tools/call create_question_bank:", ctext)

    # TR-6.2 无鉴权
    expect_reject("无鉴权")

    # TR-6.4 有效 Bearer（无 cookie）
    bcursor, status, body = open_sse(bearer=API_KEY)
    assert bcursor is not None, "Bearer 建连失败 %s %s" % (status, body)
    print("[OK] Bearer 建连，endpoint =", bcursor.endpoint)
    binit = rpc(bcursor, 11, "initialize",
                {"protocolVersion": "2024-11-05", "capabilities": {},
                 "clientInfo": {"name": "verify", "version": "0.1"}}, bearer=API_KEY)
    assert binit.get("result") is not None, binit
    btools = rpc(bcursor, 12, "tools/list", bearer=API_KEY)
    assert len(btools["result"]["tools"]) >= 3, btools
    blist = rpc(bcursor, 13, "tools/call",
                {"name": "list_question_banks", "arguments": {"keyword": "Java", "limit": 2}}, bearer=API_KEY)
    assert blist["result"]["isError"] is False, blist
    print("[OK] Bearer 全链路通过")

    # TR-6.4 无效 Bearer
    expect_reject("无效 Bearer", bearer="wrong-key")

    print("\nALL MCP CHECKS PASSED")


if __name__ == "__main__":
    sys.exit(main())
