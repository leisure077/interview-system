#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
RAG 回归集量化脚本
==================

评估对象：BM25 + 向量 混合检索 → RRF 融合 → rerank 精排 三段式链路
数据源  ：ES 拉取 question_chunk_v1 / TITLE chunks → 每道题 title 当 query
GroundTruth：tags 伪标注（tags 有交集的其他题视为 positives）

用法:
    # 1. OFF 基线（默认）
    python rag_eval.py --mode off

    # 2. ON 对比（拿到真实 AI_RERANK_API_KEY 后）
    python rag_eval.py --mode on

    # 3. 差异报告（先跑 off 再跑 on 后）
    python rag_eval.py --mode compare

    # 4. 指定后端日志路径（用于解析耗时 p50/p95）
    python rag_eval.py --mode off --log ../startup_quant2.log

输出:
    rag_eval_off.json   # OFF 基线：per-query 指标 + 汇总 + 耗时分位数
    rag_eval_on.json    # ON 数据（有 Key 后才有）
    rag_eval_compare.md # 差异报告（compare 模式生成）

设计约束:
- 不依赖任何人工标注数据，tags 交集自动生成 ground truth
- ON 侧接口预留：有 Key 后直接改环境变量重跑，无需改脚本
- 耗时分位数从后端 INFO 日志解析 [RAG] bm25=Xms vec=Yms ... total=Zms
"""

import argparse
import json
import math
import os
import re
import sys
import time
from collections import defaultdict
from datetime import datetime
from pathlib import Path

import requests

# ============================================================
# 配置
# ============================================================
ES_URL = "http://localhost:9200"
RAG_ENDPOINT = "http://localhost:8101/api/rag/debug/search"
INDEX = "question_chunk_v1"
TOP_K = 5  # 必须和 yml 里 mianshiya.rag.topK 一致
REQUEST_TIMEOUT = 15  # 单请求超时（秒）
LOG_PATTERN = re.compile(
    r"\[RAG\] query\.len=(\d+)\s+rerank=(true|false)\s+candidates=(\d+).+?(\d+)\s+"
    r"bm25=(\d+)ms\s+vec=(\d+)ms\s+rrf=(\d+)ms\s+rerank=(\d+)ms\s+total=(\d+)ms"
)

# ============================================================
# 数据源：ES 拉 TITLE chunks → questionId + title + tags
# ============================================================
def load_queries_from_es():
    """从 ES 拉所有题目（以 TITLE chunk 为唯一标识）"""
    body = {
        "size": 200,
        "_source": ["questionId", "title", "tags"],
        "query": {"terms": {"chunkType": ["TITLE"]}}
    }
    r = requests.post(f"{ES_URL}/{INDEX}/_search", json=body, timeout=10)
    r.raise_for_status()
    hits = r.json()["hits"]["hits"]
    queries = []
    for h in hits:
        src = h["_source"]
        tags_raw = src.get("tags") or []
        # ES 返回的 tags 可能是字符串 '["Java","基础"]' 或 list
        if isinstance(tags_raw, str):
            try:
                tags_raw = json.loads(tags_raw)
            except Exception:
                tags_raw = []
        qid = int(src["questionId"])
        queries.append({
            "questionId": qid,
            "title": src.get("title", "").strip(),
            "tags": set(t.strip() for t in tags_raw if t and t.strip()),
        })
    return queries


def build_ground_truth(queries):
    """
    对每道题 Q，ground truth positives = tags ∩ Q.tags ≠ ∅ 的其他题（排除自己）。
    tags 为空的题无法生成 positives，跳过（单 query 评估）。
    """
    qmap = {q["questionId"]: q for q in queries}
    gt = {}
    for q in queries:
        qid = q["questionId"]
        pos = set()
        for other in queries:
            if other["questionId"] == qid:
                continue
            if q["tags"] and q["tags"] & other["tags"]:
                pos.add(other["questionId"])
        gt[qid] = sorted(pos)
    return gt


# ============================================================
# 调后端检索
# ============================================================
def call_rag(query_text, exclude_qid=None):
    """调 RagDebugController，返回 hits 列表"""
    body = {"query": query_text, "excludeQuestionId": exclude_qid}
    try:
        r = requests.post(RAG_ENDPOINT, json=body, timeout=REQUEST_TIMEOUT)
        r.raise_for_status()
        data = r.json()
        if data.get("code") != 0:
            return None, f"biz_error:{data.get('code')}"
        hits = data.get("data") or []
        result = []
        for h in hits:
            result.append({
                "questionId": h.get("questionId"),
                "score": h.get("score", 0),
                "chunkType": h.get("chunkType"),
            })
        return result, None
    except requests.Timeout:
        return None, "timeout"
    except Exception as e:
        return None, f"http_error:{e}"


# ============================================================
# 指标计算
# ============================================================
def recall_at_k(hits_qids, positives, k):
    """召回率：topK 中命中的 positives 占 positives 总数的比例"""
    pos_set = set(positives)
    if not pos_set:
        return 1.0  # 无 positives 视为满分（无法评估）
    hits_in_k = set(hits_qids[:k])
    hit_positives = hits_in_k & pos_set
    return len(hit_positives) / len(pos_set)


def mrr(hits_qids, positives):
    """Mean Reciprocal Rank：第一个 positive 的倒数排名"""
    pos_set = set(positives)
    if not pos_set:
        return 1.0
    for i, qid in enumerate(hits_qids, 1):
        if qid in pos_set:
            return 1.0 / i
    return 0.0


def hit_rate_at_k(hits_qids, positives, k):
    """topK 里是否至少有 1 个 positive"""
    pos_set = set(positives)
    if not pos_set:
        return 1.0
    return 1.0 if (set(hits_qids[:k]) & pos_set) else 0.0


def evaluate_query(hits, positives, ks=(1, 3, 5)):
    """单 query 的各项指标（question 级别：按 questionId 去重，chunk 出现一次即命中）"""
    # questionId 统一转 int，避免 JSON 序列化导致 str/int 类型不匹配
    def _to_int(v):
        try:
            return int(v)
        except Exception:
            return None
    # 按 questionId 去重，保持首次出现顺序（chunk 级别检索 → question 级别评估）
    seen = set()
    dedup_qids = []
    for h in hits:
        q = _to_int(h["questionId"])
        if q is not None and q not in seen:
            seen.add(q)
            dedup_qids.append(q)
    positives_set = set(int(p) for p in positives)
    result = {}
    for k in ks:
        result[f"recall@{k}"] = recall_at_k(dedup_qids, positives_set, k)
        result[f"hit_rate@{k}"] = hit_rate_at_k(dedup_qids, positives_set, k)
    result["mrr"] = mrr(dedup_qids, positives_set)
    result["positives_count"] = len(positives_set)
    result["hits_count"] = len(dedup_qids)
    result["hits_qids"] = dedup_qids
    result["positives"] = sorted(positives_set)
    return result


# ============================================================
# 后端日志解析（耗时分位数）
# ============================================================
def parse_latency_from_log(log_path):
    """
    从后端 INFO 日志解析 [RAG] 行，抽各阶段耗时。
    返回 dict: { rerank_true: {...}, rerank_false: {...} }
    """
    if not log_path or not Path(log_path).exists():
        return None
    # 取最新的 log 文件如果是目录
    p = Path(log_path)
    if p.is_dir():
        logs = sorted(p.glob("startup*.log"), key=lambda f: f.stat().st_mtime, reverse=True)
        if not logs:
            return None
        p = logs[0]

    buckets = {"true": defaultdict(list), "false": defaultdict(list)}
    try:
        with open(p, "r", encoding="utf-8", errors="replace") as f:
            for line in f:
                m = LOG_PATTERN.search(line)
                if not m:
                    continue
                query_len, rerank, cand_in, cand_out, bm25, vec, rrf, rerank_ms, total = m.groups()
                stage = buckets[rerank]
                stage["bm25"].append(int(bm25))
                stage["vec"].append(int(vec))
                stage["rrf"].append(int(rrf))
                stage["rerank_call"].append(int(rerank_ms))
                stage["total"].append(int(total))
    except Exception as e:
        print(f"  [!] 日志解析失败: {e}", file=sys.stderr)
        return None

    def pct(vals, p):
        if not vals:
            return None
        s = sorted(vals)
        idx = min(len(s) - 1, max(0, int(round(len(s) * p / 100.0)) - 1))
        return s[idx]

    out = {}
    for mode, data in buckets.items():
        if not data["total"]:
            continue
        stages = {}
        for stage_name in ["bm25", "vec", "rrf", "rerank_call", "total"]:
            vals = data[stage_name]
            stages[stage_name] = {
                "count": len(vals),
                "mean": round(sum(vals) / len(vals), 1),
                "p50": pct(vals, 50),
                "p95": pct(vals, 95),
                "p99": pct(vals, 99),
                "max": max(vals),
            }
        out[f"rerank_{mode}"] = stages
    return out


# ============================================================
# 汇总
# ============================================================
def summarize(per_query):
    """汇总所有 query 的指标（mean / median / std）"""
    metric_names = [k for k in per_query[0].keys()
                    if k.startswith("recall@") or k.startswith("hit_rate@") or k == "mrr"]
    summary = {}
    for m in metric_names:
        vals = [q[m] for q in per_query]
        summary[m] = {
            "mean": round(sum(vals) / len(vals), 4),
            "median": round(sorted(vals)[len(vals) // 2], 4),
            "min": round(min(vals), 4),
            "max": round(max(vals), 4),
        }
    return summary


# ============================================================
# 主流程
# ============================================================
def run(mode, log_path=None, limit=None):
    print(f"{'='*60}")
    print(f"  RAG 回归量化  mode={mode}  topK={TOP_K}")
    print(f"  ES={ES_URL}  endpoint={RAG_ENDPOINT}")
    print(f"{'='*60}")

    # 1. 拉 query 集合
    print("\n[1/5] 从 ES 拉取 query 集合...")
    queries = load_queries_from_es()
    print(f"  ↳ 共 {len(queries)} 道题（TITLE chunks）")

    # 2. 构造 ground truth
    print("\n[2/5] 构造 tags 伪 ground truth...")
    gt = build_ground_truth(queries)
    # 统计有 positives 的 query 数
    has_pos = sum(1 for pid, pos in gt.items() if pos)
    print(f"  ↳ {has_pos}/{len(queries)} 道题有可评估的 positives")
    print(f"  ↳ 平均 positives 数: {sum(len(v) for v in gt.values())/max(has_pos,1):.1f}")

    # 3. 逐 query 调检索
    print(f"\n[3/5] 逐 query 调检索...")
    per_query = []
    errors = 0
    run_queries = queries[:limit] if limit else queries
    t0 = time.time()
    for i, q in enumerate(run_queries):
        if (i + 1) % 20 == 0 or i == 0:
            elapsed = time.time() - t0
            eta = elapsed / (i + 1) * (len(run_queries) - i - 1) if i > 0 else 0
            print(f"  [{i+1}/{len(run_queries)}] elapsed={elapsed:.1f}s eta={eta:.0f}s", end="\r")
        hits, err = call_rag(q["title"], exclude_qid=q["questionId"])
        if err:
            errors += 1
            per_query.append({
                "questionId": q["questionId"],
                "title": q["title"],
                "tags": sorted(q["tags"]),
                "positives": gt.get(q["questionId"], []),
                "error": err,
            })
            continue
        positives = gt.get(q["questionId"], [])
        metrics = evaluate_query(hits, positives)
        metrics["questionId"] = q["questionId"]
        metrics["title"] = q["title"]
        metrics["tags"] = sorted(q["tags"])
        metrics["hits_count"] = len(hits)
        per_query.append(metrics)
        # 小节流，避免打爆（虽然是本地）
        time.sleep(0.02)

    print(f"\n  ↳ 完成  errors={errors}  elapsed={time.time()-t0:.1f}s")

    # 4. 汇总指标
    print("\n[4/5] 汇总指标...")
    valid = [q for q in per_query if "error" not in q and q.get("positives_count", 0) > 0]
    summary = summarize(valid) if valid else {}

    # 5. 解析耗时
    print(f"\n[5/5] 解析后端耗时...")
    latency = parse_latency_from_log(log_path)
    if latency:
        print(f"  ↳ 已解析 {sum(b['total']['count'] for b in latency.values())} 条 [RAG] 日志")
    else:
        print("  ↳ 未解析到耗时日志（log_path 不存在或后端还没跑过请求）")

    # 组装输出
    report = {
        "mode": mode,
        "generated_at": datetime.now().isoformat(),
        "endpoint": RAG_ENDPOINT,
        "top_k": TOP_K,
        "queries_total": len(run_queries),
        "queries_valid": len(valid),
        "queries_with_errors": errors,
        "summary": summary,
        "latency": latency,
        "per_query": per_query,
    }

    out_file = f"rag_eval_{mode}.json"
    with open(out_file, "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=2)
    print(f"\n✅ 已写入 {out_file}")

    return report


def compare():
    """读 off/on 两个文件，输出差异报告"""
    off_file = Path("rag_eval_off.json")
    on_file = Path("rag_eval_on.json")
    if not off_file.exists():
        print("❌ 缺少 rag_eval_off.json，请先跑 python rag_eval.py --mode off")
        sys.exit(1)
    if not on_file.exists():
        print("❌ 缺少 rag_eval_on.json，需要 AI_RERANK_API_KEY 跑 python rag_eval.py --mode on")
        print("   先展示 OFF 基线快照：")
        with open(off_file, encoding="utf-8") as f:
            off = json.load(f)
        print_summary(off)
        sys.exit(0)

    with open(off_file, encoding="utf-8") as f:
        off = json.load(f)
    with open(on_file, encoding="utf-8") as f:
        on = json.load(f)

    lines = ["# RAG 回归量化 差异报告", ""]
    lines.append(f"生成时间: {datetime.now().isoformat()}")
    lines.append("")

    lines.append("## 检索质量对比")
    lines.append("")
    lines.append("| 指标 | OFF (RRF) | ON (+rerank) | Δ | 趋势 |")
    lines.append("|------|-----------|--------------|---|------|")
    all_metrics = sorted(set(off["summary"].keys()) | set(on["summary"].keys()))
    for m in all_metrics:
        o = off["summary"].get(m, {}).get("mean", "-")
        n = on["summary"].get(m, {}).get("mean", "-")
        if isinstance(o, (int, float)) and isinstance(n, (int, float)):
            delta = round(n - o, 4)
            arrow = "↑" if delta > 0 else ("↓" if delta < 0 else "→")
            lines.append(f"| {m} | {o:.4f} | {n:.4f} | {delta:+.4f} | {arrow} |")
        else:
            lines.append(f"| {m} | {o} | {n} | - | - |")

    lines.append("")
    lines.append("## 耗时对比")
    lines.append("")
    lines.append("| 阶段 | OFF p50 | OFF p95 | ON p50 | ON p95 |")
    lines.append("|------|---------|---------|--------|--------|")
    for stage in ["bm25", "vec", "rrf", "rerank_call", "total"]:
        o_lat = (off.get("latency") or {}).get("rerank_false", {}).get(stage, {})
        n_lat = (on.get("latency") or {}).get("rerank_true", {}).get(stage, {})
        o50, o95 = o_lat.get("p50"), o_lat.get("p95")
        n50, n95 = n_lat.get("p50"), n_lat.get("p95")
        lines.append(f"| {stage} | {o50}ms | {o95}ms | {n50}ms | {n95}ms |")

    lines.append("")
    lines.append("## Per-query 差异最大的 Top 10（MRR 下降）")
    lines.append("")
    off_q = {q["questionId"]: q for q in off["per_query"]}
    on_q = {q["questionId"]: q for q in on["per_query"]}
    diffs = []
    for qid, oq in off_q.items():
        nq = on_q.get(qid)
        if not nq or "error" in oq or "error" in nq:
            continue
        if "mrr" not in oq or "mrr" not in nq:
            continue
        diffs.append((oq["title"], qid, oq["mrr"], nq["mrr"], nq["mrr"] - oq["mrr"]))
    diffs.sort(key=lambda x: x[4])  # 最差的排最前
    lines.append("| query | qid | OFF MRR | ON MRR | Δ |")
    lines.append("|-------|-----|---------|--------|---|")
    for title, qid, om, nm, d in diffs[:10]:
        t = title[:30]
        lines.append(f"| {t} | {qid} | {om:.3f} | {nm:.3f} | {d:+.3f} |")

    lines.append("")
    lines.append("## Per-query 提升最大的 Top 10（MRR 上升）")
    lines.append("")
    lines.append("| query | qid | OFF MRR | ON MRR | Δ |")
    lines.append("|-------|-----|---------|--------|---|")
    for title, qid, om, nm, d in diffs[-10:][::-1]:
        t = title[:30]
        lines.append(f"| {t} | {qid} | {om:.3f} | {nm:.3f} | {d:+.3f} |")

    md_file = "rag_eval_compare.md"
    with open(md_file, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))
    print(f"✅ 差异报告已写入 {md_file}")
    print("\n" + "\n".join(lines[:30]))


def print_summary(report):
    """快速打印汇总指标"""
    print(f"\n{'='*50}")
    print(f"  RAG {report['mode'].upper()} 基线快照")
    print(f"{'='*50}")
    s = report["summary"]
    for m, v in s.items():
        print(f"  {m:15s}  mean={v['mean']:.4f}  median={v['median']:.4f}  min={v['min']:.4f}  max={v['max']:.4f}")
    lat = report.get("latency")
    if lat:
        print(f"\n  耗时分位数 (ms):")
        for mode, stages in lat.items():
            print(f"    [{mode}]")
            for stage_name, v in stages.items():
                print(f"      {stage_name:12s}  p50={v['p50']}  p95={v['p95']}  p99={v['p99']}  mean={v['mean']}  count={v['count']}")


def main():
    global RAG_ENDPOINT, ES_URL
    ap = argparse.ArgumentParser(description="RAG 回归集量化脚本")
    ap.add_argument("--mode", choices=["off", "on", "compare"], default="off",
                    help="off=RRF 基线, on=RRF+rerank, compare=差异报告")
    ap.add_argument("--log", default=None,
                    help="后端 startup*.log 路径或目录，用于解析耗时 p50/p95")
    ap.add_argument("--limit", type=int, default=None,
                    help="只跑前 N 条 query（快速验证用）")
    ap.add_argument("--endpoint", default=RAG_ENDPOINT, help="RAG debug 端点")
    ap.add_argument("--es", default=ES_URL, help="ES 地址")
    args = ap.parse_args()

    RAG_ENDPOINT = args.endpoint
    ES_URL = args.es

    if args.mode == "compare":
        compare()
        return

    report = run(args.mode, log_path=args.log, limit=args.limit)
    print_summary(report)


if __name__ == "__main__":
    main()
