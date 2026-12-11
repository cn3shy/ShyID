-- S5: VIP purchase orders, refunds, and the full callback audit trail
-- (design 7.3 / 8.5). All callbacks land here unmodified.

CREATE TABLE payment_orders (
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

CREATE TABLE payment_refunds (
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

CREATE TABLE payment_callbacks (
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
