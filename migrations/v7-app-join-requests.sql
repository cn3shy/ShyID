-- ShyID v7：应用加入申请与审批。可重复执行。

USE `shyid`;

DELIMITER $$

DROP PROCEDURE IF EXISTS shyid_v7_migrate $$
CREATE PROCEDURE shyid_v7_migrate()
BEGIN
  IF NOT EXISTS (
    SELECT 1
      FROM information_schema.TABLES
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME = 'app_join_requests'
  ) THEN
    CREATE TABLE app_join_requests (
      id BIGINT NOT NULL AUTO_INCREMENT,
      app_id VARCHAR(32) NOT NULL,
      user_id CHAR(36) NOT NULL,
      note VARCHAR(280) NULL,
      status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
      reviewed_by CHAR(36) NULL,
      reviewed_at DATETIME(6) NULL,
      created_at DATETIME(6) NOT NULL,
      updated_at DATETIME(6) NOT NULL,
      PRIMARY KEY (id),
      UNIQUE KEY uk_join_requests_app_user (app_id, user_id),
      KEY idx_join_requests_app_status_created (app_id, status, created_at),
      KEY idx_join_requests_user_status (user_id, status),
      CONSTRAINT fk_join_requests_app FOREIGN KEY (app_id) REFERENCES apps (id),
      CONSTRAINT fk_join_requests_user FOREIGN KEY (user_id) REFERENCES users (id),
      CONSTRAINT fk_join_requests_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id),
      CONSTRAINT ck_join_requests_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELED'))
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
  END IF;
END$$

CALL shyid_v7_migrate() $$
DROP PROCEDURE IF EXISTS shyid_v7_migrate $$

DELIMITER ;
