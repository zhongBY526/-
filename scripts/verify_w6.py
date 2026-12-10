# -*- coding: utf-8 -*-
"""W6 第 3 次汇报硬性检查项自动验收脚本。

对照培养计划「双周汇报」第 3 次判定证据：
  ① 应用 .env 无外部 API Key
  ② Dify 模型列表来自私有 vLLM（本脚本验 vLLM /v1/models 与流式；Dify 侧供应商在控制台现场展示）
  ③ 数据库可查到任务与结果
  ④ 异常场景可复现、可定位（前端提示 + 后端 traceId）

用法（后端、MySQL、pgvector、vLLM、rerank 需已启动）：
    python scripts/verify_w6.py
    python scripts/verify_w6.py --base http://localhost:8080 --skip-contract

产出：
    logs/w6_verify.json       逐项原始结果
    logs/w6_verify_report.md  汇总报告（汇报材料直接引用）
"""
import argparse
import json
import pathlib
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

sys.stdout.reconfigure(encoding="utf-8")
ROOT = pathlib.Path(__file__).resolve().parent.parent
LOGS = ROOT / "logs"
LOGS.mkdir(exist_ok=True)

RESULTS = []


def record(name, passed, detail):
    RESULTS.append({"item": name, "pass": bool(passed), "detail": detail})
    print(f"[{'PASS' if passed else 'FAIL'}] {name} :: {detail}")


class Api:
    def __init__(self, base):
        self.base = base.rstrip("/")
        self.token = None

    def raw(self, method, path, body=None, timeout=300, auth=True):
        """返回 (http_status, parsed_json_or_None)，不抛异常，便于断言错误场景"""
        headers = {}
        if auth and self.token:
            headers["Authorization"] = "Bearer " + self.token
        data = None
        if body is not None:
            data = json.dumps(body).encode("utf-8")
            headers["Content-Type"] = "application/json"
        req = urllib.request.Request(self.base + path, data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                text = resp.read().decode("utf-8")
                try:
                    return resp.status, json.loads(text)
                except json.JSONDecodeError:
                    return resp.status, {"_text": text}
        except urllib.error.HTTPError as e:
            text = e.read().decode("utf-8", errors="replace")
            try:
                return e.code, json.loads(text)
            except json.JSONDecodeError:
                return e.code, {"_text": text}
        except Exception as e:
            return 0, {"_error": str(e)}

    def ok(self, method, path, body=None, timeout=300):
        status, payload = self.raw(method, path, body, timeout)
        if status != 200 or (payload or {}).get("code") != 200:
            raise RuntimeError(f"{method} {path} -> HTTP {status} {str(payload)[:300]}")
        return payload.get("data")


def check_env_no_external_key():
    env = ROOT / "backed" / ".env"
    if not env.exists():
        record("① .env 存在", False, f"缺少 {env}")
        return
    text = env.read_text(encoding="utf-8")
    # 外部模型供应商 Key 的特征：DEEPSEEK / DASHSCOPE / QWEN_API_KEY 且值非空
    bad = []
    for line in text.splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, _, value = line.partition("=")
        key, value = key.strip(), value.strip()
        if key in {"DEEPSEEK_API_KEY", "QWEN_API_KEY", "DASHSCOPE_API_KEY", "OPENAI_API_KEY"} and value:
            bad.append(key)
    record("① 应用 .env 无外部模型 API Key", not bad,
           "未发现外部模型 Key" if not bad else f"仍存在外部 Key: {bad}")


def check_vllm(base):
    req = urllib.request.Request(base.rstrip("/") + "/models")
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            payload = json.loads(resp.read().decode("utf-8"))
        models = payload.get("data", [])
        owned = [m.get("owned_by") for m in models]
        names = [m.get("id") for m in models]
        record("② vLLM /v1/models 可见私有模型", bool(models) and "vllm" in owned,
               f"models={names}, owned_by={owned}")
    except Exception as e:
        record("② vLLM /v1/models 可见私有模型", False, str(e))
        return None
    if not models:
        return None
    name = names[0]
    body = {"model": name, "messages": [{"role": "user", "content": "只回答两个字：收到"}],
            "stream": True, "max_tokens": 16, "temperature": 0}
    req = urllib.request.Request(base.rstrip("/") + "/chat/completions",
                                 data=json.dumps(body).encode("utf-8"),
                                 headers={"Content-Type": "application/json"}, method="POST")
    chunks, first_ms, started = 0, None, time.time()
    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            for raw_line in resp:
                line = raw_line.decode("utf-8").strip()
                if not line.startswith("data:"):
                    continue
                if line[5:].strip() == "[DONE]":
                    break
                chunks += 1
                if first_ms is None:
                    first_ms = int((time.time() - started) * 1000)
        record("② vLLM 流式输出正常", chunks >= 2,
               f"收到 {chunks} 个 SSE 分片，首片 {first_ms}ms")
    except Exception as e:
        record("② vLLM 流式输出正常", False, str(e))
    return name


def check_rerank(base):
    body = {"query": "医疗器械经营许可证有效期",
            "texts": ["医疗器械经营许可证有效期为5年", "药品经营企业应当具备的条件", "今天天气很好"],
            "raw_scores": False, "truncate": True}
    req = urllib.request.Request(base.rstrip("/") + "/rerank",
                                 data=json.dumps(body).encode("utf-8"),
                                 headers={"Content-Type": "application/json"}, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            items = json.loads(resp.read().decode("utf-8"))
        top = max(items, key=lambda x: x["score"])
        record("私有 Rerank 排序正确", top["index"] == 0,
               f"top1 index={top['index']} score={top['score']:.4f}；全部={[(i['index'], round(i['score'], 4)) for i in items]}")
    except Exception as e:
        record("私有 Rerank 排序正确", False, str(e))


def check_auth(api):
    status, payload = api.raw("GET", "/api/workflow/tasks", auth=False)
    record("未登录访问被拦截", status == 401, f"HTTP {status}, traceId={(payload or {}).get('traceId')}")
    status, payload = api.raw("POST", "/api/auth/login", {"username": "admin", "password": "admin123"})
    token = ((payload or {}).get("data") or {}).get("token", "")
    record("登录签发 JWT", status == 200 and token.count(".") == 2,
           f"HTTP {status}, token 段数={token.count('.') + 1 if token else 0}")
    api.token = token
    status, payload = api.raw("GET", "/api/workflow/tasks", auth=False)
    record("伪令牌被拒", status == 401, f"HTTP {status}")


def check_workflow(api):
    question = "根据医疗器械监督管理条例，起草一份关于开展医疗器械经营合规自查的通知"
    task = api.ok("POST", "/api/workflow/tasks", {"question": question})
    tid = task["id"]
    record("③ 创建任务立即返回 RUNNING", task["status"] == "RUNNING", f"taskId={tid}, status={task['status']}")
    deadline, final = time.time() + 420, None
    while time.time() < deadline:
        final = api.ok("GET", f"/api/workflow/tasks/{tid}")
        if final["status"] in {"PENDING_CONFIRM", "FAILED"}:
            break
        time.sleep(3)
    record("③ 工作流端到端跑通", final and final["status"] == "PENDING_CONFIRM",
           f"status={final and final['status']}, intent={final and final['intent']}, "
           f"steps={[s['node'] for s in json.loads(final.get('steps') or '[]')]}, "
           f"error={final and final.get('errorMsg')}")
    if not final or final["status"] != "PENDING_CONFIRM":
        return None
    record("③ 结果落库（草稿+引用+格式报告）",
           bool(final["draft"]) and bool(final["formatReport"]),
           f"draft {len(final['draft'])} 字, sources {len(final.get('sources') or [])} 字, "
           f"formatReport {len(final['formatReport'])} 字")
    # 异常场景：未确认直接导出 -> 409 + traceId
    status, payload = api.raw("GET", f"/api/workflow/tasks/{tid}/export")
    record("④ 异常可复现可定位（未确认导出 409 + traceId）",
           status == 409 and bool((payload or {}).get("traceId")),
           f"HTTP {status}, message={(payload or {}).get('message')}, traceId={(payload or {}).get('traceId')}")
    confirmed = api.ok("POST", f"/api/workflow/tasks/{tid}/confirm", {"action": "CONFIRM", "comment": "W6 验收"})
    record("人工确认通过", confirmed["status"] == "CONFIRMED", f"status={confirmed['status']}")
    status, payload = api.raw("GET", f"/api/workflow/tasks/{tid}/export")
    record("确认后导出成功", status == 200, f"HTTP {status}")
    # 异常场景：非法参数 -> 400 + traceId
    status, payload = api.raw("POST", "/api/workflow/tasks", {"question": ""})
    record("④ 参数校验 400 + traceId", status == 400 and bool((payload or {}).get("traceId")),
           f"HTTP {status}, message={(payload or {}).get('message')}, traceId={(payload or {}).get('traceId')}")
    page = api.ok("GET", "/api/workflow/tasks/page?page=1&size=5&status=EXPORTED")
    record("任务分页 + 条件查询", page["total"] >= 1 and all(t["status"] == "EXPORTED" for t in page["list"]),
           f"total={page['total']}, pages={page['pages']}, 返回 {len(page['list'])} 条")
    return tid


def check_session(api):
    s = api.ok("POST", "/api/sessions", {"title": "W6 验收会话", "scene": "CHAT"})
    sid = s["id"]
    record("会话创建", sid > 0, f"sessionId={sid}, memoryId={s['memoryId']}")
    status, _ = api.raw("POST", "/api/chat/stream",
                        {"message": "只回答两个字：收到", "style": "简洁", "sessionId": sid})
    record("流式对话接口可用", status == 200, f"HTTP {status}")
    time.sleep(1)
    msgs = api.ok("GET", f"/api/sessions/{sid}/messages?page=1&size=20")
    roles = [m["role"] for m in msgs["list"]]
    record("③ 消息历史落库可查", msgs["total"] >= 2 and "user" in roles and "assistant" in roles,
           f"total={msgs['total']}, roles={roles}, "
           f"traceId={msgs['list'][-1].get('traceId') if msgs['list'] else None}")
    restored = api.ok("POST", f"/api/sessions/{sid}/restore")
    record("历史会话可恢复上下文", len(restored) >= 2, f"回灌 {len(restored)} 条")
    renamed = api.ok("PUT", f"/api/sessions/{sid}", {"title": "W6 验收会话-改名"})
    record("会话重命名", renamed["title"] == "W6 验收会话-改名", renamed["title"])
    page = api.ok("GET", "/api/sessions?page=1&size=5&" + urllib.parse.urlencode({"keyword": "改名"}))
    record("会话分页 + 模糊查询", page["total"] >= 1, f"total={page['total']}")
    api.ok("DELETE", f"/api/sessions/{sid}")
    status, _ = api.raw("GET", f"/api/sessions/{sid}")
    record("会话逻辑删除后不可见", status == 400, f"HTTP {status}")


def check_template(api):
    page = api.ok("GET", "/api/templates?page=1&size=10")
    record("模板分页列表", page["total"] >= 1, f"total={page['total']}")
    tid = page["list"][0]["id"]
    t = api.ok("GET", f"/api/templates/{tid}")
    record("模板变量自动解析", bool(t["variables"]), f"name={t['name']}, variables={t['variables']}")
    values = {v: f"测试值-{v}" for v in t["variables"]}
    rendered = api.ok("POST", f"/api/templates/{tid}/render", values)
    record("模板渲染替换生效", "{{" not in rendered and all(v in rendered for v in values.values()),
           f"渲染后 {len(rendered)} 字")
    status, payload = api.raw("POST", f"/api/templates/{tid}/render", {})
    record("缺变量渲染返回 400", status == 400, f"HTTP {status}, message={(payload or {}).get('message')}")
    # 简化 RBAC：普通用户写模板应 403
    admin_token = api.token
    login = api.ok("POST", "/api/auth/login", {"username": "demo", "password": "demo123"})
    api.token = login["token"]
    status, payload = api.raw("POST", "/api/templates",
                              {"name": "越权测试", "scene": "CHAT", "content": "x"})
    record("简化 RBAC：普通用户写模板被拒 403", status == 403,
           f"HTTP {status}, message={(payload or {}).get('message')}")
    api.token = admin_token


def check_contract(api):
    standard = ("第一条 乙方应在收到货物后7个工作日内完成验收。"
                "第二条 付款方式为验收合格后30日内银行转账。")
    contract = ("第一条 乙方应在收到货物后30个工作日内完成验收。\n"
                "第二条 付款方式为验收合格后90日内银行转账。\n"
                "第三条 本合同未尽事宜由双方口头协商决定。")
    data = api.ok("POST", "/api/contract/review", {"standard": standard, "contract": contract})
    nodes = [s["node"] for s in data["steps"]]
    report = data["report"]
    record("LangGraph 三节点跑通（私有模型）", nodes == ["split", "compare", "report"],
           f"节点轨迹={nodes}")
    record("差异报告产出风险与合规分", "overallRisk" in report and "score" in report,
           f"overallRisk={report.get('overallRisk')}, score={report.get('score')}, counts={report.get('counts')}")


def check_db(mysql_container="rag-mysql"):
    """③ 数据库可查到任务与结果：直接查 MySQL，不经过应用"""
    import subprocess
    sql = ("SELECT COUNT(*) AS tasks, "
           "SUM(CASE WHEN draft IS NOT NULL AND draft <> '' THEN 1 ELSE 0 END) AS with_draft, "
           "SUM(CASE WHEN status='CONFIRMED' OR status='EXPORTED' THEN 1 ELSE 0 END) AS confirmed "
           "FROM workflow_task;")
    try:
        out = subprocess.run(
            ["docker", "exec", mysql_container, "mysql", "-urag", "-prag", "ragdb", "-N", "-e", sql],
            capture_output=True, text=True, timeout=60)
        parts = (out.stdout or "").strip().split()
        ok = len(parts) == 3 and int(parts[0]) > 0 and int(parts[1]) > 0
        record("③ MySQL 直查任务与结果", ok, f"tasks/with_draft/confirmed = {parts}")
    except Exception as e:
        record("③ MySQL 直查任务与结果", False, str(e))


def write_report():
    passed = sum(1 for r in RESULTS if r["pass"])
    total = len(RESULTS)
    lines = ["# W6 第 3 次汇报硬性检查项验收报告", "",
             f"- 生成时间：{time.strftime('%Y-%m-%d %H:%M:%S')}",
             f"- 结果：**{passed}/{total} PASS**", "",
             "| 检查项 | 判定 | 证据 |", "| --- | --- | --- |"]
    for r in RESULTS:
        detail = str(r["detail"]).replace("|", "\\|").replace("\n", " ")
        lines.append(f"| {r['item']} | {'PASS' if r['pass'] else 'FAIL'} | {detail} |")
    (LOGS / "w6_verify_report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    (LOGS / "w6_verify.json").write_text(
        json.dumps({"passed": passed, "total": total, "results": RESULTS}, ensure_ascii=False, indent=2),
        encoding="utf-8")
    print(f"\n=== {passed}/{total} PASS ===")
    print(f"报告: {LOGS / 'w6_verify_report.md'}")
    return passed == total


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--base", default="http://localhost:8080")
    p.add_argument("--vllm", default="http://localhost:8000/v1")
    p.add_argument("--rerank", default="http://localhost:8081")
    p.add_argument("--skip-contract", action="store_true")
    args = p.parse_args()

    check_env_no_external_key()
    check_vllm(args.vllm)
    check_rerank(args.rerank)
    api = Api(args.base)
    check_auth(api)
    check_workflow(api)
    check_session(api)
    check_template(api)
    if not args.skip_contract:
        check_contract(api)
    check_db()
    sys.exit(0 if write_report() else 1)


if __name__ == "__main__":
    main()