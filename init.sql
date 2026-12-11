-- ShyID 数据库初始化
--
-- 一次性准备数据库、应用账号和全部业务表。
-- 表结构由原 Flyway V1–V10 合并而来，全部使用 CREATE ... IF NOT EXISTS，
-- 可重复执行：已存在的库、用户、表会被跳过，不会影响已有数据。
--
-- 用法（本机 MySQL，root 有权限时）：
--   mysql -u root -p < init.sql
--
-- 然后启动 ShyID（在项目根目录）：
--   mvn -f server-java/pom.xml spring-boot:run -Dspring-boot.run.profiles=local
--
-- 生产环境请先修改下面的密码，或创建后执行：
--   ALTER USER 'shyid'@'%' IDENTIFIED BY '<strong-password>';
--
-- 以前由 Flyway 建过表的库可以直接重跑本文件；遗留的 flyway_schema_history
-- 表无副作用，可手动删除：
--   DROP TABLE IF EXISTS flyway_schema_history;
--
-- 本文件不包含 COMMIT，事务提交由客户端/应用负责。

CREATE DATABASE IF NOT EXISTS `shyid`
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'shyid'@'%' IDENTIFIED BY 'shyid';

GRANT ALL PRIVILEGES ON `shyid`.* TO 'shyid'@'%';

FLUSH PRIVILEGES;

USE `shyid`;

-- ============================================================
-- S1 core account, audit, and infrastructure tables.
-- UTC is enforced by the JDBC connection (connectionTimeZone=UTC).
-- ============================================================

CREATE TABLE IF NOT EXISTS users (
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

CREATE TABLE IF NOT EXISTS invites (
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

CREATE TABLE IF NOT EXISTS user_mfa (
    user_id CHAR(36) NOT NULL,
    secret_cipher TEXT NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 0,
    enabled_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_user_mfa_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS mfa_recovery_codes (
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

CREATE TABLE IF NOT EXISTS settings (
    `key` VARCHAR(64) NOT NULL,
    `value` JSON NOT NULL,
    updated_by CHAR(36) NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (`key`),
    KEY idx_settings_updated_by (updated_by)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS audit_logs (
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
CREATE TABLE IF NOT EXISTS rate_limit_counters (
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
CREATE TABLE IF NOT EXISTS idempotency_keys (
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

-- ============================================================
-- Spring Session JDBC schema, adapted for ShyID's 256-bit session id.
-- The custom SessionIdGenerator emits 43-char Base64URL (or 64-char hex),
-- so both PRIMARY_ID and SESSION_ID are wider than the stock CHAR(36).
-- spring.session.jdbc.initialize-schema=never; this script owns the schema.
-- Indexes are declared inline so the file stays re-runnable
-- (MySQL has no CREATE INDEX IF NOT EXISTS).
-- ============================================================

CREATE TABLE IF NOT EXISTS SPRING_SESSION (
    PRIMARY_ID VARCHAR(64) NOT NULL,
    SESSION_ID VARCHAR(64) NOT NULL,
    CREATION_TIME BIGINT NOT NULL,
    LAST_ACCESS_TIME BIGINT NOT NULL,
    MAX_INACTIVE_INTERVAL INT NOT NULL,
    EXPIRY_TIME BIGINT NOT NULL,
    PRINCIPAL_NAME VARCHAR(100) NULL,
    CONSTRAINT SPRING_SESSION_PK PRIMARY KEY (PRIMARY_ID),
    UNIQUE KEY SPRING_SESSION_IX1 (SESSION_ID),
    KEY SPRING_SESSION_IX2 (EXPIRY_TIME),
    KEY SPRING_SESSION_IX3 (PRINCIPAL_NAME)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS SPRING_SESSION_ATTRIBUTES (
    SESSION_PRIMARY_ID VARCHAR(64) NOT NULL,
    ATTRIBUTE_NAME VARCHAR(200) NOT NULL,
    ATTRIBUTE_BYTES BLOB NOT NULL,
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_PK PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME),
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_FK FOREIGN KEY (SESSION_PRIMARY_ID)
        REFERENCES SPRING_SESSION (PRIMARY_ID) ON DELETE CASCADE
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ============================================================
-- Spring Authorization Server JDBC schema (Security 7.1.3), MySQL dialect.
-- Adapted to datetime(6) + utf8mb4. Authorization values are stored as BLOB.
-- ============================================================

CREATE TABLE IF NOT EXISTS oauth2_registered_client (
    id VARCHAR(100) NOT NULL,
    client_id VARCHAR(100) NOT NULL,
    client_id_issued_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    client_secret VARCHAR(200) NULL,
    client_secret_expires_at DATETIME(6) NULL,
    client_name VARCHAR(200) NOT NULL,
    client_authentication_methods VARCHAR(1000) NOT NULL,
    authorization_grant_types VARCHAR(1000) NOT NULL,
    redirect_uris VARCHAR(1000) NULL,
    post_logout_redirect_uris VARCHAR(1000) NULL,
    scopes VARCHAR(1000) NOT NULL,
    client_settings VARCHAR(2000) NOT NULL,
    token_settings VARCHAR(2000) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_oauth2_client_client_id (client_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS oauth2_authorization (
    id VARCHAR(100) NOT NULL,
    registered_client_id VARCHAR(100) NOT NULL,
    principal_name VARCHAR(200) NOT NULL,
    authorization_grant_type VARCHAR(100) NOT NULL,
    authorized_scopes VARCHAR(1000) NULL,
    attributes BLOB NULL,
    state VARCHAR(500) NULL,
    authorization_code_value BLOB NULL,
    authorization_code_issued_at DATETIME(6) NULL,
    authorization_code_expires_at DATETIME(6) NULL,
    authorization_code_metadata BLOB NULL,
    access_token_value BLOB NULL,
    access_token_issued_at DATETIME(6) NULL,
    access_token_expires_at DATETIME(6) NULL,
    access_token_metadata BLOB NULL,
    access_token_type VARCHAR(100) NULL,
    access_token_scopes VARCHAR(1000) NULL,
    oidc_id_token_value BLOB NULL,
    oidc_id_token_issued_at DATETIME(6) NULL,
    oidc_id_token_expires_at DATETIME(6) NULL,
    oidc_id_token_metadata BLOB NULL,
    refresh_token_value BLOB NULL,
    refresh_token_issued_at DATETIME(6) NULL,
    refresh_token_expires_at DATETIME(6) NULL,
    refresh_token_metadata BLOB NULL,
    user_code_value BLOB NULL,
    user_code_issued_at DATETIME(6) NULL,
    user_code_expires_at DATETIME(6) NULL,
    user_code_metadata BLOB NULL,
    device_code_value BLOB NULL,
    device_code_issued_at DATETIME(6) NULL,
    device_code_expires_at DATETIME(6) NULL,
    device_code_metadata BLOB NULL,
    PRIMARY KEY (id),
    KEY idx_oauth2_auth_principal (principal_name),
    KEY idx_oauth2_auth_client (registered_client_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS oauth2_authorization_consent (
    registered_client_id VARCHAR(100) NOT NULL,
    principal_name VARCHAR(200) NOT NULL,
    authorities VARCHAR(1000) NOT NULL,
    PRIMARY KEY (registered_client_id, principal_name),
    KEY idx_oauth2_consent_principal (principal_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Self-built refresh-token family history. Used when SAS does not provide
-- reuse detection: a rotated token replayed cancels the whole family.
CREATE TABLE IF NOT EXISTS oauth2_refresh_token_history (
    token_hash CHAR(64) NOT NULL,
    family_id CHAR(36) NOT NULL,
    authorization_id VARCHAR(100) NOT NULL,
    client_id VARCHAR(100) NOT NULL,
    user_id CHAR(36) NOT NULL,
    issued_at DATETIME(6) NOT NULL,
    rotated_at DATETIME(6) NULL,
    status VARCHAR(16) NOT NULL,
    PRIMARY KEY (token_hash),
    KEY idx_refresh_family (family_id),
    KEY idx_refresh_authorization (authorization_id),
    KEY idx_refresh_user_issued (user_id, issued_at),
    CONSTRAINT ck_refresh_status CHECK (status IN ('ACTIVE', 'ROTATED', 'REVOKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ============================================================
-- Applications and OIDC client ownership. Protocol fields (redirect URIs,
-- scopes, grant types) stay in oauth2_registered_client; these tables add
-- the platform-level app identity and the client -> app mapping.
-- ============================================================

CREATE TABLE IF NOT EXISTS apps (
    id VARCHAR(32) NOT NULL,
    dock_no VARCHAR(16) NOT NULL,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(512) NULL,
    logo_url VARCHAR(512) NULL,
    homepage_url VARCHAR(512) NULL,
    type VARCHAR(16) NOT NULL DEFAULT 'THIRD_PARTY',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    settings JSON NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_apps_dock_no (dock_no),
    KEY idx_apps_status (status),
    KEY idx_apps_type (type),
    CONSTRAINT ck_apps_type CHECK (type IN ('FIRST_PARTY', 'THIRD_PARTY', 'SERVICE')),
    CONSTRAINT ck_apps_status CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS app_clients (
    id BIGINT NOT NULL AUTO_INCREMENT,
    app_id VARCHAR(32) NOT NULL,
    client_id VARCHAR(100) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_clients_client_id (client_id),
    KEY idx_app_clients_app (app_id),
    CONSTRAINT fk_app_clients_app FOREIGN KEY (app_id) REFERENCES apps (id),
    CONSTRAINT ck_app_clients_kind CHECK (kind IN ('WEB', 'PUBLIC', 'SERVICE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ============================================================
-- S2: app memberships, per-app usage events, and usage rollups.
-- ============================================================

CREATE TABLE IF NOT EXISTS app_memberships (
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

CREATE TABLE IF NOT EXISTS app_usage_events (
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

CREATE TABLE IF NOT EXISTS app_usage_daily (
    app_id VARCHAR(32) NOT NULL,
    day DATE NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    user_id CHAR(36) NOT NULL,
    event_count BIGINT NOT NULL DEFAULT 0,
    sum_quantity BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (app_id, day, event_type, user_id),
    CONSTRAINT fk_usage_daily_app FOREIGN KEY (app_id) REFERENCES apps (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ============================================================
-- S3: points ledger. Balance is a cached counter reconciled against the
-- immutable transaction history (design 8.4 / 6.1).
-- ============================================================

CREATE TABLE IF NOT EXISTS point_accounts (
    user_id CHAR(36) NOT NULL,
    balance BIGINT NOT NULL DEFAULT 0,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_point_account_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_point_balance_nonnegative CHECK (balance >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS point_transactions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id CHAR(36) NOT NULL,
    app_id VARCHAR(32) NULL,
    delta BIGINT NOT NULL,
    type VARCHAR(32) NOT NULL,
    source VARCHAR(32) NOT NULL,
    ref_type VARCHAR(32) NULL,
    ref_id VARCHAR(128) NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    idem_scope VARCHAR(32) GENERATED ALWAYS AS (IFNULL(app_id, '')) STORED,
    note VARCHAR(255) NULL,
    balance_after BIGINT NOT NULL,
    meta JSON NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_point_idem (idem_scope, idempotency_key),
    KEY idx_point_user_created (user_id, created_at),
    KEY idx_point_app_created (app_id, created_at),
    KEY idx_point_ref (ref_type, ref_id),
    CONSTRAINT fk_point_txn_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_point_delta CHECK (delta <> 0),
    CONSTRAINT ck_point_type CHECK (type IN ('EARN', 'SPEND', 'REFUND', 'ADJUST', 'EXPIRE')),
    CONSTRAINT ck_point_source CHECK (source IN
        ('SIGNUP', 'CHECKIN', 'ADMIN', 'APP', 'CARD', 'VIP_MULTIPLIER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ============================================================
-- S4: VIP plans, subscriptions, and the transactional outbox
-- (design 8.5 / 8.8).
-- ============================================================

CREATE TABLE IF NOT EXISTS vip_plans (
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

CREATE TABLE IF NOT EXISTS user_vip_subscriptions (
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
CREATE TABLE IF NOT EXISTS outbox_events (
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

-- ============================================================
-- S5: VIP purchase orders, refunds, and the full callback audit trail
-- (design 7.3 / 8.5). All callbacks land here unmodified.
-- ============================================================

CREATE TABLE IF NOT EXISTS payment_orders (
    id CHAR(36) NOT NULL,
    order_no VARCHAR(32) NOT NULL,
    user_id CHAR(36) NOT NULL,
    plan_id VARCHAR(32) NOT NULL,
    amount_cents BIGINT NOT NULL,
    currency VARCHAR(8) NOT NULL DEFAULT 'CNY',
    channel VARCHAR(16) NOT NULL,
    channel_trade_no VARCHAR(64) NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'CREATED',
    paid_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_orders_order_no (order_no),
    UNIQUE KEY uk_orders_channel_trade (channel, channel_trade_no),
    KEY idx_orders_user_created (user_id, created_at),
    KEY idx_orders_status_created (status, created_at),
    CONSTRAINT fk_orders_plan FOREIGN KEY (plan_id) REFERENCES vip_plans (id),
    CONSTRAINT fk_orders_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_orders_status CHECK (status IN
        ('CREATED', 'PAID', 'CLOSED', 'REFUNDING', 'PARTIALLY_REFUNDED', 'REFUNDED')),
    CONSTRAINT ck_orders_amount CHECK (amount_cents > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS payment_refunds (
    id CHAR(36) NOT NULL,
    order_id CHAR(36) NOT NULL,
    refund_no VARCHAR(32) NOT NULL,
    amount_cents BIGINT NOT NULL,
    channel_refund_no VARCHAR(64) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PROCESSING',
    reason VARCHAR(255) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_refunds_no (refund_no),
    UNIQUE KEY uk_refunds_channel_no (channel_refund_no),
    KEY idx_refunds_order (order_id),
    KEY idx_refunds_status (status),
    CONSTRAINT fk_refunds_order FOREIGN KEY (order_id) REFERENCES payment_orders (id),
    CONSTRAINT ck_refunds_status CHECK (status IN ('PROCESSING', 'SUCCESS', 'FAILED')),
    CONSTRAINT ck_refunds_amount CHECK (amount_cents > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS payment_callbacks (
    id BIGINT NOT NULL AUTO_INCREMENT,
    channel VARCHAR(16) NOT NULL,
    type VARCHAR(16) NOT NULL,
    channel_trade_no VARCHAR(64) NULL,
    payload JSON NULL,
    process_status VARCHAR(16) NOT NULL,
    error VARCHAR(512) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_callbacks_channel_trade (channel, channel_trade_no, created_at),
    CONSTRAINT ck_callbacks_status CHECK (process_status IN ('HANDLED', 'IGNORED', 'FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ============================================================
-- S6: inbound third-party identities and app webhooks
-- (design 8.1 / 8.3).
-- ============================================================

CREATE TABLE IF NOT EXISTS user_identities (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id CHAR(36) NOT NULL,
    provider VARCHAR(32) NOT NULL,
    provider_user_id VARCHAR(128) NOT NULL,
    union_id VARCHAR(128) NULL,
    display_name VARCHAR(64) NULL,
    avatar_url VARCHAR(512) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_identity_provider (provider, provider_user_id),
    KEY idx_identities_user (user_id),
    KEY idx_identities_union (union_id),
    CONSTRAINT fk_identities_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS app_webhooks (
    id BIGINT NOT NULL AUTO_INCREMENT,
    app_id VARCHAR(32) NOT NULL,
    url VARCHAR(512) NOT NULL,
    secret_cipher TEXT NOT NULL,
    events VARCHAR(255) NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_webhooks_app (app_id),
    CONSTRAINT fk_webhooks_app FOREIGN KEY (app_id) REFERENCES apps (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS webhook_deliveries (
    id BIGINT NOT NULL AUTO_INCREMENT,
    webhook_id BIGINT NOT NULL,
    event_id CHAR(36) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload JSON NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    next_retry_at DATETIME(6) NULL,
    last_error VARCHAR(512) NULL,
    response_status INT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_deliveries_webhook (webhook_id, created_at),
    KEY idx_deliveries_due (status, next_retry_at),
    KEY idx_deliveries_event (event_id),
    CONSTRAINT fk_deliveries_webhook FOREIGN KEY (webhook_id) REFERENCES app_webhooks (id),
    CONSTRAINT ck_deliveries_status CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'DEAD'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ============================================================
-- S7: card batches and cards (design 7.4 / 8.6). Only code_hash + prefix are
-- stored; plaintext exists solely in the creation response.
-- ============================================================

CREATE TABLE IF NOT EXISTS card_batches (
    id BIGINT NOT NULL AUTO_INCREMENT,
    batch_no VARCHAR(32) NOT NULL,
    type VARCHAR(16) NOT NULL,
    points_amount BIGINT NULL,
    plan_id VARCHAR(32) NULL,
    duration_days INT NULL,
    quantity INT NOT NULL,
    expires_at DATETIME(6) NULL,
    note VARCHAR(255) NULL,
    created_by CHAR(36) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_batches_no (batch_no),
    KEY idx_batches_created (created_at),
    CONSTRAINT fk_batches_plan FOREIGN KEY (plan_id) REFERENCES vip_plans (id),
    CONSTRAINT ck_batches_type CHECK (type IN ('POINTS', 'VIP')),
    CONSTRAINT ck_batches_quantity CHECK (quantity > 0 AND quantity <= 1000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS cards (
    id BIGINT NOT NULL AUTO_INCREMENT,
    batch_id BIGINT NOT NULL,
    code_hash CHAR(64) NOT NULL,
    code_prefix VARCHAR(16) NOT NULL,
    type VARCHAR(16) NOT NULL,
    points_amount BIGINT NULL,
    plan_id VARCHAR(32) NULL,
    duration_days INT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    expires_at DATETIME(6) NULL,
    redeemed_by CHAR(36) NULL,
    redeemed_at DATETIME(6) NULL,
    redeem_ref VARCHAR(128) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cards_code_hash (code_hash),
    KEY idx_cards_batch (batch_id),
    KEY idx_cards_status_expires (status, expires_at),
    KEY idx_cards_redeemed (redeemed_by, redeemed_at),
    CONSTRAINT fk_cards_batch FOREIGN KEY (batch_id) REFERENCES card_batches (id),
    CONSTRAINT fk_cards_plan FOREIGN KEY (plan_id) REFERENCES vip_plans (id),
    CONSTRAINT ck_cards_type CHECK (type IN ('POINTS', 'VIP')),
    CONSTRAINT ck_cards_status CHECK (status IN ('ACTIVE', 'REDEEMED', 'DISABLED', 'EXPIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
