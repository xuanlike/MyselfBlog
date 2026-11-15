-- 个人博客数据库初始化脚本（MySQL 8.0）。
-- 先在数据库工具中选中新建的空数据库，再执行整个文件。
-- 此文件用于首次建库；已有数据库的结构升级应单独编写迁移脚本。
-- 合并原始建表与后续 ALTER，保留截图中的默认值、时间精度及外键删除规则。
-- 建表顺序：基础表 -> 文章表 -> 关联表、评论表。
-- 保持外键检查开启，让遗漏的父表或无效关联及时报错。
SET NAMES utf8mb4;

-- 1. 用户：账号和邮箱唯一，注册用户默认没有管理员权限。
CREATE TABLE `usermessage`
(
    `id`            bigint       NOT NULL AUTO_INCREMENT COMMENT '用户id',
    `access`        varchar(1)   NOT NULL DEFAULT '0' COMMENT '用户权限：0普通用户，1管理员',
    `name`          varchar(20)  NOT NULL COMMENT '姓名',
    `sex`           varchar(1)   NOT NULL COMMENT '性别',
    `year`          int          NOT NULL COMMENT '年龄',
    `account`       varchar(50)  DEFAULT NULL COMMENT '登录账号',
    `password_hash` varchar(255) DEFAULT NULL COMMENT '密码哈希',
    `sign_time`     datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '注册时间',
    `update_time`   datetime     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '上次修改时间',
    `email`         varchar(254) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_usermessage_account` (`account`),
    UNIQUE KEY `uk_usermessage_email` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';

-- 2. 分类：必须在引用分类的文章表之前创建。
CREATE TABLE `category`
(
    `id`   bigint      NOT NULL AUTO_INCREMENT COMMENT '分类id',
    `name` varchar(50) NOT NULL COMMENT '分类名称',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_category_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文章分类表';

-- 3. 标签。
CREATE TABLE `tag`
(
    `id`   bigint      NOT NULL AUTO_INCREMENT,
    `name` varchar(50) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tag_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文章标签表';

-- 4. 博客配置：业务代码固定读取 id=1 的记录。
CREATE TABLE `blog_config`
(
    `id`               bigint       NOT NULL AUTO_INCREMENT,
    `blog_name`        varchar(100) NOT NULL,
    `blog_description` varchar(500) NOT NULL,
    `about_me`         text         NOT NULL,
    `update_time`      datetime     NOT NULL,
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='博客配置表';

-- 5. 注册验证码：邮箱尚未注册，因此不关联已有用户。
-- nullTime、lastTime、failed 与 RegisterEmailCode 的 @TableField 映射保持一致。
CREATE TABLE `register_email_code`
(
    `id`        bigint       NOT NULL AUTO_INCREMENT,
    `email`     varchar(254) NOT NULL,
    `code_hash` varchar(100) NOT NULL,
    `nullTime`  datetime     NOT NULL COMMENT '验证码过期时间',
    `lastTime`  datetime     NOT NULL COMMENT '上次发送时间',
    `failed`    int          NOT NULL DEFAULT '0' COMMENT '验证失败次数',
    `used`      tinyint      NOT NULL DEFAULT '0' COMMENT '是否已使用：0否，1是',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_register_email` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='注册邮箱验证码表';

-- 6. 重置密码验证码：字段名与 ResetEmailCode 的驼峰映射保持一致。
CREATE TABLE `reset_email_code`
(
    `id`              bigint       NOT NULL AUTO_INCREMENT,
    `user_id`         bigint       NOT NULL,
    `email`           varchar(254) NOT NULL,
    `code_hash`       varchar(100) NOT NULL,
    `used`            tinyint      NOT NULL DEFAULT '0' COMMENT '是否已使用：0否，1是',
    `expires_at`      datetime(6)  NOT NULL COMMENT '验证码过期时间',
    `last_sent_at`    datetime(6)  NOT NULL COMMENT '上次发送时间',
    `failed_attempts` int          NOT NULL DEFAULT '0' COMMENT '验证失败次数',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_reset_email` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='重置密码邮箱验证码表';

-- 7. 文章：分类被引用时禁止直接删除，保证文章和回收站数据能够恢复。
CREATE TABLE `essay_message`
(
    `id`           bigint       NOT NULL AUTO_INCREMENT COMMENT '文章id',
    `title`        varchar(120) NOT NULL COMMENT '文章标题',
    `author`       varchar(50)  NOT NULL DEFAULT '王嘉丰' COMMENT '作者',
    `essay`        longtext     NOT NULL COMMENT '正文',
    `status`       tinyint      NOT NULL DEFAULT '0' COMMENT '文章状态：0草稿，1已发布，2回收站',
    `category_id`  bigint       DEFAULT NULL COMMENT '分类id',
    `cover_url`    varchar(500) DEFAULT NULL COMMENT '文章封面地址',
    `summary`      varchar(200) DEFAULT NULL COMMENT '文章摘要',
    `is_top`       tinyint      NOT NULL DEFAULT '0' COMMENT '是否置顶：0否，1是',
    `like_count`   bigint       NOT NULL DEFAULT '0' COMMENT '点赞数',
    `view_count`   bigint       NOT NULL DEFAULT '0' COMMENT '浏览量',
    `create_time`  datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '文章创建时间',
    `update_time`  datetime     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '文章修改时间',
    `publish_time` datetime     DEFAULT NULL COMMENT '发布时间',
    PRIMARY KEY (`id`),
    KEY `idx_essay_category_id` (`category_id`),
    CONSTRAINT `fk_essay_category`
        FOREIGN KEY (`category_id`) REFERENCES `category` (`id`) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='博客文章表';

-- 8. 文章标签关联：文章物理删除时级联清理关联，标签被引用时禁止删除。
CREATE TABLE `essay_tag`
(
    `id`       bigint NOT NULL AUTO_INCREMENT,
    `essay_id` bigint NOT NULL,
    `tag_id`   bigint NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_essay_tag` (`essay_id`, `tag_id`),
    KEY `idx_essay_tag_tag_id` (`tag_id`),
    CONSTRAINT `fk_essay_tag_essay`
        FOREIGN KEY (`essay_id`) REFERENCES `essay_message` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_essay_tag_tag`
        FOREIGN KEY (`tag_id`) REFERENCES `tag` (`id`) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文章标签关联表';

-- 9. 点赞：同一用户只能给同一篇文章点一次赞。
CREATE TABLE `essay_like`
(
    `id`       bigint NOT NULL AUTO_INCREMENT,
    `essay_id` bigint NOT NULL,
    `user_id`  bigint NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_essay_user` (`essay_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文章点赞表';

-- 10. 评论与回复：顶层评论 parent_id 为 NULL，回复指向已有父评论。
-- 彻底删除文章时，业务代码按“回复 -> 顶层评论 -> 点赞/标签关联 -> 文章”清理。
CREATE TABLE `comment_message`
(
    `id`          bigint        NOT NULL AUTO_INCREMENT COMMENT '评论id',
    `essay_id`    bigint        NOT NULL COMMENT '文章id',
    `user_id`     bigint        NOT NULL COMMENT '评论用户id',
    `parent_id`   bigint        DEFAULT NULL COMMENT '父评论id，顶层评论为NULL',
    `content`     varchar(1000) NOT NULL COMMENT '评论内容',
    `status`      tinyint       NOT NULL DEFAULT '0' COMMENT '评论状态：0待审核，1已通过，2已拒绝',
    `create_time` datetime      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '评论时间',
    PRIMARY KEY (`id`),
    KEY `idx_essay_status_id` (`essay_id`, `status`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文章评论表';

-- 初始配置：所有表创建完成后再插入必要数据。
-- 首个管理员可通过注册创建账号，再单独将该账号的 access 设置为 1。
INSERT INTO `blog_config` (`id`, `blog_name`, `blog_description`, `about_me`, `update_time`)
VALUES (1, '王的博客', '记录我的学习和生活', '你好，我是王，目前正在学习软件工程', NOW());
