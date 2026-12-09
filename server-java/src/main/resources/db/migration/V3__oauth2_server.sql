-- Spring Authorization Server JDBC schema (Security 7.1.3), MySQL dialect.
-- Source: spring-security-oauth2-authorization-server-7.1.3.jar, adapted to
-- datetime(6) + utf8mb4. Authorization values are stored as BLOB by SAS.

CREATE TABLE oauth2_registered_client (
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

CREATE TABLE oauth2_authorization (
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

CREATE TABLE oauth2_authorization_consent (
    registered_client_id VARCHAR(100) NOT NULL,
    principal_name VARCHAR(200) NOT NULL,
    authorities VARCHAR(1000) NOT NULL,
    PRIMARY KEY (registered_client_id, principal_name),
    KEY idx_oauth2_consent_principal (principal_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Self-built refresh-token family history. Used when SAS does not provide
-- reuse detection: a rotated token replayed cancels the whole family.
CREATE TABLE oauth2_refresh_token_history (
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
