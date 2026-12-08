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

 Date: 30/10/2026 16:27:07
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for novel_ai_message
-- ----------------------------
CREATE TABLE IF NOT EXISTS `novel_ai_message`  (
  `id` bigint UNSIGNED NOT NULL AUTO_INCREMENT,
  `conversation_id` bigint UNSIGNED NOT NULL,
  `role` tinyint UNSIGNED NOT NULL COMMENT 'role/assistant',
  `content` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '消息正文',
  `parent_message_id` bigint UNSIGNED NULL DEFAULT NULL,
  `status` tinyint UNSIGNED NOT NULL COMMENT 'generating/completed/failed',
  `context_request` json NULL COMMENT '用户指定的上下文范围',
  `model_name` varchar(60) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT NULL,
  `create_at` datetime NOT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_conversation_parent`(`conversation_id` ASC, `parent_message_id` ASC) USING BTREE,
  INDEX `idex_conversation_created`(`id` ASC, `conversation_id` ASC, `create_at` ASC) USING BTREE,
  CONSTRAINT `fk_message_conversation` FOREIGN KEY (`conversation_id`) REFERENCES `novel_ai_conversation` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = Dynamic;

SET FOREIGN_KEY_CHECKS = 1;
