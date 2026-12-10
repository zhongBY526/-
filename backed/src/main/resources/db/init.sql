-- PostgreSQL 侧只负责向量检索：业务表已迁至 MySQL（见 mysql-init.sql）
-- 向量表 rag_embedding 由 PgVectorEmbeddingStore createTable(true) 自建，这里只装扩展
CREATE EXTENSION IF NOT EXISTS vector;