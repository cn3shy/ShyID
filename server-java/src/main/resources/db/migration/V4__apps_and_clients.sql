-- Applications and OIDC client ownership. Protocol fields (redirect URIs,
-- scopes, grant types) stay in oauth2_registered_client; this table adds the
-- platform-level app identity and the client -> app mapping.

CREATE TABLE apps (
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

CREATE TABLE app_clients (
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
