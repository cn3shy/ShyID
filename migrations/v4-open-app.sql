-- ShyID v4：公开应用开关。
-- open_login = 1 的应用允许所有 ACTIVE 的 ShyID 用户直接 OAuth 登录，
-- 无需管理员把用户加入成员列表。可重复执行。

USE `shyid`;

DELIMITER $$

DROP PROCEDURE IF EXISTS shyid_v4_migrate $$
CREATE PROCEDURE shyid_v4_migrate()
BEGIN
  DECLARE has_open_login INT DEFAULT 0;

  SELECT COUNT(*) INTO has_open_login
    FROM information_schema.COLUMNS
   WHERE TABLE_SCHEMA = DATABASE()
     AND TABLE_NAME = 'apps'
     AND COLUMN_NAME = 'open_login';

  IF has_open_login = 0 THEN
    ALTER TABLE apps ADD COLUMN open_login TINYINT(1) NOT NULL DEFAULT 0 AFTER status;
  END IF;
END$$

CALL shyid_v4_migrate() $$
DROP PROCEDURE IF EXISTS shyid_v4_migrate $$

DELIMITER ;
