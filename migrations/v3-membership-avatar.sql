-- ShyID v3：头像二进制化 + 应用成员身份多选 + 移除身份范围配置。
-- 请先备份 shyid 数据库。

USE `shyid`;

-- 1) 用户头像：上传二进制
ALTER TABLE users
  ADD COLUMN avatar_data MEDIUMBLOB NULL AFTER status,
  ADD COLUMN avatar_content_type VARCHAR(100) NULL AFTER avatar_data,
  ADD COLUMN avatar_updated_at DATETIME(6) NULL AFTER avatar_content_type;

-- 旧外链头像不会自动下载；删除后未上传用户显示默认头像。
ALTER TABLE users DROP COLUMN avatar_url;

-- 2) 应用成员身份
CREATE TABLE IF NOT EXISTS app_member_roles (
  id BIGINT NOT NULL AUTO_INCREMENT,
  membership_id BIGINT NOT NULL,
  role ENUM('USER', 'DEVELOPER', 'ADMIN', 'OWNER') NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_member_role (membership_id, role),
  KEY idx_member_roles_role (role),
  CONSTRAINT fk_member_roles_membership
    FOREIGN KEY (membership_id) REFERENCES app_memberships(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 旧自定义 role 迁移；未知值按 USER 处理。
INSERT INTO app_member_roles (membership_id, role)
SELECT id,
       CASE
         WHEN role IN ('USER', 'DEVELOPER', 'ADMIN', 'OWNER') THEN role
         ELSE 'USER'
       END
FROM app_memberships;

ALTER TABLE app_memberships DROP COLUMN role;

-- 3) 不再使用应用身份范围；成员直接挂在应用自身。
-- 如果确认没有旧数据依赖，可执行：
-- ALTER TABLE apps DROP COLUMN identity_scope_app_id;

-- 4) 旧 profile scope 客户端更新（按实际 client_id）
UPDATE oauth2_registered_client
SET scopes = 'openid,profile:nickname,profile:avatar,email,app_roles'
WHERE client_id = 'shyid-2940b3aac509';

UPDATE oauth2_registered_client
SET scopes = 'openid,profile:nickname,profile:avatar,app_roles'
WHERE client_id = 'shyid-2f4447f2d67f';

-- 5) 清旧授权/同意，让用户重新看新版授权页。
DELETE FROM oauth2_authorization_consent
WHERE registered_client_id IN (
  SELECT id FROM oauth2_registered_client
  WHERE client_id IN ('shyid-2940b3aac509', 'shyid-2f4447f2d67f')
);

DELETE FROM oauth2_authorization
WHERE registered_client_id IN (
  SELECT id FROM oauth2_registered_client
  WHERE client_id IN ('shyid-2940b3aac509', 'shyid-2f4447f2d67f')
);
