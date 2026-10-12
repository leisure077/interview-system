"""AI 讲解生成质量评测：输入侧语料体检 + 输出侧 rule-based 打分。

  python ai_quality_eval.py corpus    # 题面/题解覆盖率、截断率、提示词规模（只读）
  python ai_quality_eval.py collect   # 逐题走一遍真实生成链路，结果写系统临时目录
  python ai_quality_eval.py real      # 直连真实模型出讲解（key 走环境变量），默认抽 5 题
  python ai_quality_eval.py score     # mock / 降级题解 / 真实模型 三条基线同表打分对比
  python ai_quality_eval.py cleanup   # 删掉评测生成的讲解行、缓存键和评测账号

collect 会写库（生成结果本来就落 question_ai_analysis），跑完必须 cleanup。
77 道题按 10 个账号轮转，绕开的是「单用户 10 次/分钟」的正常配额，不是把限流关掉。
默认打 8101，用 AI_CHECK_BASE 指向别的实例。
"""
import io
import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request

MYSQL = ["mysql", "-h", "127.0.0.1", "-P", "3308", "-uroot", "-p123456",
         # --raw：不让客户端把反斜杠再转义一次，否则 JSON_OBJECT 的输出反而解析不了
         "--default-character-set=utf8mb4", "-N", "--raw", "-e"]
BASE = os.environ.get("AI_CHECK_BASE", "http://127.0.0.1:8101") + "/api"
# 与 AiPromptFactory 保持一致：单字段上限 2000 字，且只把 title/tags/answer/answerAnalysis 喂给模型
MAX_FIELD_CHARS = 2000
OUT_JSON = os.path.join(os.environ.get("TEMP", "/tmp"), "ai_quality_outputs.json")
# 换模型跑第二轮时会覆盖上一轮样本（3.8-flash 被限流只剩 1 条就是这么丢的），所以给个开关
REAL_JSON = os.environ.get("AI_REAL_JSON") or os.path.join(
    os.environ.get("TEMP", "/tmp"), "ai_quality_real_outputs.json")
# 与 AiPromptFactory.SYSTEM_PROMPT 逐字一致
SYSTEM_PROMPT = "\n".join([
    "你是资深程序员面试讲师，为一道题补充「参考题解之外的讲解」。",
    "要求：",
    "1. 只依据题目、参考题解和已有解析作答，不要编造题面里没有的事实、数字或接口名。",
    "2. 用 Markdown 输出，结构固定为三节：一句话结论、要点展开、面试追问方向。",
    "3. 要点展开控制在 5 条以内，每条一到两句，写清楚适用场景和容易踩的坑。",
    "4. 如果参考题解已经足够完整，就补充它在真实项目里的用法，不要重复原文。"])


def sql(statement):
    result = subprocess.run(MYSQL + [statement], capture_output=True)
    if result.returncode != 0:
        raise RuntimeError(result.stderr.decode("utf-8", "replace"))
    return result.stdout.decode("utf-8", "replace")


def load_questions():
    """每行导出一个 JSON 文档：正文里有换行，用 TSV 会被拆行。"""
    rows = []
    for line in sql(
            "SELECT JSON_OBJECT('id', id, 'title', IFNULL(title,''), 'tags', IFNULL(tags,''), "
            "'content', IFNULL(content,''), 'answer', IFNULL(answer,''), "
            "'analysis', IFNULL(answerAnalysis,'')) FROM mianshiya.question WHERE isDelete=0;"
    ).splitlines():
        line = line.strip()
        if line.startswith("{"):
            rows.append(json.loads(line))
    for row in rows:
        normalize(row)
    return rows


def normalize(row):
    row["answerAnalysis"] = row.pop("analysis", "")
    for field in ("title", "tags", "content", "answer", "answerAnalysis"):
        row[field] = row.get(field) or ""


def normalize(row):
    row.setdefault("answerAnalysis", row.pop("analysis", ""))
    for field in ("title", "tags", "content", "answer", "answerAnalysis"):
        row.setdefault(field, "")
        row[field] = row[field] or ""
    return row


def clip(value):
    if not value.strip():
        return "（无）"
    return value[:MAX_FIELD_CHARS] + "…（已截断）" if len(value) > MAX_FIELD_CHARS else value


def user_prompt(row):
    # 逐字对齐 AiPromptFactory.build()：这里改一个字段名，评的就不是线上那份提示词了
    return "\n".join(["题目：" + row["title"], "标签：" + row["tags"],
                      "参考题解：" + clip(row["answer"]), "已有解析：" + clip(row["answerAnalysis"])])


def pct(part, total):
    return f"{part}/{total}（{part * 100.0 / total:.1f}%）" if total else "0/0"


def corpus():
    rows = load_questions()
    total = len(rows)
    has_answer = sum(1 for r in rows if r["answer"].strip())
    has_analysis = sum(1 for r in rows if r["answerAnalysis"].strip())
    has_any = sum(1 for r in rows if r["answer"].strip() or r["answerAnalysis"].strip())
    truncated = sum(1 for r in rows if len(r["answer"]) > MAX_FIELD_CHARS
                    or len(r["answerAnalysis"]) > MAX_FIELD_CHARS)
    no_content = sum(1 for r in rows if not r["content"].strip())
    no_tags = sum(1 for r in rows if not r["tags"].strip() or r["tags"] == "[]")
    prompt_chars = [len(user_prompt(r)) for r in rows]
    content_chars = [len(r["content"]) for r in rows]
    lines = [
        f"题目总数：{total}",
        f"有参考答案：{pct(has_answer, total)}",
        f"有答案解析：{pct(has_analysis, total)}",
        f"降级可用（至少一份题解）：{pct(has_any, total)}；两者全空（熔断只能道歉）：{pct(total - has_any, total)}",
        f"题解超 2000 字被截断：{pct(truncated, total)}",
        f"content 为空（模型看不到额外题面）：{pct(no_content, total)}",
        f"tags 为空：{pct(no_tags, total)}",
        f"提示词输入字数：均值 {sum(prompt_chars) / total:.0f}，最大 {max(prompt_chars)}，"
        f"估算输入 token 均值 {sum(prompt_chars) / total / 2:.0f}（中文 2 字/token）",
        f"未进提示词的 content 字数：合计 {sum(content_chars)}，均值 {sum(content_chars) / total:.0f}",
    ]
    print("\n".join(lines))
    return rows


def call(path, payload=None, token=None):
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(BASE + path, data=data, method="POST" if payload is not None else "GET")
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Cookie", f"mianshiya={token}")
    with urllib.request.urlopen(req, timeout=120) as resp:
        return json.loads(resp.read().decode("utf-8", "replace"))


def login(account):
    call("/user/register", {"userAccount": account, "userPassword": "12345678",
                            "checkPassword": "12345678", "userName": account})
    req = urllib.request.Request(BASE + "/user/login",
                                 data=json.dumps({"userAccount": account,
                                                 "userPassword": "12345678"}).encode(), method="POST")
    req.add_header("Content-Type", "application/json")
    with urllib.request.urlopen(req, timeout=60) as resp:
        for raw in resp.headers.get_all("Set-Cookie") or []:
            for part in raw.split(";"):
                part = part.strip()
                if part.startswith("mianshiya="):
                    return part.split("=", 1)[1]
    raise AssertionError("登录没有返回 token")


def collect():
    """77 道题要绕开「单用户 10 次/分钟」，所以按账号轮转，而不是把限流关掉。"""
    accounts = int(os.environ.get("AI_EVAL_ACCOUNTS", "10"))
    tokens = [login(f"ai_eval_{i}") for i in range(1, accounts + 1)]
    rows = load_questions()
    results = []
    for index, row in enumerate(rows):
        payload = call(f"/question/ai/explain?questionId={row['id']}", token=tokens[index % accounts])
        data = payload.get("data") or {}
        results.append({"id": row["id"], "title": row["title"], "answer": row["answer"],
                        "answerAnalysis": row["answerAnalysis"], "code": payload.get("code"),
                        "content": data.get("content") or "", "provider": data.get("provider"),
                        "inputTokens": data.get("inputTokens"), "outputTokens": data.get("outputTokens"),
                        "costMs": data.get("costMs")})
        if (index + 1) % 10 == 0:
            print(f"  已生成 {index + 1}/{len(rows)}", flush=True)
    io.open(OUT_JSON, "w", encoding="utf-8").write(json.dumps(results, ensure_ascii=False, indent=1))
    failed = sum(1 for r in results if r["code"] != 0)
    print(f"已收集 {len(results)} 条（失败 {failed} 条）-> quality_outputs.json")


def cleanup():
    print("删除生成结果：", sql("DELETE FROM mianshiya.question_ai_analysis WHERE provider='mock'; "
                               "SELECT ROW_COUNT();").strip(), "行")
    print("删除评测账号：", sql("DELETE FROM mianshiya.user WHERE userAccount LIKE 'ai_eval%'; "
                               "SELECT ROW_COUNT();").strip(), "行")
    keys = subprocess.run(["redis-cli", "-n", "1", "--scan", "--pattern", "question:explain:*"],
                          capture_output=True, text=True).stdout.split()
    if keys:
        subprocess.run(["redis-cli", "-n", "1", "DEL"] + keys, capture_output=True)
    print(f"清理 Redis 讲解缓存 {len(keys)} 个键")


def terms(text):
    """英文/数字技术词：区分度比中文二元组高——只复述标题的模板骗不过这一项"""
    return {t for t in re.findall(r"[A-Za-z][A-Za-z0-9+#./_-]{1,}", text)}


def bigrams(text):
    found = set()
    for seg in re.findall(r"[一-鿿]+", text):
        for i in range(len(seg) - 1):
            found.add(seg[i:i + 2])
    return found


def ngrams(text, n=4):
    clean = re.sub(r"\s+", "", text)
    return {clean[i:i + n] for i in range(max(0, len(clean) - n + 1))}


def bullet_count(content):
    """只数「要点」那一节里的最外层列表项，'-'/'*' 和 '1.'/'1、' 都算一条。

    真实模型默认吐编号列表、mock 模板吐 '-'，只认 '-' 会把前者的要点判成 0；
    只数最小缩进那一层，避免「1 个大点带 2 个小点」被算成 3 条要点。
    5 条上限只加在要点上，追问方向照常要列 3 条；整篇一起数会把合规的输出
    判成超纲（lite 模型 20 题实测全被算成 7-9 条）。没有要点标题就退回整篇。
    """
    section, inside = [], False
    for line in content.splitlines():
        if line.lstrip().startswith("#"):
            if inside:
                break
            inside = "要点" in line
            continue
        if inside:
            section.append(line)
    lines = section if any(l.strip() for l in section) else content.splitlines()
    indents = [len(line) - len(line.lstrip()) for line in lines
               if re.match(r"^\s*(?:[-*+]|\d+[.、)])\s+", line)]
    if not indents:
        return 0
    top = min(indents)
    return sum(1 for indent in indents if indent == top)


def score_one(row, content, input_tokens, output_tokens):
    sections = ["一句话结论", "要点", "追问"]
    present = [s for s in sections if s in content]
    structure = 20.0 * len(present) / len(sections)
    bullets = bullet_count(content)
    count_score = 10.0 if 1 <= bullets <= 5 else (0.0 if bullets == 0 else max(0.0, 10 - (bullets - 5) * 2))
    # 术语取自题面和题解：讲得对不对另说，至少得在讲这道题
    all_terms = terms(" ".join([row["title"], row["tags"], row["content"], row["answer"], row["answerAnalysis"]]))
    hit_terms = len([t for t in all_terms if t in content]) / len(all_terms) if all_terms else 0.0
    title_pairs = bigrams(row["title"] + " " + row["content"])
    hit_pairs = len([b for b in title_pairs if b in content]) / len(title_pairs) if title_pairs else 0.0
    coverage = 30.0 * (0.7 * hit_terms + 0.3 * hit_pairs)
    ref_grams, out_grams = ngrams(row["answer"] + " " + row["answerAnalysis"]), ngrams(content)
    overlap = (len(ref_grams & out_grams) / len(out_grams)) if out_grams and ref_grams else 0.0
    redundancy = 20.0 * (0.0 if overlap >= 1.0 else (1.0 if overlap <= 0.5 else 1 - (overlap - 0.5) / 0.5))
    cost = (10.0 if output_tokens <= 800 else max(0.0, 10 - (output_tokens - 800) / 200.0)) +            (10.0 if input_tokens <= 2000 else max(0.0, 10 - (input_tokens - 2000) / 300.0))
    return {"total": structure + count_score + coverage + redundancy + cost,
            "结构": structure, "要点数": count_score, "术语覆盖": coverage,
            "不重复原文": redundancy, "成本": cost, "bullets": bullets,
            "重合率": overlap, "术语命中率": hit_terms}


def real():
    """直连真实模型出讲解：key 只从环境变量读，不落仓库、不落文件。

    AI_REAL_API_KEY   必填
    AI_REAL_BASE_URL  默认 Google 的 OpenAI 兼容端点
    AI_REAL_MODEL     默认 models/gemini-3.8-flash
    AI_REAL_PROXY     例：http://127.0.0.1:7897（本机直连 Google 不通）
    AI_REAL_IDS       抽样题目 id，默认 1,5,17,41,71（前端/算法/网络/综合/大模型各一）

    Google 对热门模型会返 503「high demand」（容量信号，不是鉴权失败），所以每次调用带退避重试。
    """
    key = os.environ.get("AI_REAL_API_KEY")
    if not key:
        raise SystemExit("先设 AI_REAL_API_KEY，脚本不读任何存 key 的文件")
    base = os.environ.get("AI_REAL_BASE_URL",
                          "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions")
    model = os.environ.get("AI_REAL_MODEL", "models/gemini-3.8-flash")
    proxy = os.environ.get("AI_REAL_PROXY")
    handlers = [urllib.request.ProxyHandler({"http": proxy, "https": proxy})] if proxy else []
    opener = urllib.request.build_opener(*handlers)
    rows = {r["id"]: r for r in load_questions()}
    ids = [int(x) for x in os.environ.get("AI_REAL_IDS", "1,5,17,41,71").split(",")]
    # 推理型模型的思考 token 也吃 max_tokens 预算（实测 completion_tokens 只记可见输出），
    # 给 1200 会把最后一段「面试追问方向」直接切掉，且从分数上看不出是被截断还是模型没写
    max_tokens = int(os.environ.get("AI_REAL_MAX_TOKENS", "4000"))
    results = []
    failed = []
    for qid in ids:
        row = rows[qid]
        body = json.dumps({"model": model, "max_tokens": max_tokens, "messages": [
            {"role": "system", "content": SYSTEM_PROMPT},
            {"role": "user", "content": user_prompt(row)}]}).encode()
        payload = None
        for attempt in range(1, 5):
            req = urllib.request.Request(base, data=body,
                                         headers={"Content-Type": "application/json",
                                                  "Authorization": "Bearer " + key})
            # 耗时只记成功那一次，退避等待不能算进模型延迟
            started = time.time()
            try:
                with opener.open(req, timeout=600) as resp:
                    payload = json.loads(resp.read().decode("utf-8"))
                break
            except (urllib.error.HTTPError, OSError) as e:
                code = getattr(e, "code", 0)
                if code not in (429, 500, 502, 503) and not isinstance(e, OSError):
                    raise
                if attempt == 4:
                    break
                wait = 10 * attempt
                print(f"  {qid} 第 {attempt} 次失败（{code or type(e).__name__}），{wait}s 后重试", flush=True)
                time.sleep(wait)
        if payload is None:
            # 5 题样本就是为了控制花费，单题被限流死掉不该把整轮评测一起带走
            failed.append(qid)
            continue
        usage = payload.get("usage") or {}
        choice = payload["choices"][0]
        results.append({"id": qid, "model": model, "finishReason": choice.get("finish_reason"),
                        "content": choice["message"]["content"],
                        "inputTokens": usage.get("prompt_tokens", 0),
                        "outputTokens": usage.get("completion_tokens", 0),
                        "costMs": int((time.time() - started) * 1000)})
        print(f"  {qid} {row['title'][:22]} -> {results[-1]['costMs']}ms "
              f"输入 {results[-1]['inputTokens']} 输出 {results[-1]['outputTokens']} "
              f"finish={results[-1]['finishReason']}", flush=True)
    io.open(REAL_JSON, "w", encoding="utf-8").write(json.dumps(results, ensure_ascii=False, indent=1))
    cut = [r["id"] for r in results if r["finishReason"] == "length"]
    print(f"真实模型讲解已收集 {len(results)} 条（合计输出 "
          f"{sum(r['outputTokens'] for r in results)} token）")
    if cut:
        print(f"其中 {len(cut)} 条被 max_tokens 截断（finish_reason=length）：{cut}，"
              f"调大 AI_REAL_MAX_TOKENS 重跑，否则分数低是采集问题不是模型问题")
    if failed:
        print(f"被限流跳过 {len(failed)} 题：{failed}")


def report(name, scores):
    n = len(scores)
    dims = ["结构", "要点数", "术语覆盖", "不重复原文", "成本"]
    means = {d: sum(s[d] for s in scores) / n for d in dims}
    overlaps = [s["重合率"] for s in scores]
    print(f"\n[{name}] 共 {n} 条，总分均值 {sum(s['total'] for s in scores) / n:.1f}/100")
    print("  " + "  ".join(f"{d} {means[d]:.1f}" for d in dims))
    hit = [s["术语命中率"] for s in scores]
    print(f"  要点条数均值 {sum(s['bullets'] for s in scores) / n:.1f}，"
          f"题面术语命中率 {sum(hit) / n:.1%}，与题解 4-gram 重合率 {sum(overlaps) / n:.1%}，"
          f"低于 60 分的 {sum(1 for s in scores if s['total'] < 60)} 条")


def score():
    rows = {r["id"]: r for r in load_questions()}
    # VO 里的 Long 字段是按字符串序列化的（防前端精度丢失），用之前要转回来
    num = lambda value: int(value or 0)
    baselines = []
    if os.path.exists(OUT_JSON):
        results = json.loads(io.open(OUT_JSON, encoding="utf-8").read())
        mock = [score_one(rows[i["id"]], i["content"], num(i["inputTokens"]), num(i["outputTokens"]))
                for i in results]
        fallback_scores = [score_one(rows[i["id"]],
                                     "## 一句话结论\n" + (rows[i["id"]]["answer"] or "（本题暂无题解）") +
                                     "\n\n## 要点\n" + (rows[i["id"]]["answerAnalysis"] or "（无）"),
                                     len(rows[i["id"]]["answer"] + rows[i["id"]]["answerAnalysis"]) // 2,
                                     len(rows[i["id"]]["answer"] + rows[i["id"]]["answerAnalysis"]) // 2)
                            for i in results]
        cost = [num(r["costMs"]) for r in results]
        print(f"mock 生成成本：输入 token 均值 {sum(num(r['inputTokens']) for r in results) / len(results):.0f}，"
              f"输出 token 均值 {sum(num(r['outputTokens']) for r in results) / len(results):.0f}，"
              f"耗时均值 {sum(cost) / len(cost):.0f}ms、最大 {max(cost)}ms")
        baselines.append(("mock provider 输出（当前线上生成链路）", mock))
        baselines.append(("题库自带题解（熔断降级给的内容）", fallback_scores))
    if os.path.exists(REAL_JSON):
        real_results = json.loads(io.open(REAL_JSON, encoding="utf-8").read())
        baselines.append((f"真实模型 {real_results[0]['model']}（{len(real_results)} 题）",
                          [score_one(rows[i["id"]], i["content"], i["inputTokens"], i["outputTokens"])
                           for i in real_results]))
        print(f"真实模型成本：输入 token 合计 {sum(i['inputTokens'] for i in real_results)}，"
              f"输出 token 合计 {sum(i['outputTokens'] for i in real_results)}，"
              f"单次耗时均值 {sum(i['costMs'] for i in real_results) / len(real_results):.0f}ms，"
              f"被 max_tokens 截断 {len([i for i in real_results if i.get('finishReason') == 'length'])} 条")
    for name, scores in baselines:
        report(name, scores)


if __name__ == "__main__":
    mode = sys.argv[1] if len(sys.argv) > 1 else "corpus"
    if mode == "corpus":
        corpus()
    elif mode == "collect":
        collect()
    elif mode == "real":
        real()
    elif mode == "score":
        score()
    elif mode == "cleanup":
        cleanup()
    else:
        print(__doc__)
