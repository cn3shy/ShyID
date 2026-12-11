# ShyID

> 每个 Shy，都有自己的 Shine。

ShyID 是一个独立部署的用户系统与身份平台：账号、应用、会话、审计，以及标准 OIDC / OAuth2 登录。它不内置具体业务功能，业务系统通过 OIDC 接入。

## 功能

- 注册、登录、改密、会话管理
- OIDC 授权码 + PKCE、同意页、Refresh Token 轮换与重放检测
- 应用与 OAuth2 客户端管理
- 邀请注册、审计日志、管理后台
- 响应式 Web 界面

## 技术栈

| 层 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot 4.1、Spring Security 7、Spring Authorization Server、MyBatis-Plus、Flyway |
| 数据 | MySQL 8.4、Redis 7.4 |
| 前端 | Vue 3、Vite、TypeScript、Pinia、Element Plus |
| 部署 | Podman、Compose |

## 目录

```text
server-java/      后端服务
web/              前端
demo-client/      第三方 OIDC BFF 示例（可选）
Containerfile     Podman 镜像构建
compose.yaml      完整运行栈
compose.dev.yaml  本地开发用的 MySQL / Redis
init.sql          外部 MySQL 的库与账号初始化
```

## 使用 Podman 启动

要求 Podman 4.9+，并带有 Compose provider。

```bash
cp .env.example .env
# 编辑 .env：修改所有 change-me 值，按需设置 SHYID_BASE_URL / SHYID_ISSUER
podman compose up -d --build
```

访问 `http://localhost:8088`。可以用 `SHYID_PORT` 修改宿主端口；修改后同步调整 `SHYID_BASE_URL` 和 `SHYID_ISSUER`。

首次启动时，Flyway 会自动建表；管理员账号由 `SHYID_OWNER_USERNAME` 和 `SHYID_OWNER_PASSWORD` 创建。管理员只在数据库还没有 OWNER 时创建，已有 OWNER 时修改 `.env` 不会重置密码。如果密码留空，启动日志会打印一次临时密码：

```bash
podman compose logs shyid | grep temporaryPassword
```

Windows PowerShell 使用：

```powershell
podman compose logs shyid | Select-String temporaryPassword
```

登录管理后台后请立即修改密码。

常用命令：

```bash
podman compose ps
podman compose logs -f shyid
podman compose down
```

MySQL 和 Redis 的数据保存在 `./data/` 下。`podman compose down` 不会删除它们；确认不再需要后，可以手动删除 `./data/`。

## 配置

`.env` 中的主要变量：

| 变量 | 说明 |
| --- | --- |
| `DB_NAME` | 数据库名 |
| `DB_USER` / `DB_PASSWORD` | 应用数据库账号 |
| `DB_ROOT_PASSWORD` | MySQL root 密码 |
| `REDIS_PASSWORD` | Redis 密码 |
| `SHYID_BASE_URL` | 对外访问地址，例如 `https://id.example.com` |
| `SHYID_ISSUER` | OIDC issuer，必须与对外访问地址一致 |
| `SHYID_COOKIE_NAME` | 会话 Cookie 名称 |
| `SHYID_COOKIE_SECURE` | HTTPS 环境设为 `true` |
| `SHYID_OWNER_USERNAME` | 初始管理员用户名 |
| `SHYID_OWNER_PASSWORD` | 初始管理员密码 |
| `SHYID_PORT` | 宿主机 Web 端口，默认 `8088` |

`.env` 只用于本机或服务器，不要提交。

### HTTPS

建议在 ShyID 前放一层 Nginx、Caddy 或其他反向代理，只暴露 Web 端口，不暴露 MySQL 和 Redis。反代到 `127.0.0.1:8088` 后，把 `.env` 改为：

```dotenv
SHYID_BASE_URL=https://id.example.com
SHYID_ISSUER=https://id.example.com
SHYID_COOKIE_SECURE=true
```

应用已启用 forwarded headers 支持，可以正确识别反向代理传入的协议和主机。

## 本地开发

启动 MySQL 和 Redis：

```bash
podman compose -f compose.dev.yaml up -d
```

| 服务 | 地址 | 账号 / 密码 |
| --- | --- | --- |
| MySQL | `127.0.0.1:13306` | `shyid` / `shyid` |
| Redis | `127.0.0.1:16379` | 密码 `shyid-dev` |

后端要求 JDK 21 和 Maven 3.9+：

```bash
export DB_PORT=13306
export REDIS_PORT=16379
export REDIS_PASSWORD=shyid-dev
mvn -f server-java/pom.xml spring-boot:run -Dspring-boot.run.profiles=local
```

PowerShell：

```powershell
$env:DB_PORT='13306'
$env:REDIS_PORT='16379'
$env:REDIS_PASSWORD='shyid-dev'
mvn -f server-java/pom.xml spring-boot:run "-Dspring-boot.run.profiles=local"
```

前端要求 Node 22.12+：

```bash
corepack enable
pnpm --dir web install
pnpm --dir web dev
```

Vite 开发服务器默认运行在 `http://localhost:5173`，并把 `/api`、`/oauth2`、`/.well-known`、`/connect`、`/internal`、`/userinfo` 代理到 `:8088`。

`demo-client/` 是一个可选的 BFF 示例：

```bash
pnpm --dir demo-client install
pnpm --dir demo-client start
```

## 构建与测试

```bash
podman build -t shyid:local .

# 后端测试需要可用的 MySQL；使用 compose.dev.yaml 时先设置端口
export DB_PORT=13306
export REDIS_PORT=16379
export REDIS_PASSWORD=shyid-dev
mvn -f server-java/pom.xml test

pnpm --dir web build
```

## OIDC 端点

以 `SHYID_ISSUER` 为 issuer：

| 端点 | 路径 |
| --- | --- |
| Discovery | `/.well-known/openid-configuration` |
| Authorization | `/oauth2/authorize` |
| Token | `/oauth2/token` |
| JWKS | `/oauth2/jwks` |
| UserInfo | `/userinfo` |

支持授权码 + PKCE 和 Refresh Token，scope 包括 `openid`、`profile`、`email`。OAuth2 客户端在管理后台创建。

## 外部 MySQL

如果不使用 Compose 中的 MySQL，可以先在已有实例上执行：

```bash
mysql -u root -p < init.sql
```

`init.sql` 只创建数据库和应用账号，业务表由 Flyway 在应用启动时创建。之后通过 `DB_HOST`、`DB_PORT`、`DB_NAME`、`DB_USER`、`DB_PASSWORD` 指向该实例。

## 安全提示

- 修改 `.env` 中的所有示例密码。
- 生产环境必须使用 HTTPS，并设置 `SHYID_COOKIE_SECURE=true`。
- `SHYID_ISSUER` 一旦对外使用就保持稳定；修改会导致已注册客户端和现有令牌失效。
- 只把 Web 端口暴露给反向代理；MySQL 和 Redis 保持内网访问。
- 定期备份 `./data/mysql`。
