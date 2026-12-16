-- ShyID v5：下线 app_roles 授权范围，成员表仅保留登录白名单语义。
-- 新应用默认公开登录；已有应用的 open_login 配置保持不变。可重复执行。

USE `shyid`;

ALTER TABLE apps ALTER COLUMN open_login SET DEFAULT 1;

UPDATE oauth2_registered_client
   SET scopes = TRIM(BOTH ',' FROM REPLACE(CONCAT(',', scopes, ','), ',app_roles,', ','))
 WHERE FIND_IN_SET('app_roles', scopes) > 0;

UPDATE oauth2_authorization
   SET authorized_scopes = TRIM(BOTH ',' FROM REPLACE(CONCAT(',', authorized_scopes, ','), ',app_roles,', ','))
 WHERE authorized_scopes IS NOT NULL
   AND FIND_IN_SET('app_roles', authorized_scopes) > 0;

UPDATE oauth2_authorization
   SET access_token_scopes = TRIM(BOTH ',' FROM REPLACE(CONCAT(',', access_token_scopes, ','), ',app_roles,', ','))
 WHERE access_token_scopes IS NOT NULL
   AND FIND_IN_SET('app_roles', access_token_scopes) > 0;

DROP TABLE IF EXISTS app_member_roles;
