package com.xiaozhi.device.service;

import com.xiaozhi.common.model.bo.DeviceBO;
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
        if (!auth.hasDeviceKey(deviceId)) {
            throw new IllegalArgumentException("主动播报需要为设备配置独立密钥并启用令牌鉴权");
        }
        if (text == null || text.isBlank() || text.length() > 300) {
            return false;
        }
        LocalDateTime now = DateUtils.now();
        if (dueAt != null && !dueAt.isAfter(now)) {
            return false;
        }
        return mapper.enqueue(DeviceBO.normalizeMac(deviceId), userId, text.strip(), dueAt == null ? now.withNano(0) : dueAt) == 1;
    }

    public List<DeviceNotification> pending(String deviceId, int userId) {
        return mapper.pending(DeviceBO.normalizeMac(deviceId), userId, DateUtils.now().minusMinutes(5));
    }

    public List<DeviceNotification> due(long cursor) {
        LocalDateTime now = DateUtils.now();
        return mapper.due(cursor, now.minusMinutes(5), now);
    }

    /** 已有实例正在播报时不能再取消。 */
    public boolean remove(long id, String deviceId, int userId) {
        return mapper.remove(id, DeviceBO.normalizeMac(deviceId), userId, DateUtils.now()) == 1;
    }

    // 进程崩溃时租约到期可重领，旧实例迟到的回调不能修改新实例的任务。
    public boolean claim(long id, String claimId) {
        LocalDateTime now = DateUtils.now();
        return mapper.claim(id, claimId, now, now.plusMinutes(2)) == 1;
    }

    public void complete(long id, String claimId) {
        mapper.complete(id, claimId);
    }

    public void retry(long id, String claimId) {
        mapper.retry(id, claimId, DateUtils.now().plusSeconds(5));
    }

    // 未收到 PUBACK（包括同步异常、断线和进程退出）时，30 秒后允许重发同一编号。
    public boolean claimWake(long id) {
        LocalDateTime now = DateUtils.now();
        return mapper.claimWake(id, now, now.plusSeconds(30)) == 1;
    }

    public void confirmWake(long id) {
        mapper.confirmWake(id, DateUtils.now());
    }

    public void expire() {
        LocalDateTime now = DateUtils.now();
        mapper.expire(now.minusMinutes(5), now);
    }
}
