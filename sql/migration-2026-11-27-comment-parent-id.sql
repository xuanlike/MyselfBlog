-- 迁移：为已有的评论表补充 parent_id（评论回复使用）
-- 适用：在 2026-11-27 之前用旧版脚本建库的环境。
-- 全新环境不需要执行本文件，init-blog-config.sql 的建表语句已包含该列。
--
-- 说明：MySQL 8 不支持 ADD COLUMN IF NOT EXISTS，重复执行会报
-- Duplicate column name 'parent_id'，请只执行一次。

ALTER TABLE comment_message
    ADD COLUMN parent_id BIGINT DEFAULT NULL
    COMMENT '父评论id，顶层评论为NULL' AFTER user_id;
