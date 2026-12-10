-- 业务库（MySQL 8.4）初始化脚本
-- 向量表 rag_embedding 不在这里：它由 PgVectorEmbeddingStore 在 PostgreSQL 侧自建
-- 容器首次初始化数据卷时自动执行；改表结构需删卷重建或手动执行本文件
CREATE DATABASE IF NOT EXISTS ragdb DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE ragdb;

CREATE TABLE IF NOT EXISTS users (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    username      VARCHAR(64)  NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(16)  NOT NULL DEFAULT 'USER' COMMENT 'ADMIN / USER，简化 RBAC',
    department    VARCHAR(64)  NOT NULL DEFAULT '',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username (username)
) ENGINE = InnoDB COMMENT '用户表';

CREATE TABLE IF NOT EXISTS knowledge_base (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    name        VARCHAR(128) NOT NULL,
    description VARCHAR(512) NOT NULL DEFAULT '',
    owner_id    BIGINT       NOT NULL,
    department  VARCHAR(64)  NOT NULL DEFAULT '',
    visibility  VARCHAR(16)  NOT NULL DEFAULT 'PRIVATE' COMMENT 'PRIVATE / DEPARTMENT / PUBLIC',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_kb_owner (owner_id),
    CONSTRAINT fk_kb_owner FOREIGN KEY (owner_id) REFERENCES users (id)
) ENGINE = InnoDB COMMENT '知识库表';

-- 文档做物理删除：删文档时必须同步删 pgvector 里的向量，逻辑删除会留下孤儿向量
CREATE TABLE IF NOT EXISTS rag_document (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    kb_id       BIGINT        NOT NULL,
    file_name   VARCHAR(255)  NOT NULL,
    file_type   VARCHAR(16)   NOT NULL,
    file_size   BIGINT        NOT NULL DEFAULT 0,
    status      VARCHAR(16)   NOT NULL DEFAULT 'PROCESSING' COMMENT 'PROCESSING / READY / FAILED',
    error_msg   VARCHAR(1024) NULL,
    chunk_count INT           NOT NULL DEFAULT 0,
    uploaded_by BIGINT        NOT NULL,
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_rag_document_kb (kb_id),
    CONSTRAINT fk_doc_kb FOREIGN KEY (kb_id) REFERENCES knowledge_base (id) ON DELETE CASCADE,
    CONSTRAINT fk_doc_uploader FOREIGN KEY (uploaded_by) REFERENCES users (id)
) ENGINE = InnoDB COMMENT '知识库文档元数据表';

-- 状态机 RUNNING→PENDING_CONFIRM→CONFIRMED/REJECTED→EXPORTED，异常进 FAILED
CREATE TABLE IF NOT EXISTS workflow_task (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    question        VARCHAR(1024) NOT NULL,
    kb_ids          VARCHAR(255)  NOT NULL DEFAULT '' COMMENT '逗号分隔的知识库 id',
    status          VARCHAR(24)   NOT NULL DEFAULT 'RUNNING',
    intent          VARCHAR(16)   NOT NULL DEFAULT '',
    draft           TEXT          NULL,
    format_report   TEXT          NULL COMMENT 'Skill 输出的 JSON 报告',
    sources         TEXT          NULL COMMENT '引用来源 JSON 数组',
    steps           TEXT          NULL COMMENT '节点执行轨迹 JSON 数组',
    confirm_comment VARCHAR(512)  NOT NULL DEFAULT '',
    error_msg       VARCHAR(1024) NULL,
    created_by      BIGINT        NOT NULL,
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_workflow_task_user (created_by),
    KEY idx_workflow_task_status (status),
    CONSTRAINT fk_task_user FOREIGN KEY (created_by) REFERENCES users (id)
) ENGINE = InnoDB COMMENT '工作流任务表';

CREATE TABLE IF NOT EXISTS chat_session (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL,
    title      VARCHAR(128) NOT NULL DEFAULT '新会话',
    scene      VARCHAR(16)  NOT NULL DEFAULT 'CHAT' COMMENT 'CHAT / RAG',
    memory_id  VARCHAR(128) NOT NULL COMMENT 'LangChain4j ChatMemory 的 key，用于恢复上下文',
    kb_ids     VARCHAR(255) NOT NULL DEFAULT '',
    deleted    TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 正常 / 1 已删',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_session_memory (memory_id),
    KEY idx_session_user (user_id, deleted)
) ENGINE = InnoDB COMMENT '会话表';

-- 消息只追加不改写，保留 traceId / token 用量 / 耗时，供历史回看与评测复盘
CREATE TABLE IF NOT EXISTS chat_message (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    session_id  BIGINT      NOT NULL,
    role        VARCHAR(16) NOT NULL COMMENT 'user / assistant',
    content     MEDIUMTEXT  NULL,
    sources     TEXT        NULL COMMENT 'RAG 引用来源 JSON 数组',
    trace_id    VARCHAR(64) NOT NULL DEFAULT '',
    prompt_tokens     INT   NOT NULL DEFAULT 0,
    completion_tokens INT   NOT NULL DEFAULT 0,
    elapsed_ms  BIGINT      NOT NULL DEFAULT 0,
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_message_session (session_id, id),
    CONSTRAINT fk_message_session FOREIGN KEY (session_id) REFERENCES chat_session (id) ON DELETE CASCADE
) ENGINE = InnoDB COMMENT '消息历史表';

CREATE TABLE IF NOT EXISTS prompt_template (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    name       VARCHAR(128) NOT NULL,
    scene      VARCHAR(32)  NOT NULL DEFAULT 'CHAT' COMMENT 'CHAT / EXTRACT / WORKFLOW',
    content    TEXT         NOT NULL COMMENT '含 {{变量}} 占位符的提示词正文',
    variables  VARCHAR(512) NOT NULL DEFAULT '' COMMENT '逗号分隔的变量名',
    version    INT          NOT NULL DEFAULT 1,
    enabled    TINYINT      NOT NULL DEFAULT 1,
    deleted    TINYINT      NOT NULL DEFAULT 0,
    created_by BIGINT       NOT NULL,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_template_scene (scene, enabled, deleted),
    CONSTRAINT fk_template_user FOREIGN KEY (created_by) REFERENCES users (id)
) ENGINE = InnoDB COMMENT '提示词模板表';