# -*- coding: utf-8 -*-
"""RAG 检索评测回归集：登录 admin → 逐条调 /rag/debug/search → 计算 Recall@5 + MRR → 输出 Markdown 报告。

用法：python eval_rag.py [BASE] [label]
  BASE 默认 http://localhost:8101/api（沙箱验证时传 8102）
  label 可选（如 baseline / rerank）：写入报告标题，并输出到 docs/RAG检索评测报告-{label}.md；
  不传则覆盖写 docs/RAG检索评测报告.md
数据集：同目录 rag_golden.json（对口/近似判分，无关只记录 top1 供人工审阅）。
"""
import json
import os
import sys
import time
import urllib.request

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8101/api"
LABEL = sys.argv[2] if len(sys.argv) > 2 else ""
HERE = os.path.dirname(os.path.abspath(__file__))
GOLDEN = os.path.join(HERE, "rag_golden.json")
REPORT = os.path.join(HERE, "..", "docs",
                      "RAG检索评测报告-%s.md" % LABEL if LABEL else "RAG检索评测报告.md")
K = 5


def call(path, payload=None, cookie=None):
    headers = {"Content-Type": "application/json"}
    if cookie:
        headers["Cookie"] = cookie
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(BASE + path, data=data, headers=headers,
                                 method="POST" if data else "GET")
    try:
        resp = urllib.request.urlopen(req, timeout=60)
        return resp.headers.get("Set-Cookie", ""), resp.read().decode("utf-8")
    except urllib.error.HTTPError as e:
        return "", e.read().decode("utf-8")


def search(query, cookie):
    _, body = call("/rag/debug/search", {"query": query}, cookie)
    d = json.loads(body)
    if d.get("code") != 0:
        raise RuntimeError("search failed: %s" % body)
    return d["data"]


def to_int(v):
    """后端 JsonConfig 把 Long 全局序列化成字符串（防精度丢失），这里统一转回 int"""
    if v is None:
        return None
    try:
        return int(v)
    except (TypeError, ValueError):
        return None


def question_ranks(hits, expected):
    """题目级排名：同一题多切片取最高名次（1-based）"""
    seen = set()
    for i, h in enumerate(hits):
        qid = to_int(h.get("questionId"))
        if qid in seen:
            continue
        seen.add(qid)
        if qid == expected:
            return i + 1
    return None


def main():
    cookie, body = call("/user/login", {"userAccount": "admin", "userPassword": "12345678"})
    if json.loads(body).get("code") != 0:
        print("LOGIN FAILED:", body)
        sys.exit(1)
    print("login ok")

    with open(GOLDEN, encoding="utf-8") as f:
        dataset = json.load(f)

    rows = []
    for case in dataset["cases"]:
        t0 = time.time()
        hits = search(case["query"], cookie)
        cost = int((time.time() - t0) * 1000)
        row = {"id": case["id"], "type": case["type"], "query": case["query"],
               "expected": case["expected"], "ms": cost, "hits": len(hits)}
        if case["expected"] is not None:
            rank = question_ranks(hits, case["expected"])
            row["rank"] = rank
            row["recall5"] = 1 if rank and rank <= K else 0
            row["mrr"] = 1.0 / rank if rank else 0.0
            row["top1"] = (hits[0]["questionId"], hits[0]["title"]) if hits else None
        else:
            row["top1"] = (hits[0]["questionId"], hits[0]["title"], round(hits[0]["score"], 3)) if hits else None
        rows.append(row)
        print("done %s ms=%d" % (row["id"], cost))

    judged = [r for r in rows if r["type"] != "无关"]
    recall = sum(r["recall5"] for r in judged) / len(judged)
    mrr = sum(r["mrr"] for r in judged) / len(judged)
    by_type = {}
    for t in ("对口", "近似"):
        sub = [r for r in judged if r["type"] == t]
        by_type[t] = (sum(r["recall5"] for r in sub) / len(sub), sum(r["mrr"] for r in sub) / len(sub))

    lines = []
    lines.append("# RAG 检索评测报告（回归集 v1%s）\n" % (" · " + LABEL if LABEL else ""))
    lines.append("> 可复现：`python .scripts/eval_rag.py [BASE]`，数据集 `.scripts/rag_golden.json`（20 条：对口 8 / 近似 8 / 无关 4）。")
    lines.append("> 指标：题目级 Recall@%d 与 MRR（同一题多切片取最高名次）；无关 query 不判分，仅人工审阅 top1。\n" % K)
    lines.append("## 总体结果\n")
    lines.append("| 指标 | 数值 |")
    lines.append("| --- | --- |")
    lines.append("| Recall@%d（对口+近似，16 条） | %.1f%% |" % (K, recall * 100))
    lines.append("| MRR（同上） | %.3f |" % mrr)
    lines.append("| 平均单次检索耗时(ms) | %d |" % (sum(r["ms"] for r in rows) / len(rows)))
    for t, (r, m) in by_type.items():
        lines.append("| Recall@%d（%s） | %.1f%% |" % (K, t, r * 100))
        lines.append("| MRR（%s） | %.3f |" % (t, m))
    lines.append("\n## 逐条明细\n")
    lines.append("| id | 类型 | query | 期望题 | 题目级排名 | Recall@%d | 耗时(ms) |" % K)
    lines.append("| --- | --- | --- | --- | --- | --- | --- |")
    for r in judged:
        lines.append("| %s | %s | %s | %s | %s | %s | %d |" % (
            r["id"], r["type"], r["query"], r["expected"],
            r["rank"] if r["rank"] else "-",
            "Y" if r["recall5"] else "N", r["ms"]))
    lines.append("\n### 无关 query 的 top1（人工审阅区）\n")
    lines.append("| id | query | top1 题 | top1 标题 | RRF 分 |")
    lines.append("| --- | --- | --- | --- | --- |")
    for r in rows:
        if r["type"] == "无关" and r["top1"]:
            lines.append("| %s | %s | %s | %s | %s |" % (
                r["id"], r["query"], r["top1"][0], r["top1"][1], r["top1"][2]))

    report = "\n".join(lines) + "\n"
    with open(REPORT, "w", encoding="utf-8", newline="\n") as f:
        f.write(report)
    print("SUMMARY recall@%d=%.1f%% mrr=%.3f exact=%.1f%% para=%.1f%%" % (
        K, recall * 100, mrr, by_type["对口"][0] * 100, by_type["近似"][0] * 100))
    print("report written:", os.path.abspath(REPORT))


if __name__ == "__main__":
    main()
