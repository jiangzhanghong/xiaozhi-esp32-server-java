ALTER TABLE sys_message
    ADD COLUMN totalTokens INT NULL COMMENT '模型报告的本轮 Token 数',
    ADD COLUMN firstTokenMs BIGINT NULL COMMENT '本轮首字时延（毫秒）',
    ADD INDEX idx_message_user_time (userId, createTime);
