-- S7: card batches and cards (design 7.4 / 8.6). Only code_hash + prefix are
-- stored; plaintext exists solely in the creation response.

CREATE TABLE card_batches (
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

CREATE TABLE cards (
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
