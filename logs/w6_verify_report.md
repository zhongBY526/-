# W6 第 3 次汇报硬性检查项验收报告

- 生成时间：2026-12-10 11:08:42
- 结果：**30/30 PASS**

| 检查项 | 判定 | 证据 |
| --- | --- | --- |
| ① 应用 .env 无外部模型 API Key | PASS | 未发现外部模型 Key |
| ② vLLM /v1/models 可见私有模型 | PASS | models=['Qwen2.5-3B-Instruct-AWQ'], owned_by=['vllm'] |
| ② vLLM 流式输出正常 | PASS | 收到 3 个 SSE 分片，首片 245ms |
| 私有 Rerank 排序正确 | PASS | top1 index=0 score=0.9997；全部=[(0, 0.9997), (1, 0.2258), (2, 0.0)] |
| 未登录访问被拦截 | PASS | HTTP 401, traceId=658e6317-8e90-463e-abd5-21077d3cb4d6 |
| 登录签发 JWT | PASS | HTTP 200, token 段数=3 |
| 伪令牌被拒 | PASS | HTTP 401 |
| ③ 创建任务立即返回 RUNNING | PASS | taskId=7, status=RUNNING |
| ③ 工作流端到端跑通 | PASS | status=PENDING_CONFIRM, intent=DRAFT, steps=['difyWorkflow', 'formatCheckFallback'], error=None |
| ③ 结果落库（草稿+引用+格式报告） | PASS | draft 503 字, sources 2079 字, formatReport 752 字 |
| ④ 异常可复现可定位（未确认导出 409 + traceId） | PASS | HTTP 409, message=当前状态 PENDING_CONFIRM 不允许导出（需先人工确认 CONFIRMED）, traceId=239b4fb9-bf0b-4f8f-9688-c2c2ee5d7694 |
| 人工确认通过 | PASS | status=CONFIRMED |
| 确认后导出成功 | PASS | HTTP 200 |
| ④ 参数校验 400 + traceId | PASS | HTTP 400, message=任务内容不能为空, traceId=d8d1d7cc-4636-449e-9255-bab7605f18f0 |
| 任务分页 + 条件查询 | PASS | total=5, pages=1, 返回 5 条 |
| 会话创建 | PASS | sessionId=5, memoryId=1:8c9aa731-ea2d-4a75-9d2c-4b77a8e44989 |
| 流式对话接口可用 | PASS | HTTP 200 |
| ③ 消息历史落库可查 | PASS | total=2, roles=['user', 'assistant'], traceId=2a4d806a-6a23-4af0-a7dd-06cc61668e24 |
| 历史会话可恢复上下文 | PASS | 回灌 2 条 |
| 会话重命名 | PASS | W6 验收会话-改名 |
| 会话分页 + 模糊查询 | PASS | total=2 |
| 会话逻辑删除后不可见 | PASS | HTTP 400 |
| 模板分页列表 | PASS | total=2 |
| 模板变量自动解析 | PASS | name=公文要素抽取, variables=['text'] |
| 模板渲染替换生效 | PASS | 渲染后 97 字 |
| 缺变量渲染返回 400 | PASS | HTTP 400, message=缺少模板变量: text |
| 简化 RBAC：普通用户写模板被拒 403 | PASS | HTTP 403, message=该操作仅管理员可执行 |
| LangGraph 三节点跑通（私有模型） | PASS | 节点轨迹=['split', 'compare', 'report'] |
| 差异报告产出风险与合规分 | PASS | overallRisk=HIGH, score=10, counts={'HIGH': 3, 'MEDIUM': 0, 'LOW': 0, 'UNKNOWN': 0, 'NONE': 0} |
| ③ MySQL 直查任务与结果 | PASS | tasks/with_draft/confirmed = ['7', '7', '6'] |
