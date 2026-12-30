package com.xiaozhi.device.service;

import com.xiaozhi.device.dal.mysql.mapper.DeviceNotificationMapper;
import com.xiaozhi.utils.DateUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "XIAOZHI_NOTIFICATION_TEST_URL", matches = ".+")
class DeviceNotificationDatabaseTest {
    @Test
    void claimsExpireAndStaleCallbacksCannotRemoveNewClaims() throws Exception {
        var source = new DriverManagerDataSource(System.getenv("XIAOZHI_NOTIFICATION_TEST_URL"),
                System.getenv("XIAOZHI_NOTIFICATION_TEST_USERNAME"), System.getenv("XIAOZHI_NOTIFICATION_TEST_PASSWORD"));
        var db = new JdbcTemplate(source);
        var factory = new SqlSessionFactoryBean();
        factory.setDataSource(source);
        var sessions = factory.getObject();
        sessions.getConfiguration().addMapper(DeviceNotificationMapper.class);
        var mapper = new SqlSessionTemplate(sessions).getMapper(DeviceNotificationMapper.class);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            String mac = "02:22:33:44:55:ab";
            db.update("INSERT INTO sys_device (deviceId, deviceName, userId, roleId) VALUES (?, 'notice', 42, 1)", mac);
            var now = DateUtils.now().withNano(0);
            assertThat(mapper.enqueue(mac, 42, "提醒", now)).isOne();
            long id = mapper.pending(mac, 42, now).getFirst().id();
            assertThat(mapper.claimWake(id, now, now.plusSeconds(30))).isOne();
            assertThat(mapper.claimWake(id, now, now.plusSeconds(30))).isZero();
            assertThat(mapper.claimWake(id, now.plusSeconds(30), now.plusMinutes(1))).isOne();
            assertThat(mapper.confirmWake(id, now.plusSeconds(31))).isOne();
            assertThat(mapper.claimWake(id, now.plusMinutes(1), now.plusMinutes(2))).isZero();

            assertThat(mapper.claim(id, "a", now, now.plusMinutes(2))).isOne();
            assertThat(mapper.claim(id, "b", now, now.plusMinutes(2))).isZero();
            assertThat(mapper.remove(id, mac, 42, now)).isZero();
            assertThat(mapper.due(0, now, now)).noneMatch(n -> n.id() == id);
            assertThat(mapper.claim(id, "b", now.plusMinutes(2), now.plusMinutes(4))).isOne();
            assertThat(mapper.complete(id, "a")).isZero();
            assertThat(mapper.retry(id, "b", now.plusMinutes(3))).isOne();
            assertThat(mapper.due(0, now, now.plusMinutes(3))).anyMatch(n -> n.id() == id);
            assertThat(mapper.claim(id, "c", now.plusMinutes(3), now.plusMinutes(5))).isOne();
            assertThat(mapper.claim(id, "d", now.plusMinutes(5), now.plusMinutes(7))).isZero();
            assertThat(mapper.complete(id, "c")).isOne();
        });
    }
}
