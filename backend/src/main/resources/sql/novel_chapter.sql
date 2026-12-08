/*
 Navicat Premium Dump SQL

 Source Server         : localhost_mysql
 Source Server Type    : MySQL
 Source Server Version : 80044 (8.0.44)
 Source Host           : localhost:3306
 Source Schema         : writing

 Target Server Type    : MySQL
 Target Server Version : 80044 (8.0.44)
 File Encoding         : 65001

 Date: 28/10/2026 18:22:38
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for novel_chapter
-- ----------------------------
CREATE TABLE IF NOT EXISTS `novel_chapter`  (
  `id` bigint UNSIGNED NOT NULL AUTO_INCREMENT,
  `novel_id` bigint UNSIGNED NULL DEFAULT NULL,
  `title` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '无章节名',
  `volume_id` bigint UNSIGNED NULL DEFAULT NULL,
  `word_count` int UNSIGNED NOT NULL DEFAULT 0,
  `content` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL,
  `layout` json NULL,
  `sort_order` bigint UNSIGNED NOT NULL DEFAULT 0,
  `status` tinyint UNSIGNED NOT NULL DEFAULT 0,
  `revision` int UNSIGNED NOT NULL COMMENT '当前修订号，用于并发控制',
  `trashed_at` datetime NULL DEFAULT NULL COMMENT '移入回收站的时间',
  `create_at` datetime NOT NULL,
  `update_at` datetime NULL DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP,
  `trash_batch_id` bigint UNSIGNED NULL DEFAULT NULL,
  INDEX `idx_trash_batch` (`trash_batch_id`),
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `fk_novel_chapter_novel`(`novel_id` ASC) USING BTREE,
  INDEX `fk_novel_chapter_volume`(`volume_id` ASC) USING BTREE,
  CONSTRAINT `fk_novel_chapter_novel` FOREIGN KEY (`novel_id`) REFERENCES `novel` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_novel_chapter_volume` FOREIGN KEY (`volume_id`) REFERENCES `novel_volume` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

SET FOREIGN_KEY_CHECKS = 1;
