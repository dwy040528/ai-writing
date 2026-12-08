-- 旧结构的 DDL 在一次 ALTER 中完成。初始化新库或再次启动时跳过。
SET @character_upgrade_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'novel_plot_character'
      AND COLUMN_NAME = 'role_type'
), 'DO 0', 'ALTER TABLE novel_plot_character
    MODIFY COLUMN name VARCHAR(100) NOT NULL,
    MODIFY COLUMN gender VARCHAR(20) NULL DEFAULT NULL,
    MODIFY COLUMN age VARCHAR(50) NULL DEFAULT NULL,
    MODIFY COLUMN appearance TEXT NULL,
    MODIFY COLUMN personality TEXT NULL,
    MODIFY COLUMN background TEXT NULL,
    ADD COLUMN role_type TINYINT UNSIGNED NOT NULL DEFAULT 0 AFTER age,
    ADD COLUMN sort_order BIGINT UNSIGNED NOT NULL DEFAULT 0 AFTER extra,
    ADD COLUMN revision INT UNSIGNED NOT NULL DEFAULT 0 AFTER status,
    ADD COLUMN trashed_at DATETIME NULL AFTER revision,
    RENAME COLUMN create_time TO create_at,
    RENAME COLUMN update_time TO update_at,
    ADD INDEX idx_character_novel_status_order (novel_id, status, sort_order, id),
    ADD INDEX idx_character_trash_batch (trash_batch_id)');
PREPARE character_upgrade_stmt FROM @character_upgrade_ddl;
EXECUTE character_upgrade_stmt;
DEALLOCATE PREPARE character_upgrade_stmt;

UPDATE novel_plot_character c
JOIN novel_trash_batch b ON b.id = c.trash_batch_id
SET c.trashed_at = b.trashed_at, c.update_at = c.update_at
WHERE c.status = 1 AND c.trashed_at IS NULL;
