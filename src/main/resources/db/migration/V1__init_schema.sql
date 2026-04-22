CREATE TABLE news_item (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    source VARCHAR(100) NOT NULL,
    title VARCHAR(500) NOT NULL,
    normalized_title VARCHAR(500) NOT NULL,
    normalized_title_hash VARCHAR(64) NOT NULL,
    url VARCHAR(1000) NOT NULL,
    normalized_url_hash VARCHAR(64) NOT NULL,
    content TEXT NULL,
    published_at TIMESTAMP NULL,
    category VARCHAR(100) NULL,
    status VARCHAR(40) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_news_item_normalized_url_hash ON news_item (normalized_url_hash);
CREATE INDEX idx_news_item_normalized_title_hash ON news_item (normalized_title_hash);
CREATE INDEX idx_news_item_published_at ON news_item (published_at);
CREATE INDEX idx_news_item_status ON news_item (status);

CREATE TABLE news_event (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    event_title VARCHAR(500) NOT NULL,
    event_summary TEXT NULL,
    category VARCHAR(100) NULL,
    tags TEXT NULL,
    importance_score INT NULL,
    source_count INT NOT NULL DEFAULT 1,
    published_at_min TIMESTAMP NULL,
    published_at_max TIMESTAMP NULL,
    push_status VARCHAR(40) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_news_event_published_at_max ON news_event (published_at_max);
CREATE INDEX idx_news_event_push_status ON news_event (push_status);

CREATE TABLE news_event_item (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    event_id BIGINT NOT NULL,
    news_item_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_news_event_item_event_id ON news_event_item (event_id);
CREATE INDEX idx_news_event_item_news_item_id ON news_event_item (news_item_id);

CREATE TABLE push_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    event_id BIGINT NOT NULL,
    push_channel VARCHAR(50) NOT NULL,
    push_content TEXT NULL,
    push_result TEXT NULL,
    pushed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_push_log_event_id ON push_log (event_id);
CREATE INDEX idx_push_log_channel ON push_log (push_channel);
