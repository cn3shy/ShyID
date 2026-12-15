-- ShyID 精简身份体系迁移（旧库一次性升级）
--
-- 适用范围：执行过旧版 init.sql、仍存在积分、会员、支付、卡密、
-- Webhook 和使用统计表的数据库。
-- 执行顺序：先执行本文件，再执行新版 init.sql 补齐遗漏对象。
-- 注意：本文件会删除已移除模块的数据表；执行前请先完成数据库备份。
-- 本文件不包含 COMMIT，事务提交由客户端或应用负责。

USE `shyid`;

-- 1. 删除已移除业务模块的表。
--    先关闭外键检查是为了按模块一次性清理旧依赖。
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS cards;
DROP TABLE IF EXISTS card_batches;
DROP TABLE IF EXISTS webhook_deliveries;
DROP TABLE IF EXISTS app_webhooks;
DROP TABLE IF EXISTS payment_callbacks;
DROP TABLE IF EXISTS payment_refunds;
DROP TABLE IF EXISTS payment_orders;
DROP TABLE IF EXISTS outbox_events;
DROP TABLE IF EXISTS user_vip_subscriptions;
DROP TABLE IF EXISTS vip_plans;
DROP TABLE IF EXISTS point_transactions;
DROP TABLE IF EXISTS point_accounts;
DROP TABLE IF EXISTS app_usage_daily;
DROP TABLE IF EXISTS app_usage_events;
DROP TABLE IF EXISTS idempotency_keys;
DROP TABLE IF EXISTS flyway_schema_history;

SET FOREIGN_KEY_CHECKS = 1;

-- 2. 重建应用主表：移除 dock_no/type/settings，改为开发者归属与身份范围。
CREATE TABLE IF NOT EXISTS apps_v2 (
    id VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(512) NULL,
    logo_url VARCHAR(512) NULL,
    homepage_url VARCHAR(512) NULL,
    owner_user_id CHAR(36) NULL,
    identity_scope_app_id VARCHAR(32) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_apps_v2_owner (owner_user_id),
    KEY idx_apps_v2_identity_scope (identity_scope_app_id),
    KEY idx_apps_v2_status (status),
    CONSTRAINT fk_apps_v2_owner FOREIGN KEY (owner_user_id) REFERENCES users (id),
    CONSTRAINT fk_apps_v2_identity_scope FOREIGN KEY (identity_scope_app_id) REFERENCES apps_v2 (id),
    CONSTRAINT ck_apps_v2_status CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO apps_v2 (
    id, name, description, logo_url, homepage_url, owner_user_id,
    identity_scope_app_id, status, created_at, updated_at
)
SELECT
    a.id,
    a.name,
    a.description,
    a.logo_url,
    a.homepage_url,
    NULL,
    NULL,
    a.status,
    a.created_at,
    a.updated_at
  FROM apps a
 WHERE NOT EXISTS (
       SELECT 1
         FROM apps_v2 migrated
        WHERE migrated.id = a.id
       );

-- 旧模型没有 apps.owner_user_id，使用最早创建应用的审计操作者回填。
UPDATE apps_v2 a
  JOIN (
        SELECT target_id,
               actor_user_id,
               ROW_NUMBER() OVER (
                   PARTITION BY target_id
                   ORDER BY created_at ASC, id ASC
               ) AS owner_rank
          FROM audit_logs
         WHERE action = 'app.created'
           AND target_type = 'APP'
           AND actor_user_id IS NOT NULL
       ) ownership
    ON ownership.target_id = a.id
   AND ownership.owner_rank = 1
   SET a.owner_user_id = ownership.actor_user_id
 WHERE a.owner_user_id IS NULL;

-- 3. 重建应用成员表：删除多来源字段，收敛为单应用单用户单角色。
CREATE TABLE IF NOT EXISTS app_memberships_v2 (
    id BIGINT NOT NULL AUTO_INCREMENT,
    app_id VARCHAR(32) NOT NULL,
    user_id CHAR(36) NOT NULL,
    role VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    granted_by CHAR(36) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_memberships_v2_app_user (app_id, user_id),
    KEY idx_memberships_v2_user (user_id),
    CONSTRAINT fk_memberships_v2_app FOREIGN KEY (app_id) REFERENCES apps_v2 (id),
    CONSTRAINT fk_memberships_v2_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_memberships_v2_status CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO app_memberships_v2 (
    app_id, user_id, role, status, granted_by, created_at, updated_at
)
SELECT
    m.app_id,
    m.user_id,
    m.role,
    m.status,
    m.granted_by,
    m.created_at,
    m.updated_at
  FROM (
        SELECT source.*,
               ROW_NUMBER() OVER (
                   PARTITION BY app_id, user_id
                   ORDER BY CASE status WHEN 'ACTIVE' THEN 0 ELSE 1 END,
                            updated_at DESC,
                            id DESC
               ) AS member_rank
          FROM app_memberships AS source
       ) m
 WHERE m.member_rank = 1
   AND NOT EXISTS (
       SELECT 1
         FROM app_memberships_v2 migrated
        WHERE migrated.app_id = m.app_id
          AND migrated.user_id = m.user_id
       );

-- 4. 重建客户端映射：删除 SERVICE 类型，统一迁移为 WEB。
CREATE TABLE IF NOT EXISTS app_clients_v2 (
    id BIGINT NOT NULL AUTO_INCREMENT,
    app_id VARCHAR(32) NOT NULL,
    client_id VARCHAR(100) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_clients_v2_client_id (client_id),
    KEY idx_app_clients_v2_app (app_id),
    CONSTRAINT fk_app_clients_v2_app FOREIGN KEY (app_id) REFERENCES apps_v2 (id),
    CONSTRAINT ck_app_clients_v2_kind CHECK (kind IN ('WEB', 'PUBLIC'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO app_clients_v2 (
    app_id, client_id, kind, enabled, created_at
)
SELECT
    app_id,
    client_id,
    CASE WHEN kind = 'SERVICE' THEN 'WEB' ELSE kind END,
    enabled,
    created_at
  FROM app_clients
 WHERE NOT EXISTS (
       SELECT 1
         FROM app_clients_v2 migrated
        WHERE migrated.client_id = app_clients.client_id
       );

-- 5. 切换正式表名并清理旧表。
SET FOREIGN_KEY_CHECKS = 0;
RENAME TABLE apps TO apps_legacy, apps_v2 TO apps;
RENAME TABLE app_memberships TO app_memberships_legacy, app_memberships_v2 TO app_memberships;
RENAME TABLE app_clients TO app_clients_legacy, app_clients_v2 TO app_clients;
SET FOREIGN_KEY_CHECKS = 1;

DROP TABLE IF EXISTS app_clients_legacy;
DROP TABLE IF EXISTS app_memberships_legacy;
DROP TABLE IF EXISTS apps_legacy;

-- 6. 升级平台角色：开放开发者角色，并把旧普通用户迁移为开发者。
ALTER TABLE users DROP CHECK ck_users_role;
ALTER TABLE users ADD CONSTRAINT ck_users_role CHECK (
    role IN ('OWNER', 'ADMIN', 'DEVELOPER', 'USER')
);

UPDATE users
   SET role = 'DEVELOPER'
 WHERE role = 'USER';
