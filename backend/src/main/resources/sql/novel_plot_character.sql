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

 Date: 28/10/2026 18:22:53
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for novel_plot_character
-- ----------------------------
CREATE TABLE IF NOT EXISTS `novel_plot_character`  (
  `id` bigint UNSIGNED NOT NULL AUTO_INCREMENT,
  `novel_id` bigint UNSIGNED NOT NULL,
  `name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `gender` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `age` varchar(50) NULL DEFAULT NULL,
  `role_type` tinyint UNSIGNED NOT NULL DEFAULT 0 COMMENT '0未分类，1主角，2配角，3其他',
  `identity` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `appearance` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `personality` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `background` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `extra` json NULL COMMENT '人物扩展设定',
  `sort_order` bigint UNSIGNED NOT NULL DEFAULT 0,
  `status` tinyint UNSIGNED NOT NULL DEFAULT 0 COMMENT '0正常，1回收站，2已删除',
  `revision` int UNSIGNED NOT NULL DEFAULT 0,
  `trashed_at` datetime NULL DEFAULT NULL,
  `trash_batch_id` bigint UNSIGNED NULL DEFAULT NULL,
  `create_at` datetime NOT NULL,
  `update_at` datetime NULL DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_character_novel_status_order` (`novel_id`, `status`, `sort_order`, `id`),
  INDEX `idx_character_trash_batch` (`trash_batch_id`),
  INDEX `fk_novel_id`(`novel_id` ASC) USING BTREE,
  CONSTRAINT `fk_novel_id` FOREIGN KEY (`novel_id`) REFERENCES `novel` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

SET FOREIGN_KEY_CHECKS = 1;
