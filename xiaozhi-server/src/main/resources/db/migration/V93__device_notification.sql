CREATE TABLE sys_device_notification (
    id BIGINT NOT NULL AUTO_INCREMENT,
    deviceId VARCHAR(255) NOT NULL,
    userId INT UNSIGNED NOT NULL,
    content VARCHAR(300) NOT NULL,
    dueAt DATETIME NOT NULL,
    wakeAt DATETIME NULL,
    PRIMARY KEY (id),
    KEY idx_device_due (deviceId, userId, dueAt),
    KEY idx_due (dueAt),
    CONSTRAINT fk_notification_device FOREIGN KEY (deviceId) REFERENCES sys_device(deviceId) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
