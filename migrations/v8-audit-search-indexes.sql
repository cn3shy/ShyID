-- ShyID v8：为审计搜索和稳定分页补充索引。可重复执行。

USE `shyid`;

DELIMITER $$

DROP PROCEDURE IF EXISTS shyid_v8_audit_indexes $$
CREATE PROCEDURE shyid_v8_audit_indexes()
BEGIN
  IF NOT EXISTS (
    SELECT 1
      FROM information_schema.STATISTICS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME = 'audit_logs'
       AND INDEX_NAME = 'idx_audit_created'
  ) THEN
    ALTER TABLE audit_logs ADD INDEX idx_audit_created (created_at, id);
  END IF;

  IF NOT EXISTS (
    SELECT 1
      FROM information_schema.STATISTICS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME = 'audit_logs'
       AND INDEX_NAME = 'idx_audit_target_created'
  ) THEN
    ALTER TABLE audit_logs ADD INDEX idx_audit_target_created (target_type, target_id, created_at);
  END IF;
END$$

CALL shyid_v8_audit_indexes() $$
DROP PROCEDURE IF EXISTS shyid_v8_audit_indexes $$

DELIMITER ;
