CREATE TABLE android_reminder_devices (
    key_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    user_id CHAR(36) NOT NULL,
    zone_id VARCHAR(80) NOT NULL,
    fcm_token VARCHAR(1024) CHARACTER SET ascii COLLATE ascii_bin NULL,
    last_sent DATE NULL,
    retry_after BIGINT NOT NULL DEFAULT 0,
    last_sync TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_android_reminder_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    UNIQUE KEY uq_android_fcm_token (fcm_token),
    INDEX ix_android_user (user_id),
    INDEX ix_android_retry (retry_after, last_sync)
) ENGINE=InnoDB;
