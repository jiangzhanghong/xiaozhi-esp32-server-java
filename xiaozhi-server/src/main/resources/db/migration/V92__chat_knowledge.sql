-- 事实与源消息共用生命周期。历史消息默认不纳入长期记忆。
ALTER TABLE sys_message
    ADD COLUMN remembered TINYINT(1) NOT NULL DEFAULT 0,
    ADD KEY idx_chat_facts (userId, roleId, remembered, state, messageId);

CREATE TABLE sys_chat_document (
    documentId BIGINT NOT NULL AUTO_INCREMENT,
    userId INT UNSIGNED NOT NULL,
    roleId INT UNSIGNED NOT NULL,
    name VARCHAR(128) NOT NULL,
    content TEXT NOT NULL,
    PRIMARY KEY (documentId),
    KEY idx_chat_document_owner (userId, roleId),
    FOREIGN KEY (userId) REFERENCES sys_user(userId) ON DELETE CASCADE,
    FOREIGN KEY (roleId) REFERENCES sys_role(roleId) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
