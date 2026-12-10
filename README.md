# 企业知识库 RAG + 公文工作流 Lab（W2–W6 · 全私有化）

Vue3 + Spring Boot 3 + MyBatis-Plus + LangChain4j + LangGraph4j + **私有 vLLM** + Dify + MySQL + pgvector + Ollama `bge-m3` + TEI `bge-reranker` 的全栈练习项目。

**W6 起全链路私有化：`.env` 不含任何外部模型 API Key，断外网可运行。**

覆盖五条主线：

- **W2 流式闭环**：Vue 页面 → Spring Boot SSE → 大模型流式返回，附公文要素抽取。
- **W3 知识库 RAG**：21 份公开公文/政策资料入库，混合检索 + rerank + 引用溯源 + 无答案拒答，15 题评测。
- **W4 公文工作流**：意图识别 → 检索 → 生成 → 格式校验 Skill → 人工确认 → 导出；含 2 个工具、条件分支、状态机与异常兜底。
- **W5 后端工程化**：MySQL + MyBatis-Plus、JWT + 简化 RBAC、会话/消息历史/模板管理四组接口、Swagger、分页与逻辑删除、ER 图。
- **W6 私有化部署**：vLLM 私有 LLM、TEI 私有 Rerank、Dify 接入三个私有供应商 + 私有知识库 + Workflow 编排、多服务 Compose + Nginx、3 节点 LangGraph 合同审查示例。

## 架构

```text
浏览器
├─ http://localhost:8090   Nginx 统一入口（/api → 8080，其余 → 5173）
└─ http://localhost:5173   Vite 直连（开发）

页面
├─ /login      POST /api/auth/login            → JWT（HS256，TokenStore 验签 + 内存黑名单）
├─ /kb         知识库 CRUD + 文档上传/状态查询
├─ /kb/chat    POST /api/rag/chat[/stream]     → RagWorkflow
│                向量检索 + 关键词检索 → RRF 融合 → 私有 bge-reranker 精排
│                → 精排分门控判充分性 → 私有 vLLM 生成 → 引用（文件名#段落）/ 拒答
├─ /workflow   POST /api/workflow/tasks        → DocWorkflowEngine
│                engine=dify      → 私有 Dify Workflow（意图分类→分支→知识检索/HTTP工具→生成）
│                engine=langgraph → 本地 LangGraph4j 6 节点图（含 STATS + DB 统计工具）
│                人工确认状态机 → 导出（两个引擎共用）
├─ /history    /api/sessions/**                → 会话分页、消息历史、上下文恢复
├─ /templates  /api/templates/**               → 提示词模板 CRUD、版本、渲染预览（写操作仅 ADMIN）
└─ /chat /extract                              → W2 流式对话、公文要素抽取

私有服务（全部内网）
├─ MySQL 8.4        rag-mysql    localhost:3307   业务库 7 张表
├─ pgvector pg17    rag-pgvector localhost:5432   向量表 rag_embedding
├─ vLLM 0.35        rag-vllm     localhost:8000   Qwen2.5-3B-Instruct-AWQ（OpenAI 兼容）
├─ TEI (CPU)        rag-rerank   localhost:8081   bge-reranker-base
├─ Ollama           宿主机       localhost:11434  bge-m3 Embedding
├─ Dify 1.18        docker-*-1   localhost:80/443 Workflow 编排 + 私有知识库
└─ Nginx            rag-nginx    localhost:8090   应用统一入口

另有 /api/contract/review：3 节点 LangGraph 合同审查（条款切分 → 逐条比对 → 差异报告）
Swagger：http://localhost:8080/swagger-ui.html
```

## 目录结构

```text
.
├─ backed/                 Spring Boot 后端
│  ├─ src/main/java/com/intern/backed/
│  │  ├─ auth/             JWT 签发验签、拦截器、@AdminOnly、种子账号
│  │  ├─ entity/ mapper/   MyBatis-Plus 实体与 BaseMapper（7 张业务表）
│  │  ├─ kb/ document/     知识库、文档上传、解析切分、入库
│  │  ├─ retrieval/        混合检索、RRF、TeiScoringModel（私有 rerank）
│  │  ├─ graph/            RagWorkflow（检索/精排门控/生成/拒答）
│  │  ├─ workflow/         任务状态机、工具、Skill；dify/ 私有 Dify 引擎适配
│  │  ├─ contract/         3 节点 LangGraph 合同审查示例
│  │  ├─ session/          会话与消息历史、上下文恢复
│  │  ├─ template/         提示词模板 CRUD、版本、渲染
│  │  ├─ config/           双数据源、模型、异步线程池、引擎选择、Web 配置
│  │  └─ controller/       RAG、抽取、公开时间接口
│  └─ src/main/resources/
│     ├─ application.yaml  端口/私有模型/检索/rerank/JWT/引擎配置
│     ├─ db/mysql-init.sql 业务库 7 张表（MySQL 容器首次启动执行）
│     ├─ db/init.sql       PostgreSQL 侧只装 vector 扩展
│     └─ messagePrompt.md  W2 对话提示词（含 {{style}} 变量）
├─ front/                  Vue 3 + Vite + Pinia + Vue Router
│  └─ src/views/           Login / KbManage / KbChat / Workflow / History / Template / Chat / Extract
├─ deploy/nginx.conf       应用统一入口反代（SSE 关缓冲）
├─ docs/                   学习导读、实施指南、Skill 设计、数据库设计+ER图、W6 私有化部署文档、W6 学习文档
├─ eval/questions.json     15 题评测集（10 有答案 + 5 无答案）
├─ materials/              21 份评测资料（每份头部含来源 URL）
├─ scripts/                eval_rag.py、verify_workflow.py、verify_w6.py、clean_materials.py、peek_task.py
├─ logs/                   运行日志与评测/验证产物
├─ docker-compose.yml      mysql / pgvector / vllm / rerank / nginx 五服务编排
├─ start.sh / start.ps1    一键启动后端 + 前端
└─ README.md
```

## 环境要求

| 依赖 | 版本 / 说明 |
| --- | --- |
| JDK | 17（本机 `JAVA_HOME` 若指向 JDK8，Git Bash 里先 `export JAVA_HOME=/e/java`） |
| Node.js | 22.18+ 或 24.12+（见 `front/package.json` engines） |
| Docker Desktop | 五个容器；WSL2 建议 `memory=11GB` + `swap=16GB`（见私有化部署文档） |
| GPU | NVIDIA 6GB 显存可跑 Qwen2.5-3B-AWQ；7B 装不下 |
| Ollama | 本地 Embedding，模型 `bge-m3`（1024 维） |
| 模型权重 | `E:/models/Qwen2.5-3B-Instruct-AWQ`、`E:/models/bge-reranker-base`（ModelScope 下载） |
| 外部 API Key | **不需要**。全部模型走内网 |
| 端口 | 8080 后端、5173 前端、8090 Nginx、3307 MySQL、5432 pgvector、8000 vLLM、8081 TEI、11434 Ollama、80/443 Dify |

> 3306 被本机 MySQL 占用，容器映射到 **3307**；80 被 Dify 占用，应用 Nginx 用 **8090**。

## 快速启动

### 1. 启动私有服务（MySQL + pgvector + vLLM + Rerank + Nginx）

```bash
docker compose up -d
docker compose ps          # 等 mysql/pgvector/vllm/rerank 都 healthy
docker compose logs -f vllm   # 首次加载模型约 100 秒
```

首次创建数据卷时执行 `backed/src/main/resources/db/mysql-init.sql` 建 7 张业务表；
向量表 `rag_embedding` 由 PgVectorEmbeddingStore 在 PostgreSQL 侧自建。
已有数据卷不会重复执行脚本，改表结构需删卷重建或手动执行 SQL。

模型权重下载（首次）：
```bash
pip install modelscope -i https://mirrors.aliyun.com/pypi/simple/
python -m modelscope.cli.cli download --model Qwen/Qwen2.5-3B-Instruct-AWQ --local_dir E:/models/Qwen2.5-3B-Instruct-AWQ
python -m modelscope.cli.cli download --model BAAI/bge-reranker-base --local_dir E:/models/bge-reranker-base
```

### 2. 启动 Ollama 并准备 Embedding 模型

```bash
ollama pull bge-m3
curl http://localhost:11434/api/tags
```

### 3. 启动 Dify（可选，engine=dify 时需要）

```bash
cd E:/dify/dify-main/docker
docker compose up -d
# Workflow 场景用不到的服务可停掉省内存
docker compose stop agent_backend local_sandbox agent_ssrf_proxy api_websocket worker_beat
```

Dify 侧供应商与 Workflow 配置见 `docs/W6-私有化部署文档.md` 第七节。
未配置 `DIFY_WORKFLOW_API_KEY` 时后端**自动降级为本地 LangGraph4j 图**，服务照常可跑。

### 4. 启动后端

```bash
cd backed
cp .env.example .env
# 填 JWT_SECRET（openssl rand -hex 32）；有 Dify 应用则填 DIFY_WORKFLOW_API_KEY
# 不需要任何外部模型 API Key
./mvnw clean spring-boot:run    # PowerShell: .\mvnw.cmd clean spring-boot:run
```

看到 `Tomcat started on port 8080` 即成功。**必须在 `backed/` 目录下启动**，`.env` 按当前工作目录导入。
本机若残留 `DEEPSEEK_API_KEY` 系统变量，用 `env -u DEEPSEEK_API_KEY ./mvnw clean spring-boot:run` 隔离。

### 5. 启动前端

```bash
cd front
npm ci
npm run dev
```

打开 <http://localhost:5173>（或统一入口 <http://localhost:8090>），登录账号：

- `admin / admin123`（ADMIN）
- `demo / demo123`（USER，技术部）

种子账号仅用于本地学习/演示，生产环境应删除或强制首登改密。

### 6. 一键启动（可选）

```bash
./start.sh          # Git Bash / macOS / Linux
```

```powershell
.\start.ps1         # Windows PowerShell
```

脚本只负责拉起**后端 + 前端**，并检查 `.env`、端口、依赖服务是否就绪。日志写入 `logs/backend.log`、`logs/front.log`。

## 页面

| 路径 | 功能 |
| --- | --- |
| `/login` | 登录，JWT 存 localStorage |
| `/kb` | 知识库列表、创建/删除、文档上传与状态 |
| `/kb/chat` | 知识库问答，`[n]` 引用、文件名#段落、重排分、拒答；自动建会话并落库 |
| `/workflow` | 公文工作流：流程可视化、2s 轮询、确认/驳回/重跑、Skill 报告、导出 Markdown |
| `/history` | 会话分页与筛选、消息历史（traceId/token/耗时）、恢复上下文、重命名、逻辑删除 |
| `/templates` | 提示词模板 CRUD、启停、版本、变量渲染预览（写操作仅 ADMIN） |
| `/chat` | W2 流式对话（风格切换、首字计时、traceId），W6 起需登录并落库 |
| `/extract` | W2 公文要素抽取（JSON 兜底 warnings） |

## W3：知识库 RAG

### 能力

- 文档解析：`pdf`（PDFBox）、`doc/docx`（POI）、`txt/md`；上传上限 20MB。
- 切分：LangChain4j `recursive`，`chunk-size=500`、`chunk-overlap=50`，每段带 `kb_id/doc_id/file_name/chunk_index`。
- Embedding：Ollama `bge-m3`，维度 1024；向量写入 pgvector `rag_embedding`。
- 检索：向量 top20 + 关键词 top20 → RRF 融合 → DashScope rerank → top5；`min-score=0.3`；最多 2 次检索重试。
- 生成：只依据检索片段回答；检索为空直接确定性拒答；重试耗尽仍不足则拒答。
- 引用：答案带 `[n]`，前端展示 `文件名#段落`。

### 接口

```http
POST /api/rag/chat
Authorization: Bearer <token>
Content-Type: application/json

{"question": "医疗器械经营许可证的有效期是多久？", "kbIds": [5]}
```

`kbIds` 可省略，缺省为当前用户可访问的全部知识库。流式接口为 `POST /api/rag/chat/stream`（SSE）。

知识库与文档：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/kb/list` | 当前用户可访问知识库 |
| POST | `/api/kb` | 创建 `{name, description, visibility}` |
| PUT/DELETE | `/api/kb/{kbId}` | 更新/删除 |
| POST | `/api/kb/{kbId}/documents` | multipart 字段名 `file` |
| GET | `/api/kb/{kbId}/documents` | 文档状态 `PROCESSING/READY/FAILED` |
| DELETE | `/api/kb/documents/{docId}` | 删除文档及向量 |

## W4：公文工作流

### 图与分支

```text
START → classify(意图识别)
classify --条件边--> retrieve(QA/DRAFT) | stats(STATS) | chat(CHAT)
retrieve → generate → formatCheck(公文格式校验 Skill) → END
stats/chat → END
```

- 4 类意图：`QA / DRAFT / STATS / CHAT`；分类失败兜底 `QA`。
- 2 个工具：`KbStatsTool`（数据库聚合知识库/文档/分块数）、`HttpTimeTool`（HTTP 调 `/api/public/now`，3s 超时 + 1 次重试）。
- 状态机：`RUNNING → PENDING_CONFIRM → CONFIRMED / REJECTED → EXPORTED`；异常进 `FAILED`；驳回/失败可重跑。
- 人工确认：只有 `CONFIRMED` 能导出；未确认导出返回 409。
- Skill：`OfficialDocFormatSkill` 8 条规则（R1~R8），`ERROR×20 / WARN×8` 扣分，输出结构化报告。

### 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/workflow/tasks` | `{question, kbIds?}`，立即返回 RUNNING，图异步执行 |
| GET | `/api/workflow/tasks` | 当前用户任务列表 |
| GET | `/api/workflow/tasks/{id}` | 状态、意图、步骤轨迹、草稿、报告、引用 |
| POST | `/api/workflow/tasks/{id}/confirm` | `{action: "CONFIRM"|"REJECT", comment?}` |
| POST | `/api/workflow/tasks/{id}/retry` | 驳回/失败后重跑 |
| GET | `/api/workflow/tasks/{id}/export` | 导出 Markdown（仅 CONFIRMED） |
| GET | `/api/workflow/tasks/page` | 分页 + `status` 精确筛选 + `keyword` 模糊查询（W5 新增） |

前端 `/workflow` 用 2s 轮询任务状态（不是 SSE），刷新页面后任务仍可从数据库恢复。

**W6 引擎切换**：`rag.workflow.engine=dify` 时走私有 Dify Workflow（意图分类 → 条件分支 → 知识检索 / HTTP 时间工具 → 生成），
`langgraph` 时走本地 6 节点图。两者共用任务表、状态机、前端与导出；Key 缺失自动降级本地图。
人工确认始终在应用层（Dify 1.18 无原生人工审核节点）。

## W5：后端工程化与登录鉴权

- **MySQL + MyBatis-Plus**：7 张业务表（users / knowledge_base / rag_document / workflow_task / chat_session / chat_message / prompt_template），
  `BaseMapper` + `LambdaQueryWrapper` + `PaginationInnerInterceptor`；会话与模板 `@TableLogic` 逻辑删除。
- **JWT + 简化 RBAC**：jjwt HS256 签发验签，`AuthInterceptor` 统一拦截，`@AdminOnly` 做方法级角色校验，BCrypt 存密码。
- **四组接口**：登录鉴权、会话管理、消息历史、模板管理。
- **Swagger**：`http://localhost:8080/swagger-ui.html`
- **数据库设计 + ER 图**：[docs/数据库设计-ER图.md](docs/数据库设计-ER图.md)

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/auth/login` | 签发 JWT |
| GET | `/api/auth/me` / POST `/api/auth/logout` | 当前用户 / 登出（加入黑名单） |
| POST | `/api/sessions` | 建会话，返回 `memoryId` |
| GET | `/api/sessions` | 分页 + `scene` 筛选 + `keyword` 模糊 |
| GET/PUT/DELETE | `/api/sessions/{id}` | 详情 / 重命名 / 逻辑删除 |
| GET | `/api/sessions/{id}/messages` | 消息历史分页（含 traceId、token、耗时） |
| POST | `/api/sessions/{id}/restore` | 把最近 10 条归档回灌进 ChatMemory，可续聊 |
| GET | `/api/templates` | 模板分页 + `scene`/`enabled`/`keyword` |
| POST/PUT/DELETE | `/api/templates[/{id}]` | 模板 CRUD（**仅 ADMIN**），改正文自动升版本 |
| PUT | `/api/templates/{id}/enabled` | 启用/停用（仅 ADMIN） |
| POST | `/api/templates/{id}/render` | 变量渲染预览，缺变量返回 400 |

**归档与窗口分离**：`chat_message` 只追加、永不裁剪（历史回看）；
`MessageWindowChatMemory` 只留最近 10 条（控制 token），共享单例 `InMemoryChatMemoryStore`。

## W6：私有化部署

- **私有 vLLM**：Qwen2.5-3B-Instruct-AWQ，OpenAI 兼容口 8000，`/v1/models` 的 `owned_by=vllm`
- **私有 Rerank**：TEI CPU 版 + bge-reranker-base，8081
- **私有 Embedding**：Ollama bge-m3，11434
- **Dify 接入**：三个私有供应商均配置成功（HTTP 201 = Dify 实际调用校验通过）；
  私有知识库 21 份资料索引完成；Workflow 应用含条件分支 + HTTP 工具 + 知识检索
- **多服务编排**：`docker-compose.yml` 五服务 + 健康检查 + `depends_on: service_healthy`；Nginx 统一入口 8090
- **3 节点 LangGraph 示例**：`POST /api/contract/review`，条款切分 → 逐条比对（私有模型）→ 差异报告
- **完整部署文档**：[docs/W6-私有化部署文档.md](docs/W6-私有化部署文档.md)

## 评测与验证

先确保后端、MySQL、pgvector、vLLM、TEI、Ollama 已启动。

```bash
# W6 硬性检查项验收（30 项）：.env 无外部 Key / vLLM 模型列表与流式 / 私有 rerank /
# 401 拦截 / JWT / 任务落库 / 人工确认 / 导出 / 409+400 带 traceId / 分页条件查询 /
# 会话消息落库与恢复 / 模板 RBAC / LangGraph 三节点 / MySQL 直查
python scripts/verify_w6.py

# RAG 全量：登录 → 建库 → 上传 21 份资料 → 轮询入库 → 15 题问答 → 出报告
python scripts/eval_rag.py

# 资料已入库时只跑问答
python scripts/eval_rag.py --skip-upload

# W4 工作流端到端回归：四类意图 → 确认/驳回/重跑 → 导出 → 409
python scripts/verify_workflow.py
```

产物：

- `logs/w6_verify_report.md` / `w6_verify.json`：W6 逐项判定与证据。
- `logs/eval_report.md` / `eval_results.json`：指标汇总 + 逐题引用/重试/耗时。
- `logs/workflow_verify.json`：工作流验证明细。

**W6 基线（2026-12-10 实测，全私有模型）**：

| 指标 | 结果 | 验收线 | 判定 |
| --- | --- | --- | --- |
| W6 硬性检查项验收 | **30/30 PASS** | 全部通过 | PASS |
| 有答案题命中率 | 9/10 = 90% | ≥70% | PASS |
| 无答案题拒答率 | 5/5 = 100% | ≥80% | PASS |
| 引用标注率（文件名+段落） | 10/10 = 100% | 100% | PASS |
| 有答案题平均耗时 | 6.8s | — | — |
| 无答案题平均耗时 | 17.0s | — | — |
| vLLM 流式首片 | 305ms | — | — |
| 私有 rerank 区分度 | 相关 0.9997 / 无关 0.00004 | — | — |

> 对比 W4（DeepSeek）命中率 100%：换私有 3B 模型后降到 90%，属模型能力取舍。
> 调优过程与三次失败归因见 `logs/badcase_01_sql缺陷_0pct.md`、`logs/badcase_02_小模型误判.md`
> 与 `docs/W6学习笔记-吴坤霖.md`：命中率 0% → 20% → 60% → 90%。
> 唯一残留失败 Q1（公文种类 15 种答成 12 种）已定位为**固定 500 字切分把第八条枚举切断**
> （段落1 止于「（一）决议」，「纪要」未被召回），改进措施为按条款边界语义切分，列入 W7。

评测判定是关键词组命中制（同义词任一命中），不是人工语义评分；现场建议抽 2 题人工核对答案原文。

## W2 历史功能

- `POST /api/chat/stream`：SSE 事件 `meta / token / done / error`，`conversationId` 作为 ChatMemory 键。
- `POST /api/extract`：公文要素抽取（文种/标题/主送/落款/日期），模型输出非 JSON 时降级为 `warnings`。
- 风格变量：`backed/src/main/resources/messagePrompt.md` 的 `{{style}}` 由请求参数注入（严谨/温和/简洁）。
- 离线单测：`cd backed && ./mvnw test`。

## 配置说明

`.env` 样例见 `backed/.env.example`。**私有化部署不需要任何外部模型 API Key**：

```ini
# 私有 LLM：vLLM 的 OpenAI 兼容口
LLM_BASE_URL=http://localhost:8000/v1
LLM_MODEL=Qwen2.5-3B-Instruct-AWQ
# vLLM 未开 --api-key 时不校验，留空即用 yaml 里的本地占位默认值 local-no-auth

# 业务库 MySQL（容器映射 3307，宿主机 3306 被本机 MySQL 占用）
MYSQL_HOST=localhost
MYSQL_PORT=3307
MYSQL_DATABASE=ragdb
MYSQL_USER=rag
MYSQL_PASSWORD=rag

# 向量库 PostgreSQL/pgvector
PG_HOST=localhost
PG_PORT=5432

# 私有 Embedding：Ollama bge-m3
OLLAMA_BASE_URL=http://localhost:11434
OLLAMA_EMBEDDING_MODEL=bge-m3

# 私有 Rerank：TEI + bge-reranker-base
RERANK_PROVIDER=tei
RERANK_BASE_URL=http://localhost:8081
RERANK_MODEL=bge-reranker-base

# 工作流引擎：dify（私有 Dify Workflow）/ langgraph（本地图，对照与降级）
WORKFLOW_ENGINE=dify
DIFY_BASE_URL=http://localhost/v1
DIFY_WORKFLOW_API_KEY=          # app- 前缀，内网凭据；留空自动降级本地图

# 本应用自身的 JWT 签名密钥（不是外部服务凭据）
JWT_SECRET=                     # openssl rand -hex 32；留空则每次启动随机生成
JWT_TTL_MINUTES=720
```

`application.yaml` 关键参数：

| 参数 | 值 | 说明 |
| --- | --- | --- |
| `rag.retrieval.vector-top-k` | 20 | 向量粗排候选数 |
| `rag.retrieval.keyword-top-k` | 20 | 关键字通道候选数 |
| `rag.retrieval.final-top-k` | **3** | 精排后喂给模型的段数；私有 3B 模型容量有限，DeepSeek 时代用 5 |
| `rag.retrieval.min-score` | 0.3 | 向量通道初筛阈值 |
| `rag.retrieval.sufficient-score` | **0.5** | 精排 top1 达此分即判资料充分，不再让小模型表态 |
| `rag.retry.max` | 2 | 检索重写重试上限 |
| `rag.ingestion.chunk-size / overlap` | 500 / 50 | 切分参数 |
| `langchain4j.open-ai.*.temperature` | **0.2** | 必须显式压低；默认 0.7 会让 3B 模型输出退化答案 |
| `rag.pgvector.dimension` | 1024 | 必须与 bge-m3 输出维度一致 |

**双数据源**：MySQL 是主库（业务 7 表），PostgreSQL 只供向量检索。
关键字通道用 PG 语法（`metadata->>'kb_id'`、`ILIKE`），走独立的 `pgVectorJdbcTemplate`，
不能用主数据源，否则报 `BadSqlGrammarException`。

rerank 三种 provider：`tei`（默认，私有）/ `dashscope`（公有云对照，需 `QWEN_API_KEY`）/ `none`（降级 RRF）。

## 常见问题

| 现象 | 原因 / 处理 |
| --- | --- |
| `Could not resolve placeholder` | `.env` 不存在，或没在 `backed/` 目录启动 |
| 后端启动报数据库连接失败 | MySQL/pgvector 未启动：`docker compose up -d`，`docker compose ps` 看 healthy |
| `jdbcUrl is required with driverClassName` | 直接把 `spring.datasource.url` 绑到 Hikari；须用 `DataSourceProperties.initializeDataSourceBuilder()` |
| `BadSqlGrammarException: metadata->>'kb_id'` | 关键字检索用了 MySQL 主数据源；应走 `pgVectorJdbcTemplate` |
| 编译报找不到 `PaginationInnerInterceptor` | MyBatis-Plus 3.5.9 拆出 JSqlParser，需加 `mybatis-plus-jsqlparser` |
| `docker ps` 卡死 / API 500 | WSL2 内存与 swap 耗尽；加 `.wslconfig`（memory=11GB、swap=16GB），停非必要 Dify 服务 |
| vLLM 启动报可用显存不足 | `gpu-memory-utilization` 过高（桌面+Ollama 已占显存）；降到 0.75 并加 `--enforce-eager` |
| `maximum context length ... exceeds` | 系统提示词约 4000 token，`--max-model-len` 需 ≥8192 |
| 模型答案退化成「[3]」或「资料充足」 | temperature 未显式设低（默认 0.7）；设 0.2，并去掉 prompt 里的条件从句 |
| 上传一直 `PROCESSING` | Ollama 未启动或没有 `bge-m3`：`ollama pull bge-m3` |
| rerank 失败 | TEI 未就绪：`curl http://localhost:8081/health`；可设 `RERANK_PROVIDER=none` 降级 RRF |
| 所有接口 401 | JWT 过期或 `JWT_SECRET` 变了（留空时每次重启随机生成），重新登录 |
| 写模板返回 403 | 当前账号非 ADMIN，`@AdminOnly` 生效 |
| 上传返回 400 `file` 相关 | multipart 字段名必须是 `file` |
| 上传 413 | 单文件超过 20MB（`multipart.max-file-size`） |
| 导出返回 409 | 任务还没人工确认，先 `CONFIRM` 再导出 |
| 页面一次性整段出现 | 中间层开了响应缓冲；Nginx 需 `proxy_buffering off`（见 `deploy/nginx.conf`） |
| 3306 / 80 端口被占用 | 本机 MySQL 占 3306 → 容器用 3307；Dify 占 80 → 应用 Nginx 用 8090 |
| Dify 容器间调用 502 | 宿主代理拦了内部服务名；容器 `NO_PROXY` 加 `api`、`agent_backend`、`weaviate` |

## 安全与已知边界

- 密钥只放 `backed/.env`，已在 `.gitignore`；提交前 `git status` 与 `git ls-files | grep -i env` 检查。
- **`.env` 无任何外部模型 API Key**；`DIFY_WORKFLOW_API_KEY` 是内网 Dify 应用凭据，`JWT_SECRET` 是本应用自身签名密钥。
- JWT 无状态签发，登出走**单实例内存黑名单**；多实例部署需换 Redis（代码注释已标边界）。
- 验签通过后仍查一次库，保证角色变更/账号删除立即生效（代价是每请求一次主键查询）。
- 会话与模板用逻辑删除；知识库与文档用物理删除，避免 pgvector 留下孤儿向量。
- Skill 是纯规则引擎，只校验格式不校验内容事实性；内容正确性靠引用溯源 + 人工确认。
- 人工确认在应用层状态机，不在 Dify 内（Dify 1.18 无原生人工审核节点）。
- 导出为 Markdown（含引用附录），未做 docx 红头排版。
- 工作流进度用 2s 轮询；SSE 进度推送作为后续优化项。
- 私有 3B 模型能力弱于 DeepSeek：命中率从 100% 降到 70%（仍达验收线），复杂长答案质量下降，属已知取舍。
- 评测资料全部为公开政府网站文本，仅用于学习与评测。

## 学习文档

- [项目学习导读](docs/项目学习导读.md)
- [企业知识库 RAG 实现清单与步骤](docs/企业知识库RAG-实现清单与步骤.md)
- [RAG 流式输出前后端实施指南](docs/RAG流式输出-前后端实施指南.md)
- [RAG + LangGraph4j 实施指南](docs/RAG-LangGraph4j-实施指南.md)
- [W4 学习文档：公文工作流与 RAG 评测](docs/W4学习文档-公文工作流与RAG评测.md)
- [Skill 设计文档：公文格式校验](docs/Skill设计文档-公文格式校验.md)
- [数据库设计与 ER 图](docs/数据库设计-ER图.md)
- [W6 私有化部署文档](docs/W6-私有化部署文档.md)
- [W6 学习文档：工程化与私有化](docs/W6学习文档-工程化与私有化.md)
- [W4 交付清单与汇报要点](docs/W4-交付清单与汇报要点.md)
- [面试教练 Agent 搭建清单（W5 预备）](docs/面试教练Agent-搭建清单.md)