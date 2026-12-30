package com.xiaozhi.message.service;

import com.xiaozhi.message.dal.mysql.mapper.ChatKnowledgeMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "XIAOZHI_KNOWLEDGE_TEST_URL", matches = ".+")
class ChatKnowledgeDatabaseTest {
    @Test
    void ownerFiltersProtectReadWriteAndLogicalDeleteRemovesEdges() throws Exception {
        var source = new DriverManagerDataSource(System.getenv("XIAOZHI_KNOWLEDGE_TEST_URL"),
            System.getenv("XIAOZHI_KNOWLEDGE_TEST_USERNAME"), System.getenv("XIAOZHI_KNOWLEDGE_TEST_PASSWORD"));
        var db = new JdbcTemplate(source);
        var factory = new SqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setMapperLocations(new ClassPathResource("mapper/message/ChatKnowledgeMapper.xml"));
        var session = new SqlSessionTemplate(factory.getObject());
        var service = new ChatKnowledgeService(session.getMapper(ChatKnowledgeMapper.class));
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            int user = db.queryForObject("SELECT MIN(userId) FROM sys_user", Integer.class);
            db.update("INSERT INTO sys_role (roleName, voiceName, userId) VALUES ('knowledge-test', 'voice', ?)", user);
            int role = db.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
            db.update("""
                INSERT INTO sys_message (userId, roleId, deviceId, sessionId, sender, source, message, remembered)
                VALUES (?, ?, ?, 'knowledge-test', 'user', 'web', '记住：小红是我的姐姐', 1)
                """, user, role, "web:" + user);
            long id = service.facts(user, role, null).getFirst().messageId();
            assertThat(service.facts(user, role, id)).isEmpty();
            service.addDocument(user, role, "指南.md", "门禁支持蓝牙");
            var doc = service.documents(user, role).getFirst();
            assertThat(doc.content()).isNull();
            assertThat(service.recall(user, role, "门禁")).hasSize(2);
            assertThat(service.recall(user + 1, role, "门禁")).isEmpty();
            assertThat(service.recall(user, role + 1, "门禁")).isEmpty();
            assertThat(service.deleteDocument(user + 1, role, doc.documentId())).isZero();
            assertThat(service.forget(user, role + 1, id)).isZero();
            assertThat(service.deleteDocument(user, role, doc.documentId())).isOne();
            assertThat(service.facts(user, role, null).getFirst().edge().to()).isEqualTo("小红");
            db.update("UPDATE sys_message SET state = '0' WHERE messageId = ?", id);
            session.clearCache();
            assertThat(service.facts(user, role, null)).isEmpty();
            db.update("UPDATE sys_message SET state = '1' WHERE messageId = ?", id);
            assertThat(service.forget(user, role, id)).isOne();
            assertThat(service.recall(user, role, "门禁")).isEmpty();
        });
    }
}
