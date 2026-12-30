package com.xiaozhi.device.service;

import com.xiaozhi.utils.DateUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SpeakerProfileStore {
    private final JdbcTemplate jdbc;

    public SpeakerProfileStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Profile(String name, byte[] embedding) {}

    public boolean save(int userId, String deviceId, String name, String modelHash, byte[] embedding) {
        return jdbc.update("""
            INSERT INTO sys_device_speaker (deviceId, userId, speakerName, modelHash, embedding, consentAt)
            SELECT deviceId, userId, ?, ?, ?, ? FROM sys_device WHERE userId = ? AND deviceId = ?
            ON DUPLICATE KEY UPDATE modelHash = ?, embedding = ?, consentAt = ?
            """, name, modelHash, embedding, DateUtils.now(), userId, deviceId, modelHash, embedding, DateUtils.now()) > 0;
    }

    public List<Profile> profiles(int userId, String deviceId, String modelHash) {
        return jdbc.query("""
            SELECT s.speakerName, s.embedding FROM sys_device_speaker s JOIN sys_device d
            ON s.deviceId = d.deviceId AND s.userId = d.userId
            WHERE s.userId = ? AND s.deviceId = ? AND s.modelHash = ?
            """, (rs, row) -> new Profile(rs.getString(1), rs.getBytes(2)), userId, deviceId, modelHash);
    }

    public List<String> names(int userId, String deviceId) {
        return jdbc.queryForList("""
            SELECT speakerName FROM sys_device_speaker WHERE userId = ? AND deviceId = ? ORDER BY speakerName
            """, String.class, userId, deviceId);
    }

    public boolean delete(int userId, String deviceId, String name) {
        return jdbc.update("""
            DELETE FROM sys_device_speaker WHERE userId = ? AND deviceId = ? AND speakerName = ?
            """, userId, deviceId, name) == 1;
    }
}
