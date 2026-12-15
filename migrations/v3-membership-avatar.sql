-- ShyID v3：头像二进制化 + 应用成员身份多选。
-- 这个版本可以重复执行；MySQL 8 没有 ADD COLUMN IF NOT EXISTS，所以用信息表判断。
-- 执行前请先备份 shyid 数据库。

USE `shyid`;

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

DELIMITER $$

DROP PROCEDURE IF EXISTS shyid_v3_migrate $$
CREATE PROCEDURE shyid_v3_migrate()
BEGIN
  DECLARE has_avatar_data INT DEFAULT 0;
  DECLARE has_avatar_content_type INT DEFAULT 0;
  DECLARE has_avatar_updated_at INT DEFAULT 0;
  DECLARE has_old_avatar_url INT DEFAULT 0;
  DECLARE has_old_member_role INT DEFAULT 0;

  SELECT COUNT(*) INTO has_avatar_data
    FROM information_schema.COLUMNS
   WHERE TABLE_SCHEMA = DATABASE()
     AND TABLE_NAME = 'users'
     AND COLUMN_NAME = 'avatar_data';

  SELECT COUNT(*) INTO has_avatar_content_type
    FROM information_schema.COLUMNS
   WHERE TABLE_SCHEMA = DATABASE()
     AND TABLE_NAME = 'users'
     AND COLUMN_NAME = 'avatar_content_type';

  SELECT COUNT(*) INTO has_avatar_updated_at
    FROM information_schema.COLUMNS
   WHERE TABLE_SCHEMA = DATABASE()
     AND TABLE_NAME = 'users'
     AND COLUMN_NAME = 'avatar_updated_at';

  SELECT COUNT(*) INTO has_old_avatar_url
    FROM information_schema.COLUMNS
   WHERE TABLE_SCHEMA = DATABASE()
     AND TABLE_NAME = 'users'
     AND COLUMN_NAME = 'avatar_url';

  SELECT COUNT(*) INTO has_old_member_role
    FROM information_schema.COLUMNS
   WHERE TABLE_SCHEMA = DATABASE()
     AND TABLE_NAME = 'app_memberships'
     AND COLUMN_NAME = 'role';

  IF has_avatar_data = 0 THEN
    ALTER TABLE users ADD COLUMN avatar_data MEDIUMBLOB NULL AFTER status;
  END IF;

  IF has_avatar_content_type = 0 THEN
    ALTER TABLE users ADD COLUMN avatar_content_type VARCHAR(100) NULL AFTER avatar_data;
  END IF;

  IF has_avatar_updated_at = 0 THEN
    ALTER TABLE users ADD COLUMN avatar_updated_at DATETIME(6) NULL AFTER avatar_content_type;
  END IF;

  IF has_old_avatar_url = 1 THEN
    ALTER TABLE users DROP COLUMN avatar_url;
  END IF;

  -- 只在仍存在旧 role 字段时迁移；未知旧角色按 USER 处理。
  IF has_old_member_role = 1 THEN
    SET @insert_roles_sql = '
      INSERT IGNORE INTO app_member_roles (membership_id, role)
      SELECT m.id,
             CASE
               WHEN m.role IN (''USER'', ''DEVELOPER'', ''ADMIN'', ''OWNER'') THEN m.role
               ELSE ''USER''
             END
        FROM app_memberships m
       WHERE NOT EXISTS (
             SELECT 1
               FROM app_member_roles r
              WHERE r.membership_id = m.id
                AND r.role = CASE
                               WHEN m.role IN (''USER'', ''DEVELOPER'', ''ADMIN'', ''OWNER'') THEN m.role
                               ELSE ''USER''
                             END
       )';
    PREPARE stmt FROM @insert_roles_sql;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;

    ALTER TABLE app_memberships DROP COLUMN role;
  END IF;

  -- 客户端 scope 改成细粒度；只在当前值不正确时更新。
  IF NOT EXISTS (
       SELECT 1
         FROM oauth2_registered_client
        WHERE client_id = 'shyid-2940b3aac509'
          AND scopes = 'openid,profile:nickname,profile:avatar,email,app_roles'
     ) THEN
    UPDATE oauth2_registered_client
       SET scopes = 'openid,profile:nickname,profile:avatar,email,app_roles'
     WHERE client_id = 'shyid-2940b3aac509';
  END IF;

  IF NOT EXISTS (
       SELECT 1
         FROM oauth2_registered_client
        WHERE client_id = 'shyid-2f4447f2d67f'
          AND scopes = 'openid,profile:nickname,profile:avatar,app_roles'
     ) THEN
    UPDATE oauth2_registered_client
       SET scopes = 'openid,profile:nickname,profile:avatar,app_roles'
     WHERE client_id = 'shyid-2f4447f2d67f';
  END IF;

  -- 只清理仍包含旧聚合 profile 的同意记录，不影响新细粒度授权。
  DELETE FROM oauth2_authorization_consent
   WHERE registered_client_id IN (
         SELECT id
           FROM oauth2_registered_client
          WHERE client_id IN ('shyid-2940b3aac509', 'shyid-2f4447f2d67f')
     )
     AND FIND_IN_SET('SCOPE_profile', REPLACE(authorities, ', ', ','));
END$$

CALL shyid_v3_migrate() $$
DROP PROCEDURE IF EXISTS shyid_v3_migrate $$

DELIMITER ;

-- 不自动删除 apps.identity_scope_app_id。
-- 新代码已经忽略这个字段；确认没有旧数据依赖后可手工执行：
-- ALTER TABLE apps DROP COLUMN identity_scope_app_id;
