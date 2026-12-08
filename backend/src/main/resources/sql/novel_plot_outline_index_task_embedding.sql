-- 兼容已有任务表。旧任务的模型由部署者显式补录，后端无法从任务本身推断。
SET @outline_embedding_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'novel_plot_outline_index_task'
      AND COLUMN_NAME = 'embedding_provider'
), 'DO 0', 'ALTER TABLE novel_plot_outline_index_task ADD COLUMN embedding_provider VARCHAR(128) NULL');
PREPARE outline_embedding_stmt FROM @outline_embedding_ddl;
EXECUTE outline_embedding_stmt;
DEALLOCATE PREPARE outline_embedding_stmt;

SET @outline_embedding_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'novel_plot_outline_index_task'
      AND COLUMN_NAME = 'embedding_model'
), 'DO 0', 'ALTER TABLE novel_plot_outline_index_task ADD COLUMN embedding_model VARCHAR(255) NULL');
PREPARE outline_embedding_stmt FROM @outline_embedding_ddl;
EXECUTE outline_embedding_stmt;
DEALLOCATE PREPARE outline_embedding_stmt;
