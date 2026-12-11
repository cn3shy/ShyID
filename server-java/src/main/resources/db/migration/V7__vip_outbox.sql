-- S4: VIP plans, subscriptions, and the transactional outbox (design 8.5 / 8.8).

CREATE TABLE vip_plans (
    id VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    level INT NOT NULL DEFAULT 1,
    description VARCHAR(512) NULL,
    duration_days INT NOT NULL DEFAULT 30,
    price_cents BIGINT NOT NULL DEFAULT 0,
    currency VARCHAR(8) NOT NULL DEFAULT 'CNY',
    benefits JSON NOT NULL,
    app_entitlements JSON NOT NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    sort INT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_plans_level CHECK (level >= 0),
    CONSTRAINT ck_plans_duration CHECK (duration_days > 0),
    CONSTRAINT ck_plans_price CHECK (price_cents >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE user_vip_subscriptions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id CHAR(36) NOT NULL,
    plan_id VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    source VARCHAR(16) NOT NULL,
    started_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    auto_renew TINYINT(1) NOT NULL DEFAULT 0,
    active_uniq TINYINT(1) GENERATED ALWAYS AS (IF(status = 'ACTIVE', 1, NULL)) STORED,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_vip_one_active (user_id, active_uniq),
    KEY idx_vip_status_expires (status, expires_at),
    KEY idx_vip_user (user_id),
    CONSTRAINT fk_vip_plan FOREIGN KEY (plan_id) REFERENCES vip_plans (id),
    CONSTRAINT fk_vip_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_vip_status CHECK (status IN ('ACTIVE', 'EXPIRED', 'CANCELLED')),
    CONSTRAINT ck_vip_source CHECK (source IN ('ADMIN', 'PAYMENT', 'GIFT', 'CARD'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Transactional outbox: business transactions append events here; the relay
-- marks them PUBLISHED. Consumers dedupe by event_id (design 8.8).
CREATE TABLE outbox_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    event_id CHAR(36) NOT NULL,
    aggregate_type VARCHAR(32) NOT NULL,
    aggregate_id VARCHAR(128) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload JSON NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    next_retry_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    published_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_outbox_event_id (event_id),
    KEY idx_outbox_status_retry (status, next_retry_at),
    KEY idx_outbox_aggregate (aggregate_type, aggregate_id),
    CONSTRAINT ck_outbox_status CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
