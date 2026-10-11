#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把 JMeter 的 .jtl 和一轮压测前后的 /api/cache/stats 计数器合并成一行行 CSV，追加到 results/per_label.csv。

由 run_perf.sh 调用；单独跑也可以，用来重算历史轮次（例如改了列之后）。
"""
import argparse
import csv
import json
import math
import os
import sys
from collections import Counter

FIELDS = [
    "round_id", "tag", "scenario", "threads", "duration", "measured_seconds",
    "total_requests", "throughput", "label", "n", "avg_ms", "p50_ms", "p95_ms", "p99_ms",
    "max_ms", "err_pct", "business_classes", "l1_hit", "l2_hit", "null_hit", "loaded",
    "lock_skipped", "hit_rate", "sql_count", "sql_per_request", "jtl",
]

CACHE_COUNTERS = ["l1Hit", "l2Hit", "nullHit", "loaded", "lockSkipped"]


def percentile(sorted_values, q):
    if not sorted_values:
        return 0
    idx = max(0, min(len(sorted_values) - 1, math.ceil(q * len(sorted_values)) - 1))
    return sorted_values[idx]


def read_stats(path):
    with open(path, encoding="utf-8") as f:
        payload = json.load(f)
    if payload.get("code") != 0:
        sys.exit("stats 文件不是成功响应: %s" % path)
    return {k: int(payload["data"][k]) for k in CACHE_COUNTERS}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--jtl", required=True)
    ap.add_argument("--round-id", required=True)
    ap.add_argument("--tag", required=True)
    ap.add_argument("--scenario", required=True)
    ap.add_argument("--threads", required=True)
    ap.add_argument("--duration", required=True)
    ap.add_argument("--before", required=True, help="压测前 /api/cache/stats 原始 JSON")
    ap.add_argument("--after", required=True, help="压测后 /api/cache/stats 原始 JSON")
    ap.add_argument("--sql-count", type=int, default=-1)
    ap.add_argument("--out", required=True)
    args = ap.parse_args()

    samples = []
    by_label = {}
    with open(args.jtl, encoding="utf-8", newline="") as f:
        reader = csv.DictReader(f)
        for row in reader:
            try:
                ts = int(row["timeStamp"])
                elapsed = int(row["elapsed"])
            except (KeyError, ValueError):
                continue
            label = row["label"].strip()
            ok = row["success"] == "true"
            msg = (row.get("responseMessage") or "").strip() or "-"
            samples.append((ts, elapsed))
            stat = by_label.setdefault(label, {"times": [], "err": 0, "msgs": Counter()})
            stat["times"].append(elapsed)
            stat["msgs"][msg] += 1
            if not ok:
                stat["err"] += 1

    if not samples:
        sys.exit("jtl 里没有样本: %s" % args.jtl)

    first = min(ts for ts, _ in samples)
    last = max(ts + e for ts, e in samples)
    measured = max((last - first) / 1000.0, 1e-9)
    total = len(samples)

    before_path, after_path = args.before, args.after
    delta = None
    if os.path.exists(before_path) and os.path.exists(after_path):
        before, after = read_stats(before_path), read_stats(after_path)
        delta = {k: after[k] - before[k] for k in CACHE_COUNTERS}
    # 基线构建没有 /cache/stats 接口，计数器列留空而不是填 0，避免读表的人当成"命中 0 次"
    if delta:
        reads = sum(delta.values())
        hit_rate = "%.4f" % ((delta["l1Hit"] + delta["l2Hit"] + delta["nullHit"]) / reads) if reads else ""
        cache_cols = {
            "l1_hit": delta["l1Hit"],
            "l2_hit": delta["l2Hit"],
            "null_hit": delta["nullHit"],
            "loaded": delta["loaded"],
            "lock_skipped": delta["lockSkipped"],
            "hit_rate": hit_rate,
        }
    else:
        cache_cols = {k: "" for k in ["l1_hit", "l2_hit", "null_hit", "loaded", "lock_skipped", "hit_rate"]}
    sql_count = args.sql_count
    sql_per_request = (sql_count / total) if (sql_count >= 0 and total) else ""

    write_header = not os.path.exists(args.out) or os.path.getsize(args.out) == 0
    with open(args.out, "a", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=FIELDS)
        if write_header:
            writer.writeheader()
        for label, stat in sorted(by_label.items(), key=lambda kv: -len(kv[1]["times"])):
            times = sorted(stat["times"])
            n = len(times)
            writer.writerow({
                "round_id": args.round_id,
                "tag": args.tag,
                "scenario": args.scenario,
                "threads": args.threads,
                "duration": args.duration,
                "measured_seconds": "%.1f" % measured,
                "total_requests": total,
                "throughput": "%.1f" % (total / measured),
                "label": label,
                "n": n,
                "avg_ms": round(sum(times) / n, 1),
                "p50_ms": percentile(times, 0.50),
                "p95_ms": percentile(times, 0.95),
                "p99_ms": percentile(times, 0.99),
                "max_ms": times[-1],
                "err_pct": "%.2f" % (100.0 * stat["err"] / n),
                "business_classes": " ".join("%s=%d" % kv for kv in stat["msgs"].most_common()),
                **cache_cols,
                "sql_count": sql_count,
                "sql_per_request": "%.3f" % sql_per_request if sql_per_request != "" else "",
                "jtl": os.path.basename(args.jtl),
            })
    print("appended %d rows -> %s" % (len(by_label), args.out))


if __name__ == "__main__":
    main()
