package com.xiaozhi.device.service;

import com.xiaozhi.common.model.bo.DeviceBO;
import com.xiaozhi.common.model.req.FirmwareReq;
import com.xiaozhi.common.model.req.OtaReq;
import com.xiaozhi.utils.DateUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfEnvironmentVariable(named = "XIAOZHI_FIRMWARE_TEST_URL", matches = ".+")
class FirmwareDatabaseTest {

    @Test
    void schedulesOwnedDevicesAndRecordsFirstOfferAndVersionReport() {
        var source = new DriverManagerDataSource(System.getenv("XIAOZHI_FIRMWARE_TEST_URL"),
            System.getenv("XIAOZHI_FIRMWARE_TEST_USERNAME"), System.getenv("XIAOZHI_FIRMWARE_TEST_PASSWORD"));
        var db = new JdbcTemplate(source);
        var service = new FirmwareService(db, "https://fw.example.org");
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            String one = "02:22:33:44:55:66";
            String two = "02:22:33:44:55:67";
            for (String id : List.of(one, two)) {
                db.update("INSERT INTO sys_device (deviceId, deviceName, type, userId) VALUES (?, 'ota-test', 'test', 42)", id);
            }
            var now = DateUtils.now().withNano(0);
            var plan = new FirmwareReq(List.of(one, two), "test", "2.0.0", now.minusMinutes(1), now.plusHours(1), 1, 10);
            assertThatThrownBy(() -> service.schedule(7, plan)).isInstanceOf(IllegalArgumentException.class);
            service.schedule(42, plan);
            assertThatThrownBy(() -> service.schedule(42, plan)).hasMessageContaining("重叠");
            DeviceBO device = new DeviceBO();
            device.setDeviceId(two);
            device.setUserId(42);
            OtaReq report = new OtaReq();
            report.setType("test");
            report.setVersion("1.0.0");
            assertThat(service.offer(device, report)).isEmpty();
            device.setDeviceId(one);
            report.setType("other");
            assertThat(service.offer(device, report)).isEmpty();
            report.setType("test");
            assertThat(service.offer(device, report)).containsEntry("url", "https://fw.example.org/test/2.0.0.bin");
            assertThat(service.history(7, one)).isEmpty();
            var sent = service.history(42, one).getFirst();
            assertThat(sent.offeredAt()).isNotNull();
            assertThat(sent.reportedAt()).isNull();
            db.update("UPDATE sys_device_firmware SET endsAt = ? WHERE id = ?", now, sent.id());
            service.schedule(42, new FirmwareReq(List.of(one), "test", "3.0.0", now, now.plusHours(1), 1, 10));
            report.setVersion("2.0.0");
            assertThat(service.offer(device, report)).containsEntry("version", "3.0.0");
            var history = service.history(42, one);
            assertThat(history.getLast().reportedAt()).isNotNull();
            assertThat(history.getFirst().reportedAt()).isNull();
            report.setVersion("3.0.0");
            assertThat(service.offer(device, report)).isEmpty();
            assertThat(service.history(42, one).getFirst().reportedAt()).isNotNull();
        });
    }
}
