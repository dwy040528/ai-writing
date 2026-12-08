SET @chapter_layout_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'novel_chapter' AND COLUMN_NAME = 'layout'
), 'DO 0', 'ALTER TABLE novel_chapter ADD COLUMN layout JSON NULL AFTER content');
PREPARE chapter_layout_stmt FROM @chapter_layout_ddl;
EXECUTE chapter_layout_stmt;
DEALLOCATE PREPARE chapter_layout_stmt;
