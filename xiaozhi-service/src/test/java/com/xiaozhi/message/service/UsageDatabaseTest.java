package com.xiaozhi.message.service;

import com.xiaozhi.message.dal.mysql.mapper.MessageMapper;
import com.xiaozhi.message.model.DailyUsage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "XIAOZHI_USAGE_TEST_URL", matches = ".+")
class UsageDatabaseTest {
    @Test
    void skipsDeletedForeignAndToolRowsAndDoesNotCountWebAsDevice() throws Exception {
        var source = new DriverManagerDataSource(System.getenv("XIAOZHI_USAGE_TEST_URL"),
                System.getenv("XIAOZHI_USAGE_TEST_USERNAME"), System.getenv("XIAOZHI_USAGE_TEST_PASSWORD"));
        var db = new JdbcTemplate(source);
        var factory = new SqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setMapperLocations(new ClassPathResource("mapper/message/MessageMapper.xml"));
        var mapper = new SqlSessionTemplate(factory.getObject()).getMapper(MessageMapper.class);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            db.update("""
                INSERT INTO sys_message (userId, deviceId, sessionId, source, sender, state, messageType,
                                         totalTokens, firstTokenMs, createTime) VALUES
                (42,'a','s','device','user','1','NORMAL',NULL,NULL,'2026-01-01'),
                (42,'a','s','device','assistant','1','NORMAL',10,100,'2026-01-01'),
                (42,'b','s','web','assistant','1','NORMAL',30,300,'2026-01-01'),
                (42,'c','s','device','assistant','0','NORMAL',40,400,'2026-01-01'),
                (42,'d','s','device','assistant','1','TOOL_CALL',50,500,'2026-01-01'),
                (43,'e','s','device','assistant','1','NORMAL',60,600,'2026-01-01'),
                (42,'f','s','device','assistant','1','NORMAL',70,700,'2026-01-02')
                """);
            LocalDate date = LocalDate.of(2026, 1, 1);
            assertThat(mapper.dailyUsage(42, date.atStartOfDay(), date.plusDays(1).atStartOfDay()))
                    .containsExactly(new DailyUsage(date, 3, 1, 40L, 200L));
        });
    }
}
