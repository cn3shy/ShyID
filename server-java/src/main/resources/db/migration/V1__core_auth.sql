-- S1 core account, audit, and infrastructure tables.
-- UTC is enforced by the JDBC connection (connectionTimeZone=UTC).

CREATE TABLE users (
    id CHAR(36) NOT NULL,
    username VARCHAR(32) NOT NULL,
    username_lower VARCHAR(32) GENERATED ALWAYS AS (LOWER(username)) STORED,
    display_name VARCHAR(32) NOT NULL,
    password_hash VARCHAR(255) NULL,
    must_change_password TINYINT(1) NOT NULL DEFAULT 0,
    email VARCHAR(255) NULL,
    email_verified TINYINT(1) NOT NULL DEFAULT 0,
    role VARCHAR(16) NOT NULL DEFAULT 'USER',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    avatar_url VARCHAR(512) NULL,
    bio VARCHAR(280) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    last_login_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username_lower (username_lower),
    KEY idx_users_role (role),
    KEY idx_users_status (status),
    KEY idx_users_email (email),
    CONSTRAINT ck_users_role CHECK (role IN ('OWNER', 'ADMIN', 'USER')),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'DISABLED', 'DELETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE invites (
    code_hash CHAR(64) NOT NULL,
    created_by CHAR(36) NOT NULL,
    max_uses INT NOT NULL DEFAULT 1,
    used_count INT NOT NULL DEFAULT 0,
    expires_at DATETIME(6) NULL,
    disabled TINYINT(1) NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (code_hash),
    KEY idx_invites_created_by (created_by),
    KEY idx_invites_expires_at (expires_at),
    CONSTRAINT fk_invites_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT ck_invites_max_uses CHECK (max_uses > 0),
    CONSTRAINT ck_invites_used_count CHECK (used_count >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE user_mfa (
    user_id CHAR(36) NOT NULL,
    secret_cipher TEXT NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 0,
    enabled_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_user_mfa_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mfa_recovery_codes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id CHAR(36) NOT NULL,
    code_hash VARCHAR(64) NOT NULL,
    used_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_mfa_recovery_user_code (user_id, code_hash),
    KEY idx_mfa_recovery_user_used (user_id, used_at),
    CONSTRAINT fk_mfa_recovery_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE settings (
    `key` VARCHAR(64) NOT NULL,
    `value` JSON NOT NULL,
    updated_by CHAR(36) NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (`key`),
    KEY idx_settings_updated_by (updated_by)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE audit_logs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    actor_user_id CHAR(36) NULL,
    action VARCHAR(64) NOT NULL,
    target_type VARCHAR(32) NULL,
    target_id VARCHAR(128) NULL,
    detail JSON NULL,
    ip_hash VARCHAR(64) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_audit_actor_created (actor_user_id, created_at),
    KEY idx_audit_action_created (action, created_at),
    KEY idx_audit_target (target_type, target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Operational fallback when Redis is unavailable. Not business fact data.
CREATE TABLE rate_limit_counters (
    id BIGINT NOT NULL AUTO_INCREMENT,
    counter_key VARCHAR(128) NOT NULL,
    window_start DATETIME(6) NOT NULL,
    counter INT NOT NULL DEFAULT 0,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rate_limit_key_window (counter_key, window_start),
    KEY idx_rate_limit_window (window_start),
    CONSTRAINT ck_rate_limit_counter CHECK (counter >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Shared request idempotency table for S5 (payment orders) and S7 (card batches).
CREATE TABLE idempotency_keys (
    scope VARCHAR(128) NOT NULL,
    idem_key VARCHAR(128) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    response_ref VARCHAR(128) NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NULL,
    PRIMARY KEY (scope, idem_key),
    KEY idx_idempotency_expires (expires_at),
    CONSTRAINT ck_idempotency_status CHECK (status IN ('PROCESSING', 'COMPLETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
