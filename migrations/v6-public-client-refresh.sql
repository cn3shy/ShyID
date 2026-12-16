-- ShyID v6：为存量 PUBLIC 客户端补齐 refresh_token 授权类型。可重复执行。

USE `shyid`;

UPDATE oauth2_registered_client rc
  JOIN app_clients ac ON ac.client_id = rc.client_id
   SET rc.authorization_grant_types = CONCAT(rc.authorization_grant_types, ',refresh_token')
 WHERE ac.kind = 'PUBLIC'
   AND rc.authorization_grant_types IS NOT NULL
   AND FIND_IN_SET('refresh_token', rc.authorization_grant_types) = 0;
