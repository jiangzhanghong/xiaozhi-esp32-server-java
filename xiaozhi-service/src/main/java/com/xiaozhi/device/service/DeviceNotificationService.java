package com.xiaozhi.device.service;

import com.xiaozhi.communication.auth.DeviceAuthService;
import com.xiaozhi.device.dal.mysql.mapper.DeviceNotificationMapper;
import com.xiaozhi.device.model.DeviceNotification;
import com.xiaozhi.utils.DateUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DeviceNotificationService {
    private final DeviceNotificationMapper mapper;
    private final DeviceAuthService auth;

    public boolean enqueue(String deviceId, int userId, String text, LocalDateTime dueAt) {
        if (!auth.requiresDeviceToken(deviceId)) {
            throw new IllegalArgumentException("主动播报需要实体设备令牌鉴权，请为两个服务配置相同密钥并移除该设备的免校验白名单");
        }
        if (text == null || text.isBlank() || text.length() > 300) {
            return false;
        }
        LocalDateTime now = DateUtils.now();
        if (dueAt != null && !dueAt.isAfter(now)) {
            return false;
        }
        return mapper.enqueue(deviceId, userId, text.strip(), dueAt == null ? now.withNano(0) : dueAt) == 1;
    }

    public List<DeviceNotification> pending(String deviceId, int userId) {
        return mapper.pending(deviceId, userId, DateUtils.now().minusMinutes(5));
    }

    public List<DeviceNotification> due(long cursor) {
        LocalDateTime now = DateUtils.now();
        return mapper.due(cursor, now.minusMinutes(5), now);
    }

    /** 删除成功才能播报，取消和多节点抢占共用同一个原子条件。 */
    public boolean remove(long id, String deviceId, int userId) {
        return mapper.remove(id, deviceId, userId) == 1;
    }

    public boolean claimWake(long id) {
        return mapper.claimWake(id, DateUtils.now()) == 1;
    }

    public void expire() {
        mapper.expire(DateUtils.now().minusMinutes(5));
    }
}
