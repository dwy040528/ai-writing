CREATE TABLE IF NOT EXISTS novel_plot_outline_index_task (
    outline_id BIGINT NOT NULL PRIMARY KEY,
    novel_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    outline_version INT UNSIGNED NOT NULL,
    attempt_count INT UNSIGNED NOT NULL DEFAULT 0,
    available_at DATETIME(3) NOT NULL,
    claim_token VARCHAR(36) NULL,
    embedding_provider VARCHAR(128) NULL,
    embedding_model VARCHAR(255) NULL,
    INDEX idx_outline_index_task_available (available_at, outline_id)
) ENGINE = InnoDB;
