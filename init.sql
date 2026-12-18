-- ShyID 数据库初始化（精简身份体系）
--
-- 只包含账号、角色、MFA、会话、OIDC、应用、应用成员和审计。
-- 全部使用 CREATE ... IF NOT EXISTS，可重复执行。
-- 本文件不包含 COMMIT，事务提交由客户端或应用负责。

CREATE DATABASE IF NOT EXISTS `shyid`
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'shyid'@'%' IDENTIFIED BY 'shyid';

GRANT ALL PRIVILEGES ON `shyid`.* TO 'shyid'@'%';

FLUSH PRIVILEGES;

USE `shyid`;

CREATE TABLE IF NOT EXISTS users (
    id CHAR(36) NOT NULL,
    username VARCHAR(32) NOT NULL,
    username_lower VARCHAR(32) GENERATED ALWAYS AS (LOWER(username)) STORED,
    display_name VARCHAR(32) NOT NULL,
    password_hash VARCHAR(255) NULL,
    must_change_password TINYINT(1) NOT NULL DEFAULT 0,
    email VARCHAR(255) NULL,
    email_verified TINYINT(1) NOT NULL DEFAULT 0,
    email_verified_at DATETIME(6) NULL,
    email_lower VARCHAR(255) GENERATED ALWAYS AS (LOWER(TRIM(email))) STORED,
    role VARCHAR(16) NOT NULL DEFAULT 'USER',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    avatar_data MEDIUMBLOB NULL,
    avatar_content_type VARCHAR(100) NULL,
    avatar_updated_at DATETIME(6) NULL,
    bio VARCHAR(280) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    last_login_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username_lower (username_lower),
    UNIQUE KEY uk_users_email_lower (email_lower),
    KEY idx_users_role (role),
    KEY idx_users_status (status),
    KEY idx_users_email (email),
    CONSTRAINT ck_users_role CHECK (role IN ('OWNER', 'ADMIN', 'DEVELOPER', 'USER')),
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

CREATE TABLE IF NOT EXISTS account_action_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id CHAR(36) NULL,
    purpose VARCHAR(32) NOT NULL,
    token_hash CHAR(64) NOT NULL,
    target_email VARCHAR(255) NULL,
    request_ip_hash CHAR(64) NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    consumed_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_account_tokens_hash (token_hash),
    KEY idx_account_tokens_user_purpose (user_id, purpose, created_at),
    KEY idx_account_tokens_expiry (expires_at),
    CONSTRAINT fk_account_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_account_tokens_purpose CHECK (purpose IN (
        'VERIFY_EMAIL', 'CHANGE_EMAIL', 'RESET_PASSWORD'
    ))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS user_credentials (
    credential_id VARBINARY(1024) NOT NULL,
    user_entity_user_id VARBINARY(64) NOT NULL,
    public_key BLOB NOT NULL,
    signature_count BIGINT NOT NULL,
    uv_initialized TINYINT(1) NOT NULL,
    backup_eligible TINYINT(1) NOT NULL DEFAULT 0,
    authenticator_transports VARCHAR(255) NULL,
    public_key_credential_type VARCHAR(32) NOT NULL DEFAULT 'public-key',
    backup_state TINYINT(1) NOT NULL DEFAULT 0,
    attestation_object BLOB NOT NULL,
    attestation_client_data_json BLOB NOT NULL,
    created DATETIME(6) NOT NULL,
    last_used DATETIME(6) NULL,
    label VARCHAR(255) NULL,
    PRIMARY KEY (credential_id),
    KEY idx_user_credentials_user (user_entity_user_id, created)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS user_entities (
    id VARBINARY(64) NOT NULL,
    name VARCHAR(255) NOT NULL,
    display_name VARCHAR(255) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_entities_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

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

CREATE TABLE IF NOT EXISTS settings (
    `key` VARCHAR(64) NOT NULL,
    `value` JSON NOT NULL,
    updated_by CHAR(36) NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (`key`)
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
    KEY idx_audit_created (created_at, id),
    KEY idx_audit_actor_created (actor_user_id, created_at),
    KEY idx_audit_action_created (action, created_at),
    KEY idx_audit_target (target_type, target_id),
    KEY idx_audit_target_created (target_type, target_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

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

CREATE TABLE IF NOT EXISTS apps (
    id VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(512) NULL,
    logo_url VARCHAR(512) NULL,
    homepage_url VARCHAR(512) NULL,
    owner_user_id CHAR(36) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    open_login TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_apps_owner (owner_user_id),
    KEY idx_apps_status (status),
    CONSTRAINT fk_apps_owner FOREIGN KEY (owner_user_id) REFERENCES users (id),
    CONSTRAINT ck_apps_status CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS app_clients (
    id BIGINT NOT NULL AUTO_INCREMENT,
    app_id VARCHAR(32) NOT NULL,
    client_id VARCHAR(100) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    device_flow_enabled TINYINT(1) NOT NULL DEFAULT 0,
    require_mfa TINYINT(1) NOT NULL DEFAULT 0,
    backchannel_logout_uri VARCHAR(512) NULL,
    audience VARCHAR(255) NULL,
    archived_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_clients_client_id (client_id),
    KEY idx_app_clients_app (app_id),
    CONSTRAINT fk_app_clients_app FOREIGN KEY (app_id) REFERENCES apps (id),
    CONSTRAINT ck_app_clients_kind CHECK (kind IN ('WEB', 'PUBLIC'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS app_client_secrets (
    id BIGINT NOT NULL AUTO_INCREMENT,
    client_id VARCHAR(100) NOT NULL,
    secret_hash VARCHAR(255) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NULL,
    retired_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY idx_client_secrets_client_status (client_id, status),
    KEY idx_client_secrets_expiry (expires_at),
    CONSTRAINT ck_client_secrets_status CHECK (status IN ('ACTIVE', 'GRACE', 'RETIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS app_memberships (
    id BIGINT NOT NULL AUTO_INCREMENT,
    app_id VARCHAR(32) NOT NULL,
    user_id CHAR(36) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    granted_by CHAR(36) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_memberships_app_user (app_id, user_id),
    KEY idx_memberships_user (user_id),
    CONSTRAINT fk_memberships_app FOREIGN KEY (app_id) REFERENCES apps (id),
    CONSTRAINT fk_memberships_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_memberships_status CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS app_join_requests (
    id BIGINT NOT NULL AUTO_INCREMENT,
    app_id VARCHAR(32) NOT NULL,
    user_id CHAR(36) NOT NULL,
    note VARCHAR(280) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    reviewed_by CHAR(36) NULL,
    reviewed_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_join_requests_app_user (app_id, user_id),
    KEY idx_join_requests_app_status_created (app_id, status, created_at),
    KEY idx_join_requests_user_status (user_id, status),
    CONSTRAINT fk_join_requests_app FOREIGN KEY (app_id) REFERENCES apps (id),
    CONSTRAINT fk_join_requests_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_join_requests_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id),
    CONSTRAINT ck_join_requests_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
