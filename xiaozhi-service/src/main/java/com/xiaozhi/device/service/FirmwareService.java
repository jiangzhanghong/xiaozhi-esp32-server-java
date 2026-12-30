package com.xiaozhi.device.service;

import com.xiaozhi.common.model.bo.DeviceBO;
import com.xiaozhi.common.model.req.FirmwareReq;
import com.xiaozhi.common.model.req.OtaReq;
import com.xiaozhi.utils.DateUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class FirmwareService {
    private final JdbcClient db;
    private final String baseUrl;

    public FirmwareService(JdbcTemplate jdbc, @Value("${xiaozhi.firmware.base-url:}") String baseUrl) {
        this.db = JdbcClient.create(jdbc);
        this.baseUrl = baseUrl.replaceFirst("/+$", "");
    }

    public record Release(long id, String board, String version, LocalDateTime startsAt,
                          LocalDateTime endsAt, LocalDateTime offeredAt, LocalDateTime reportedAt) {}

    private boolean trustedOrigin() {
        URI origin = URI.create(baseUrl);
        return "https".equals(origin.getScheme()) && origin.getHost() != null && origin.getUserInfo() == null
            && origin.getQuery() == null && origin.getFragment() == null;
    }

    @Transactional
    public void schedule(int user, FirmwareReq req) {
        if (!trustedOrigin()) {
            throw new IllegalArgumentException("请先配置可信 HTTPS 固件目录");
        }
        if (!req.endsAt().isAfter(DateUtils.now()) || !start(req, req.deviceIds().size() - 1).isBefore(req.endsAt())) {
            throw new IllegalArgumentException("升级窗口已结束或无法容纳最后一批设备");
        }
        // 按固定顺序锁定设备，同一设备的排期检查和写入必须串行。
        var owned = db.sql("""
            SELECT deviceId FROM sys_device WHERE userId = :owner AND BINARY type = :board
            AND deviceId IN (:ids) ORDER BY deviceId FOR UPDATE
            """)
            .param("owner", user).param("board", req.board()).param("ids", req.deviceIds())
            .query(String.class).list();
        if (owned.size() != req.deviceIds().size() || !owned.containsAll(req.deviceIds())
                || !owned.stream().allMatch(DeviceBO::isMacAddress)) {
            throw new IllegalArgumentException("设备重复、无权访问或板型不匹配");
        }
        for (int i = 0; i < req.deviceIds().size(); i++) {
            String id = req.deviceIds().get(i);
            LocalDateTime from = start(req, i);
            if (!db.sql("""
                SELECT id FROM sys_device_firmware WHERE deviceId = ? AND startsAt < ? AND endsAt > ?
                LIMIT 1 FOR UPDATE
                """).params(id, req.endsAt(), from).query(Long.class).list().isEmpty()) {
                throw new IllegalArgumentException("设备已有重叠的升级窗口");
            }
            db.sql("""
                INSERT INTO sys_device_firmware (userId, deviceId, board, version, startsAt, endsAt)
                VALUES (?, ?, ?, ?, ?, ?)
                """).params(user, id, req.board(), req.version(), from, req.endsAt()).update();
        }
    }

    static LocalDateTime start(FirmwareReq req, int index) {
        return req.startsAt().plusMinutes((long) (index / req.batchSize()) * req.intervalMinutes());
    }

    public List<Release> history(int user, String id) {
        return db.sql("""
            SELECT id, board, version, startsAt, endsAt, offeredAt, reportedAt FROM sys_device_firmware
            WHERE userId = ? AND deviceId = ? ORDER BY startsAt DESC LIMIT 100
            """).params(user, id).query(Release.class).list();
    }

    @Transactional
    public Map<String, String> offer(DeviceBO device, OtaReq req) {
        if (baseUrl.isBlank() || !trustedOrigin() || device.getUserId() == null || req.getType() == null || req.getVersion() == null) {
            return Map.of();
        }
        LocalDateTime now = DateUtils.now();
        // 重启后的首次上报可能已跨入下一个窗口，先独立确认最近下发的同版固件。
        db.sql("""
            UPDATE sys_device_firmware SET reportedAt = COALESCE(reportedAt, ?)
            WHERE userId = ? AND deviceId = ? AND BINARY board = ? AND BINARY version = ?
              AND offeredAt IS NOT NULL
            ORDER BY startsAt DESC LIMIT 1
            """).params(now, device.getUserId(), device.getDeviceId(), req.getType(), req.getVersion()).update();
        Release release = db.sql("""
            SELECT id, board, version, startsAt, endsAt, offeredAt, reportedAt FROM sys_device_firmware
            WHERE userId = ? AND deviceId = ? AND startsAt <= ? AND endsAt > ? LIMIT 1 FOR UPDATE
            """).params(device.getUserId(), device.getDeviceId(), now, now).query(Release.class).optional().orElse(null);
        if (release == null || release.reportedAt() != null || !release.board().equals(req.getType())) {
            return Map.of();
        }
        if (!eligible(release, req.getVersion(), now)) {
            return Map.of();
        }
        if (release.offeredAt() == null) {
            db.sql("UPDATE sys_device_firmware SET offeredAt = ? WHERE id = ?").params(now, release.id()).update();
        }
        return Map.of("version", release.version(), "url", baseUrl + "/" + release.board() + "/" + release.version() + ".bin");
    }

    static boolean eligible(Release release, String current, LocalDateTime now) {
        if (now.isBefore(release.startsAt()) || !now.isBefore(release.endsAt())
                || !current.matches("[0-9]{1,6}(\\.[0-9]{1,6}){2}")) {
            return false;
        }
        String[] installed = current.split("\\.");
        String[] target = release.version().split("\\.");
        for (int i = 0; i < target.length; i++) {
            int diff = Integer.parseInt(target[i]) - Integer.parseInt(installed[i]);
            if (diff != 0) {
                return diff > 0;
            }
        }
        return false;
    }
}
