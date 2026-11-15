CREATE TABLE IF NOT EXISTS category (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(50) NOT NULL UNIQUE
);

CREATE TABLE IF NOT EXISTS tag (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(50) NOT NULL UNIQUE
);

CREATE TABLE IF NOT EXISTS usermessage (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(50),
    sex VARCHAR(20),
    access VARCHAR(1) DEFAULT '0',
    account VARCHAR(50) UNIQUE,
    password_hash VARCHAR(100),
    year INT DEFAULT 0,
    sign_time TIMESTAMP,
    update_time TIMESTAMP,
    email VARCHAR(254) UNIQUE
);

CREATE TABLE IF NOT EXISTS essay_message (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(120),
    essay TEXT,
    author VARCHAR(50),
    status INT DEFAULT 0,
    create_time TIMESTAMP,
    update_time TIMESTAMP,
    publish_time TIMESTAMP,
    category_id BIGINT,
    cover_url VARCHAR(500),
    summary VARCHAR(200),
    is_top INT DEFAULT 0,
    view_count BIGINT DEFAULT 0 NOT NULL,
    like_count BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT fk_essay_category FOREIGN KEY (category_id) REFERENCES category(id)
);

CREATE TABLE IF NOT EXISTS essay_tag (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    essay_id BIGINT NOT NULL REFERENCES essay_message(id),
    tag_id BIGINT NOT NULL REFERENCES tag(id),
    CONSTRAINT uk_essay_tag UNIQUE (essay_id, tag_id)
);

CREATE TABLE IF NOT EXISTS essay_like (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    essay_id BIGINT NOT NULL REFERENCES essay_message(id),
    user_id BIGINT NOT NULL REFERENCES usermessage(id),
    CONSTRAINT uk_essay_like UNIQUE (essay_id, user_id)
);

CREATE TABLE IF NOT EXISTS comment_message (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    essay_id BIGINT NOT NULL REFERENCES essay_message(id),
    user_id BIGINT NOT NULL REFERENCES usermessage(id),
    status INT DEFAULT 0,
    content VARCHAR(1000),
    create_time TIMESTAMP,
    parent_id BIGINT REFERENCES comment_message(id)
);
