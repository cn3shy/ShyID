-- S2: app memberships, per-app usage events, and usage rollups.

CREATE TABLE app_memberships (
    id BIGINT NOT NULL AUTO_INCREMENT,
    app_id VARCHAR(32) NOT NULL,
    user_id CHAR(36) NOT NULL,
    role VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    source VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    expires_at DATETIME(6) NULL,
    granted_by CHAR(36) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_memberships_app_user_source (app_id, user_id, source),
    KEY idx_memberships_user (user_id),
    KEY idx_memberships_source_expires (source, expires_at),
    CONSTRAINT fk_memberships_app FOREIGN KEY (app_id) REFERENCES apps (id),
    CONSTRAINT fk_memberships_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_memberships_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_memberships_source CHECK (source IN ('MANUAL', 'DEFAULT', 'VIP'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE app_usage_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    app_id VARCHAR(32) NOT NULL,
    user_id CHAR(36) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    quantity BIGINT NOT NULL DEFAULT 1,
    unit VARCHAR(16) NULL,
    metadata JSON NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_usage_app_idem (app_id, idempotency_key),
    KEY idx_usage_app_user_time (app_id, user_id, occurred_at),
    KEY idx_usage_app_type_time (app_id, event_type, occurred_at),
    CONSTRAINT fk_usage_app FOREIGN KEY (app_id) REFERENCES apps (id),
    CONSTRAINT fk_usage_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE app_usage_daily (
    app_id VARCHAR(32) NOT NULL,
    day DATE NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    user_id CHAR(36) NOT NULL,
    event_count BIGINT NOT NULL DEFAULT 0,
    sum_quantity BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (app_id, day, event_type, user_id),
    CONSTRAINT fk_usage_daily_app FOREIGN KEY (app_id) REFERENCES apps (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
