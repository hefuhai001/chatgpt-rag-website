-- 已入库文档登记表（Milvus 只存向量，无法枚举"有哪些文档"，因此单独用 MySQL 维护）
CREATE TABLE IF NOT EXISTS rag_document
(
    id          VARCHAR(64)  NOT NULL COMMENT '文档 ID（UUID）',
    file_name   VARCHAR(255) NOT NULL COMMENT '原始文件名',
    chunk_count INT          NOT NULL DEFAULT 0 COMMENT '分块数量',
    size_bytes  BIGINT       NOT NULL DEFAULT 0 COMMENT '原始文件大小（字节）',
    uploaded_at DATETIME(3)  NOT NULL COMMENT '上传时间',
    PRIMARY KEY (id),
    KEY idx_rag_document_file_name (file_name),
    KEY idx_rag_document_uploaded_at (uploaded_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='RAG 文档登记表';
