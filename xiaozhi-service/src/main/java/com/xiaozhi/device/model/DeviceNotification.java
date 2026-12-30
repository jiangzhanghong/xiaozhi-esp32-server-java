package com.xiaozhi.device.model;

import java.time.LocalDateTime;

public record DeviceNotification(long id, String deviceId, int userId, String content,
                                 LocalDateTime dueAt, LocalDateTime wakeAt) {
}
