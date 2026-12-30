CREATE TABLE sys_device_speaker (
    deviceId VARCHAR(255) NOT NULL,
    userId INT UNSIGNED NOT NULL,
    speakerName VARCHAR(32) NOT NULL,
    modelHash CHAR(64) NOT NULL,
    embedding BLOB NOT NULL,
    consentAt DATETIME NOT NULL,
    PRIMARY KEY (deviceId, userId, speakerName),
    CONSTRAINT fk_speaker_device FOREIGN KEY (deviceId) REFERENCES sys_device(deviceId) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
