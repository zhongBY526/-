# 数据库设计与 ER 图（W5/W6）

> 实测环境：MySQL 8.4（容器 `rag-mysql`，宿主机端口 **3307**）+ PostgreSQL 17/pgvector（容器 `rag-pgvector`，5432）
> 建表脚本：`backed/src/main/resources/db/mysql-init.sql`（业务库）、`backed/src/main/resources/db/init.sql`（向量扩展）

## 一、为什么是「MySQL + pgvector」双库

培养计划 W5 要求 MySQL + MyBatis-Plus，W3 的向量检索依赖 pgvector。两者职责不同，强行合一会砸掉已跑通的 RAG：

| 库 | 存什么 | 为什么 |
| --- | --- | --- |
| MySQL 8.4 | 用户、知识库、文档元数据、工作流任务、会话、消息、提示词模板 | 事务、外键、分页、逻辑删除、条件查询——业务数据的强项；MyBatis-Plus 直接支持 |
| PostgreSQL 17 + pgvector | `rag_embedding` 向量表（1024 维） | MySQL 8.4 没有原生向量索引与相似度算子；pgvector 提供 HNSW/IVFFlat 与 `<=>` 距离运算 |

**边界约定**：MySQL 是业务事实的唯一来源；pgvector 只是可重建的检索索引。
删文档必须同步删向量（所以 `rag_document` 用物理删除），清空向量后可由 `materials/` 重新入库重建。

`PgVectorEmbeddingStore` 自建 JDBC 连接（`rag.pgvector.*`），**不走 Spring 主 DataSource**，
所以主 DataSource 切到 MySQL 不影响向量检索。

## 二、ER 图

```mermaid
erDiagram
    users ||--o{ knowledge_base : "owner_id"
    users ||--o{ rag_document : "uploaded_by"
    users ||--o{ workflow_task : "created_by"
    users ||--o{ chat_session : "user_id"
    users ||--o{ prompt_template : "created_by"
    knowledge_base ||--o{ rag_document : "kb_id (CASCADE)"
    chat_session ||--o{ chat_message : "session_id (CASCADE)"

    users {
        bigint id PK
        varchar username UK
        varchar password_hash "BCrypt"
        varchar role "ADMIN/USER"
        varchar department
        datetime created_at
    }
    knowledge_base {
        bigint id PK
        varchar name
        varchar description
        bigint owner_id FK
        varchar department
        varchar visibility "PRIVATE/DEPARTMENT/PUBLIC"
        datetime created_at
    }
    rag_document {
        bigint id PK
        bigint kb_id FK
        varchar file_name
        varchar file_type
        bigint file_size
        varchar status "PROCESSING/READY/FAILED"
        varchar error_msg
        int chunk_count
        bigint uploaded_by FK
        datetime created_at
    }
    workflow_task {
        bigint id PK
        varchar question
        varchar kb_ids "逗号分隔"
        varchar status "状态机"
        varchar intent "QA/DRAFT/STATS/CHAT"
        text draft
        text format_report "Skill JSON"
        text sources "引用 JSON"
        text steps "节点轨迹 JSON"
        varchar confirm_comment
        varchar error_msg
        bigint created_by FK
        datetime created_at
        datetime updated_at
    }
    chat_session {
        bigint id PK
        bigint user_id FK
        varchar title
        varchar scene "CHAT/RAG"
        varchar memory_id UK "ChatMemory key"
        varchar kb_ids
        tinyint deleted "逻辑删除"
        datetime created_at
        datetime updated_at
    }
    chat_message {
        bigint id PK
        bigint session_id FK
        varchar role "user/assistant"
        mediumtext content
        text sources
        varchar trace_id
        int prompt_tokens
        int completion_tokens
        bigint elapsed_ms
        datetime created_at
    }
    prompt_template {
        bigint id PK
        varchar name
        varchar scene "CHAT/EXTRACT/WORKFLOW"
        text content "含 {{变量}}"
        varchar variables
        int version
        tinyint enabled
        tinyint deleted "逻辑删除"
        bigint created_by FK
        datetime created_at
        datetime updated_at
    }
```

向量表（PostgreSQL 侧，由 `PgVectorEmbeddingStore` 自建）：

```
rag_embedding(embedding_id UUID PK, embedding VECTOR(1024), text TEXT, metadata JSON)
metadata 内含 kb_id / doc_id / file_name / chunk_index，检索时按 kb_id 过滤实现知识库隔离
```

## 三、索引设计

| 表 | 索引 | 支撑的查询 |
| --- | --- | --- |
| users | `uk_users_username` (UNIQUE) | 登录按用户名精确查；防重复注册 |
| knowledge_base | `idx_kb_owner` | 按属主列出知识库 |
| rag_document | `idx_rag_document_kb` | 文档列表按 kb_id 过滤 |
| workflow_task | `idx_workflow_task_user` | 「我的任务」分页 |
| workflow_task | `idx_workflow_task_status` | 按状态筛选（待确认/失败） |
| chat_session | `uk_session_memory` (UNIQUE) | 按 memoryId 定位会话，恢复上下文 |
| chat_session | `idx_session_user(user_id, deleted)` | 会话列表：先按用户过滤再排除逻辑删除 |
| chat_message | `idx_message_session(session_id, id)` | 消息按会话正序分页；取最近 N 条 |
| prompt_template | `idx_template_scene(scene, enabled, deleted)` | 按场景取启用模板 |

## 四、关键设计取舍

**1. 逻辑删除只用在会话与模板**
`chat_session` / `prompt_template` 带 `deleted` 字段，MyBatis-Plus `@TableLogic` 自动把 `deleteById`
改写成 `UPDATE deleted=1`，查询自动追加 `deleted=0`。
`rag_document` / `knowledge_base` 保持物理删除：它们与 pgvector 里的向量一一对应，
逻辑删除会留下查不到元数据的孤儿向量，引用溯源会显示错误来源。

**2. 消息表只追加，不改写**
`chat_message` 保留 `trace_id` / `prompt_tokens` / `completion_tokens` / `elapsed_ms`，
用于历史回看与评测复盘。它与 LangChain4j 的 `ChatMemory`（最近 10 条窗口）**是两套东西**：
- 归档：完整历史，落 MySQL，永不裁剪
- 窗口：`MessageWindowChatMemory` + 共享 `InMemoryChatMemoryStore`，只留最近 10 条控制 token

`POST /api/sessions/{id}/restore` 把归档最近 10 条回灌进窗口，实现「重启后历史会话可恢复」。

**3. 工作流状态机用「带前置条件的 UPDATE」做乐观并发控制**
```sql
UPDATE workflow_task SET status=? WHERE id=? AND status=?
```
返回受影响行数 0 即表示状态已被别人推进，接口返回 409。
不用 `SELECT` 再 `UPDATE`，避免两次查询之间的竞态。

**4. JSON 字段用 TEXT 而非 MySQL JSON 类型**
`sources` / `steps` / `format_report` 只需整体读写，不做 JSON 路径查询；
TEXT 让 MyBatis-Plus 映射保持 `String`，序列化交给 Jackson，避免类型处理器复杂度。
注意 MySQL 的 TEXT 列**不支持 DEFAULT**，所以这些列可空，仓储层统一把 null 归一为 `""`。

**5. 外键保留**
业务表之间保留外键（`fk_task_user` 等），让「删用户前必须先处理其任务」这类约束由数据库兜底，
而不是只靠应用层自觉。文档表对知识库用 `ON DELETE CASCADE`，与向量清理逻辑配合。

## 五、初始化与迁移

```bash
# 首次启动：容器自动执行 mysql-init.sql（仅在数据卷为空时执行）
docker compose up -d mysql pgvector

# 改表结构后重建（会丢数据，仅开发环境）
docker compose down
docker volume rm project-study_mysql-data
docker compose up -d mysql

# 手动执行脚本（不删卷）
docker exec -i rag-mysql mysql -urag -prag ragdb < backed/src/main/resources/db/mysql-init.sql
```

> 从 W4 的 PostgreSQL 业务表迁到 MySQL 时，业务数据不自动搬迁：
> 知识库与文档由 `python scripts/eval_rag.py` 重新入库重建，向量索引需先 `TRUNCATE rag_embedding`
> 避免新旧 doc_id 混淆。用户表由 `AdminSeeder` 重新种入 admin/demo。