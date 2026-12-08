CREATE TABLE IF NOT EXISTS novel_trash_batch (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT UNSIGNED NOT NULL,
    root_type VARCHAR(16) NOT NULL,
    root_id BIGINT UNSIGNED NOT NULL,
    trashed_at DATETIME NOT NULL,
    INDEX idx_trash_user_time (user_id, trashed_at)
);
