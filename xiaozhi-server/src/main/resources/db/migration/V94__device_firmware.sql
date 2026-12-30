CREATE TABLE sys_device_firmware (
    id BIGINT NOT NULL AUTO_INCREMENT,
    userId INT UNSIGNED NOT NULL,
    deviceId VARCHAR(255) NOT NULL,
    board VARCHAR(50) NOT NULL,
    version VARCHAR(50) NOT NULL,
    startsAt DATETIME NOT NULL,
    endsAt DATETIME NOT NULL,
    offeredAt DATETIME NULL,
    reportedAt DATETIME NULL,
    PRIMARY KEY (id),
    INDEX firmware_history (deviceId, userId, startsAt),
    CONSTRAINT firmware_device FOREIGN KEY (deviceId) REFERENCES sys_device (deviceId) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
