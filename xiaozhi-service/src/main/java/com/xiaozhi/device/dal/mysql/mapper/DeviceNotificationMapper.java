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
        WHERE deviceId = #{deviceId} AND userId = #{userId} AND dueAt >= #{since}
        ORDER BY dueAt, id LIMIT 100
        """)
    List<DeviceNotification> pending(String deviceId, int userId, LocalDateTime since);

    @Select("""
        SELECT id, deviceId, userId, content, dueAt, wakeAt FROM sys_device_notification
        WHERE dueAt BETWEEN #{since} AND #{now} AND id > #{cursor}
        ORDER BY id LIMIT 100
        """)
    List<DeviceNotification> due(long cursor, LocalDateTime since, LocalDateTime now);

    @Delete("""
        DELETE n FROM sys_device_notification n JOIN sys_device d
          ON d.deviceId = n.deviceId AND d.userId = n.userId
        WHERE n.id = #{id} AND n.userId = #{userId} AND n.deviceId = #{deviceId}
        """)
    int remove(long id, String deviceId, int userId);

    @Update("""
        UPDATE sys_device_notification n JOIN sys_device d
          ON d.deviceId = n.deviceId AND d.userId = n.userId
        SET n.wakeAt = #{now} WHERE n.id = #{id} AND n.wakeAt IS NULL
        """)
    int claimWake(long id, LocalDateTime now);

    @Delete("DELETE FROM sys_device_notification WHERE dueAt < #{since} LIMIT 1000")
    int expire(LocalDateTime since);
}
