# ShyID

> ShyID：每个 Shy，都有自己的 Shine。

ShyID 是一个独立部署的用户系统与身份平台：账号、应用、光点（积分）、Shine 会员（VIP）、卡密，对外提供标准 OIDC / OAuth2。它不内置具体业务功能。

- 设计文档：`design.md`
- 实施计划：`docs/plans/2026-12-09-shyid-implementation-plan.md`
- 当前阶段：S1（基座 + 账号 + OIDC）

## 仓库结构

```text
server-java/   Spring Boot 4.1.3 + JDK 21
web/           Vue 3 + Vite + TypeScript + Pinia
demo-client/   S1 的第三方 OIDC BFF 测试客户端
deploy/        Podman Compose / Containerfile / 环境变量模板
docs/          计划、ADR、接入文档、运维文档
```

## 本地环境

| 组件 | 本机要求 |
| --- | --- |
| JDK | `C:\DEV\jdk\jdk21` |
| Maven | IntelliJ 内置 Maven 3.9.16（`C:\Software\IntelliJ IDEA 2026.3\plugins\maven-plugin\lib\maven3\bin\mvn.cmd`） |
| Node | 22.12+（本机 25.x 可用） |
| pnpm | 12.x（本机 12.11.2） |
| 容器 | Podman / Docker（集成测试与部署需要） |

### 后端

```powershell
$env:JAVA_HOME = 'C:\DEV\jdk\jdk21'
$env:Path = 'C:\DEV\jdk\jdk21\bin;' + $env:Path
& 'C:\Software\IntelliJ IDEA 2026.3\plugins\maven-plugin\lib\maven3\bin\mvn.cmd' -f server-java/pom.xml spring-boot:run -Dspring-boot.run.profiles=local
```

健康检查：`http://localhost:8088/healthz`

### 本地 MySQL

需要 MySQL 8.4（`utf8mb4` / `utf8mb4_0900_ai_ci`）。二选一：

```bash
# 方式一：Podman Compose（容器端口 13306）
podman compose -f deploy/compose.dev.yaml up -d
# 然后在环境里设置 DB_HOST=127.0.0.1 DB_PORT=13306
```

```sql
-- 方式二：使用已有 MySQL 实例
CREATE DATABASE IF NOT EXISTS shyid
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS 'shyid'@'localhost' IDENTIFIED BY 'shyid';
GRANT ALL PRIVILEGES ON shyid.* TO 'shyid'@'localhost';
FLUSH PRIVILEGES;
```

本机曾使用的便携 MySQL 数据目录已在验证完成后清理；README 不再依赖本机固定路径。

### 前端

```bash
node -v        # >= 22.12
corepack enable
pnpm --dir web install
pnpm --dir web dev
```

Vite 开发服务器把 `/api`、`/oauth2`、`/.well-known`、`/connect`、`/internal` 代理到 `:8088`。

## 约定

- Java 包根 `com.shyid`；分层 `controller / job / consumer → service → mapper`。
- 层间 DTO 使用 record；禁止 `Map<String, Object>` 作为业务参数或返回值。
- 迁移只追加，按版本号顺序合并；不写显式 `COMMIT`。
- UTF-8，无 BOM；LF。
- 不把密码、token、Cookie、client secret、卡密明文写进日志。

## 安全

S1 的安全验收以 `design.md` §10.11 为准；实施计划 §8.3 按切片映射验收项。
