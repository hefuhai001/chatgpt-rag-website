-- ===========================================================================
-- 应用表结构：应用启动时由 spring.sql.init 自动执行（可重复执行）
-- ===========================================================================

-- ---------------------------------------------------------------------------
-- 知识库登记表：一个知识库对应 Milvus 里的一个集合（collection）
-- Milvus 只存向量与文本，无法枚举"有哪些知识库"，因此由 MySQL 做权威目录
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS rag_knowledge_base
(
    id              VARCHAR(64)  NOT NULL COMMENT '知识库 ID（UUID）',
    name            VARCHAR(128) NOT NULL COMMENT '展示名称（可修改）',
    collection_name VARCHAR(128) NOT NULL COMMENT 'Milvus 集合名（创建后不可变）',
    embedding_model VARCHAR(64)  NOT NULL COMMENT '向量模型，决定维度与分数可比性',
    vector_dim      INT          NOT NULL COMMENT '向量维度',
    description     VARCHAR(255) NOT NULL DEFAULT '' COMMENT '说明',
    doc_count       INT          NOT NULL DEFAULT 0 COMMENT '文档数（冗余统计，读接口会实算）',
    chunk_strategy  VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '分块策略：fixed/paragraph/semantic，空串跟随全局',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_rag_kb_name (name),
    UNIQUE KEY uk_rag_kb_collection (collection_name)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='知识库登记表';

-- ---------------------------------------------------------------------------
-- 旧库升级：补 rag_knowledge_base.chunk_strategy 列（空串表示跟随全局配置）
-- MySQL 8 不支持 ADD COLUMN IF NOT EXISTS，用 information_schema 判断保证幂等
-- ---------------------------------------------------------------------------
SET @chunk_col := (SELECT COUNT(*)
                   FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE()
                     AND TABLE_NAME = 'rag_knowledge_base'
                     AND COLUMN_NAME = 'chunk_strategy');
SET @ddl := IF(@chunk_col = 0,
               'ALTER TABLE rag_knowledge_base ADD COLUMN chunk_strategy VARCHAR(16) NOT NULL DEFAULT '''' COMMENT ''分块策略：fixed/paragraph/semantic，空串跟随全局'' AFTER doc_count',
               'DO 0');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 已入库文档登记表（Milvus 只存向量，无法枚举"有哪些文档"，因此单独用 MySQL 维护）
-- 文件名唯一性从"全局唯一"收敛为"知识库内唯一"
CREATE TABLE IF NOT EXISTS rag_document
(
    id          VARCHAR(64)  NOT NULL COMMENT '文档 ID（UUID）',
    kb_id       VARCHAR(64)  NOT NULL DEFAULT 'kb-default' COMMENT '所属知识库 ID',
    file_name   VARCHAR(255) NOT NULL COMMENT '原始文件名',
    chunk_count INT          NOT NULL DEFAULT 0 COMMENT '分块数量',
    size_bytes  BIGINT       NOT NULL DEFAULT 0 COMMENT '原始文件大小（字节）',
    uploaded_at DATETIME(3)  NOT NULL COMMENT '上传时间',
    PRIMARY KEY (id),
    KEY idx_rag_document_kb (kb_id, uploaded_at),
    KEY idx_rag_document_file_name (file_name)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='RAG 文档登记表';

-- ---------------------------------------------------------------------------
-- 旧库升级：补 rag_document.kb_id 列与索引
-- MySQL 8 不支持 ADD COLUMN IF NOT EXISTS，用 information_schema 判断保证幂等
-- ---------------------------------------------------------------------------
SET @kb_col := (SELECT COUNT(*)
                FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'rag_document'
                  AND COLUMN_NAME = 'kb_id');
SET @ddl := IF(@kb_col = 0,
               'ALTER TABLE rag_document ADD COLUMN kb_id VARCHAR(64) NOT NULL DEFAULT ''kb-default'' COMMENT ''所属知识库 ID'' AFTER id',
               'DO 0');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @kb_idx := (SELECT COUNT(*)
                FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'rag_document'
                  AND INDEX_NAME = 'idx_rag_document_kb');
SET @ddl := IF(@kb_idx = 0,
               'ALTER TABLE rag_document ADD INDEX idx_rag_document_kb (kb_id, uploaded_at)',
               'DO 0');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 推荐问题（问答页"试试问"列表）：由后台动态维护，无需改代码重新部署
-- enabled=0 时前台不展示；sort_order 越小越靠前，相同则按创建时间
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS rag_suggested_question
(
    id         VARCHAR(64)  NOT NULL COMMENT '问题 ID（UUID 或内置固定值）',
    label      VARCHAR(64)  NOT NULL COMMENT '按钮展示文本（短标签）',
    question   VARCHAR(512) NOT NULL COMMENT '点击后实际发送的问题',
    icon       VARCHAR(64)  NOT NULL DEFAULT 'help-circle' COMMENT 'lucide 图标名',
    sort_order INT          NOT NULL DEFAULT 0 COMMENT '排序值，越小越靠前',
    enabled    TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '1 展示 / 0 隐藏',
    created_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_rag_suggested_question_sort (enabled, sort_order)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='问答页推荐问题';

-- 内置默认问题（INSERT IGNORE：后台改过或删过之后重启不会被覆盖回来）
INSERT IGNORE INTO rag_suggested_question (id, label, question, icon, sort_order, enabled)
VALUES ('sq-1', '产品保修期', '产品保修期是多久？', 'shield-check', 10, 1),
       ('sq-2', '退款流程', '如何申请退款？', 'rotate-ccw', 20, 1),
       ('sq-3', '客服时间', '客服工作时间？', 'clock', 30, 1),
       ('sq-4', '联系方式', '联系我们的方式', 'phone', 40, 1);

-- ---------------------------------------------------------------------------
-- 用户表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user
(
    id         VARCHAR(64)  NOT NULL COMMENT '用户 ID（UUID）',
    username   VARCHAR(64)  NOT NULL COMMENT '登录名',
    password   VARCHAR(100) NOT NULL COMMENT '密码（BCrypt 哈希，不存明文）',
    nickname   VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '昵称',
    enabled    TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 禁用',
    created_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_username (username)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='系统用户表';

-- ---------------------------------------------------------------------------
-- 角色表：ADMIN 可进入后台，USER 只能使用问答
-- 内置角色由本脚本幂等写入，built_in=1 的角色不允许删除
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_role
(
    id          VARCHAR(64)  NOT NULL COMMENT '角色 ID（UUID 或内置固定值）',
    code        VARCHAR(32)  NOT NULL COMMENT '角色编码（大写，如 ADMIN / USER）',
    name        VARCHAR(64)  NOT NULL COMMENT '角色名称',
    description VARCHAR(255) NOT NULL DEFAULT '' COMMENT '角色说明',
    built_in    TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1 内置角色 / 0 自定义角色',
    created_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_code (code)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='系统角色表';

-- ---------------------------------------------------------------------------
-- 用户-角色关联表（多对多）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user_role
(
    user_id    VARCHAR(64) NOT NULL COMMENT '用户 ID',
    role_id    VARCHAR(64) NOT NULL COMMENT '角色 ID',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '授予时间',
    PRIMARY KEY (user_id, role_id),
    KEY idx_sys_user_role_role (role_id),
    CONSTRAINT fk_sys_user_role_user FOREIGN KEY (user_id) REFERENCES sys_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_sys_user_role_role FOREIGN KEY (role_id) REFERENCES sys_role (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='用户角色关联表';

-- 内置角色（幂等：重复执行只更新名称与说明，不改 ID）
INSERT INTO sys_role (id, code, name, description, built_in)
VALUES ('role-admin', 'ADMIN', '管理员', '可进入后台管理知识库文档、用户与角色', 1),
       ('role-user', 'USER', '普通用户', '可使用知识库问答功能', 1)
ON DUPLICATE KEY UPDATE name = VALUES(name),
                        description = VALUES(description),
                        built_in = VALUES(built_in);

-- ---------------------------------------------------------------------------
-- 会话表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS chat_session
(
    id            VARCHAR(64)  NOT NULL COMMENT '会话 ID（UUID）',
    user_id       VARCHAR(64)  NOT NULL COMMENT '所属用户 ID',
    title         VARCHAR(128) NOT NULL DEFAULT '新会话' COMMENT '会话标题（取首个提问的前 30 字）',
    message_count INT          NOT NULL DEFAULT 0 COMMENT '消息条数（含提问与回答）',
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后活跃时间',
    PRIMARY KEY (id),
    KEY idx_chat_session_user (user_id, updated_at),
    CONSTRAINT fk_chat_session_user FOREIGN KEY (user_id) REFERENCES sys_user (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='对话会话表';

-- ---------------------------------------------------------------------------
-- 对话记录表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS chat_message
(
    id         VARCHAR(64) NOT NULL COMMENT '消息 ID（UUID）',
    session_id VARCHAR(64) NOT NULL COMMENT '所属会话 ID',
    user_id    VARCHAR(64) NOT NULL COMMENT '所属用户 ID（冗余，便于按用户检索）',
    role       VARCHAR(16) NOT NULL COMMENT '角色：user / assistant',
    content    TEXT        NOT NULL COMMENT '消息正文',
    refs       TEXT        NULL COMMENT '回答引用的知识库片段（JSON 数组字符串）',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_chat_message_session (session_id, created_at),
    KEY idx_chat_message_user (user_id, created_at),
    CONSTRAINT fk_chat_message_session FOREIGN KEY (session_id) REFERENCES chat_session (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='对话消息记录表';
