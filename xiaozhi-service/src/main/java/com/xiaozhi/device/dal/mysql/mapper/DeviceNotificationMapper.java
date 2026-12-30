package com.xiaozhi.device.dal.mysql.mapper;

import com.xiaozhi.device.model.DeviceNotification;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface DeviceNotificationMapper {
    @Insert("""
        INSERT INTO sys_device_notification (deviceId, userId, content, dueAt)
        SELECT deviceId, userId, #{content}, #{dueAt} FROM sys_device
        WHERE deviceId = #{deviceId} AND userId = #{userId} AND roleId IS NOT NULL
        """)
    int enqueue(String deviceId, int userId, String content, LocalDateTime dueAt);

    @Select("""
        SELECT id, deviceId, userId, content, dueAt, wakeAt FROM sys_device_notification
        WHERE deviceId = #{deviceId} AND userId = #{userId} AND dueAt >= #{since} AND attempts < 3 AND claimId IS NULL
        ORDER BY dueAt, id LIMIT 100
        """)
    List<DeviceNotification> pending(String deviceId, int userId, LocalDateTime since);

    @Select("""
        SELECT id, deviceId, userId, content, dueAt, wakeAt FROM sys_device_notification
        WHERE dueAt BETWEEN #{since} AND #{now} AND id > #{cursor}
        AND attempts < 3 AND (retryAt IS NULL OR retryAt <= #{now})
        ORDER BY id LIMIT 100
        """)
    List<DeviceNotification> due(long cursor, LocalDateTime since, LocalDateTime now);

    @Delete("""
        DELETE n FROM sys_device_notification n JOIN sys_device d
          ON d.deviceId = n.deviceId AND d.userId = n.userId
        WHERE n.id = #{id} AND n.userId = #{userId} AND n.deviceId = #{deviceId}
          AND (n.claimId IS NULL OR n.retryAt <= #{now})
        """)
    int remove(long id, String deviceId, int userId, LocalDateTime now);

    @Update("""
        UPDATE sys_device_notification n JOIN sys_device d
          ON d.deviceId = n.deviceId AND d.userId = n.userId
        SET n.claimId = #{claimId}, n.retryAt = #{until}, n.attempts = n.attempts + 1
        WHERE n.id = #{id} AND n.attempts < 3 AND d.roleId IS NOT NULL
          AND (n.retryAt IS NULL OR n.retryAt <= #{now})
        """)
    int claim(long id, String claimId, LocalDateTime now, LocalDateTime until);

    @Delete("DELETE FROM sys_device_notification WHERE id = #{id} AND claimId = #{claimId}")
    int complete(long id, String claimId);

    @Update("""
        UPDATE sys_device_notification SET claimId = NULL, retryAt = #{retryAt}
        WHERE id = #{id} AND claimId = #{claimId}
        """)
    int retry(long id, String claimId, LocalDateTime retryAt);

    @Update("""
        UPDATE sys_device_notification n JOIN sys_device d
          ON d.deviceId = n.deviceId AND d.userId = n.userId
        SET n.wakeRetryAt = #{until} WHERE n.id = #{id} AND n.wakeAt IS NULL
          AND (n.wakeRetryAt IS NULL OR n.wakeRetryAt <= #{now})
        """)
    int claimWake(long id, LocalDateTime now, LocalDateTime until);

    @Update("UPDATE sys_device_notification SET wakeAt = #{now} WHERE id = #{id} AND wakeAt IS NULL")
    int confirmWake(long id, LocalDateTime now);

    @Delete("DELETE FROM sys_device_notification WHERE dueAt < #{since} AND (claimId IS NULL OR retryAt <= #{now}) LIMIT 1000")
    int expire(LocalDateTime since, LocalDateTime now);
}
