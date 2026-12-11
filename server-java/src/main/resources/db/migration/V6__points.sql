-- S3: points ledger. Balance is a cached counter reconciled against the
-- immutable transaction history (design 8.4 / 6.1).

CREATE TABLE point_accounts (
    user_id CHAR(36) NOT NULL,
    balance BIGINT NOT NULL DEFAULT 0,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_point_account_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_point_balance_nonnegative CHECK (balance >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE point_transactions (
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
