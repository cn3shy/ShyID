-- ShyID 数据库初始化
--
-- 这个文件只创建数据库和账号，不创建业务表。
-- 表结构由 Flyway 管理（server-java/src/main/resources/db/migration/V1..V4），
-- 应用以 SHYID_FLYWAY_ENABLED=true 启动时会自动迁移。
--
-- 用法（本机 MySQL，root 有权限时）：
--   mysql -u root -p < init.sql
--
-- 然后启动 ShyID（在项目根目录）：
--   mvn -f server-java/pom.xml spring-boot:run -Dspring-boot.run.profiles=local
--
-- 生产环境请先修改下面的密码，或创建后执行：
--   ALTER USER 'shyid'@'%' IDENTIFIED BY '<strong-password>';

CREATE DATABASE IF NOT EXISTS `shyid`
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

CREATE USER IF NOT EXISTS 'shyid'@'%' IDENTIFIED BY 'shyid';

GRANT ALL PRIVILEGES ON `shyid`.* TO 'shyid'@'%';

FLUSH PRIVILEGES;

-- 表结构不在这里重复定义：应用启动时由 Flyway 执行 V1–V4。
-- 迁移状态可用 MySQL 查看：
--   USE shyid;
--   SELECT version, description, success FROM flyway_schema_history;
