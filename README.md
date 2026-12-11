# ShyID

> 每个 Shy，都有自己的 Shine。

ShyID 是一个独立部署的用户系统与身份平台：账号、应用、会话、审计，以及标准 OIDC / OAuth2 登录。它不内置具体业务功能，业务系统通过 OIDC 接入。

## 功能

- 注册（邀请码）、登录（密码 + TOTP 两步验证）、改密、会话管理
- 入站第三方登录：GitHub / 通用 OIDC（可绑定 / 解绑身份）
- OIDC 授权码 + PKCE、同意页、Refresh Token 轮换与重放检测
- 应用与 OAuth2 客户端管理、应用成员、Webhook 事件回调（HMAC 签名）
- 内部 API（client credentials）：用户 / 成员 / 用量 / 积分 / VIP
- 光点：注册奖励、每日签到、应用发放 / 扣减 / 退款、对账
- Shine 会员：套餐、订阅、权益、到期任务；充值购买（渠道按资质配置）
- 卡密：批量生成、兑换光点 / 会员、作废与过期
- 停靠徽章（SVG）与公开验证页

## 技术栈

| 层 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot 4.1、Spring Security 7、Spring Authorization Server、MyBatis-Plus、Flyway |
| 数据 | MySQL 8.4、Redis 7.4 |
| 前端 | Vue 3、Vite、TypeScript、Pinia、Element Plus |
| 交付 | 后端 jar + 前端静态 dist，自托管运行 |

## 目录

```text
server-java/      后端 API（Spring Boot），构建产物 server-java/target/*.jar
web/              前端 SPA，构建产物 web/dist（任意静态服务器托管）
.github/workflows CI：构建后端 jar 与前端 dist 并上传产物
init.sql          MySQL 的库与账号初始化
.env.example      运行时环境变量清单
```

## 前后端分离

- `web/` 构建为独立静态站点，不打包进后端 jar；用你自己的 Nginx / 静态服务器托管 `web/dist`。
- 后端是纯 API + OIDC Provider；`/api/**` 对白名单来源开放 CORS（凭据模式）。
- SPA 通过构建期变量 `VITE_API_BASE_URL` 指向 API 源；dev 模式为空（Vite 代理同源）。
- OIDC 未登录跳转（authorize → 登录页）由后端重定向到 `SHYID_WEB_BASE_URL`。
- 部署约束：前端源与 API 源需在同一注册域（如 `app.example.com` + `api.example.com`），
  会话 Cookie 保持 `SameSite=Lax`；跨注册域会触发浏览器第三方 Cookie 限制。

## 构建产物

本地构建：

```bash
# 后端 jar（跳过依赖数据库的集成测试）
mvn -B -ntp -f server-java/pom.xml -Dmaven.test.skip=true package
# 产物：server-java/target/shyid-server-0.1.0-SNAPSHOT.jar

# 前端 dist（生产构建时设置 API 源）
pnpm --dir web install
VITE_API_BASE_URL=https://api.example.com pnpm --dir web build
# 产物：web/dist/
```

推送到 GitHub 后，CI 自动构建两个产物并上传到 Actions Artifacts（`shyid-server` jar 与 `shyid-web` dist），在 Actions 页面下载即可部署；API 源可在仓库 Settings → Variables 配置 `SHYID_API_BASE_URL`。

## 配置

运行时环境变量见 `.env.example`；自托管时可以直接导出这些变量或写入 systemd / 启动脚本。主要变量：

| 变量 | 说明 |
| --- | --- |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USER` / `DB_PASSWORD` | MySQL 连接 |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | Redis（缓存 / 限流 / 锁） |
| `SHYID_BASE_URL` | 对外 API 访问地址，例如 `https://api.example.com` |
| `SHYID_ISSUER` | OIDC issuer，必须与 API 访问地址一致 |
| `SHYID_WEB_BASE_URL` | 前端 SPA 地址，OIDC 未登录跳转目标 |
| `SHYID_CORS_ALLOWED_ORIGINS` | `/api/**` 的 CORS 白名单（逗号分隔，含前端源） |
| `SHYID_COOKIE_NAME` / `SHYID_COOKIE_SECURE` | 会话 Cookie；HTTPS 环境设 `SHYID_COOKIE_SECURE=true` |
| `SHYID_OWNER_USERNAME` / `SHYID_OWNER_PASSWORD` | 初始管理员；密码留空则启动日志打印一次性临时密码 |
| `SHYID_ENCRYPTION_KEY` | 32 字节 base64；TOTP 等静态加密密钥，保持稳定 |
| `SHYID_FLYWAY_ENABLED` | 启动时自动建表迁移，默认 `true` |
| `GITHUB_CLIENT_ID` / `GITHUB_CLIENT_SECRET` | 入站 GitHub 登录（可选，留空禁用） |
| `SHYID_OIDC_ISSUER` / `SHYID_OIDC_CLIENT_ID` / `SHYID_OIDC_CLIENT_SECRET` | 入站通用 OIDC（可选） |

`.env` 类文件只用于本机或服务器，不要提交。

## 运行

数据库首次准备（已有实例跳过）：

```bash
mysql -u root -p < init.sql
```

启动后端（Flyway 首次启动自动建表）：

```bash
export DB_HOST=127.0.0.1 DB_PORT=3306 DB_NAME=shyid DB_USER=shyid DB_PASSWORD=...
export REDIS_HOST=127.0.0.1 REDIS_PORT=6379 REDIS_PASSWORD=...
export SHYID_BASE_URL=https://api.example.com
export SHYID_ISSUER=https://api.example.com
export SHYID_WEB_BASE_URL=https://app.example.com
export SHYID_CORS_ALLOWED_ORIGINS=https://app.example.com
export SHYID_COOKIE_SECURE=true
export SHYID_ENCRYPTION_KEY=...   # openssl rand -base64 32
java -jar server-java/target/shyid-server-0.1.0-SNAPSHOT.jar
```

默认监听 `8088`（HTTP）；HTTPS 建议由前置反向代理终止。首次启动后用 `SHYID_OWNER_USERNAME/PASSWORD` 登录管理台并立即改密、开启 TOTP。

托管前端：把 `web/dist` 指向你的静态服务器根目录，SPA 回退到 `index.html`（Nginx `try_files $uri /index.html`），并不要吞掉 `/api`、`/oauth2`、`/.well-known`、`/userinfo`、`/badges`（这些属于 API 源）。

### HTTPS

前置 Nginx / Caddy 反代 API 到 `127.0.0.1:8088`，前端静态站点同样反代或直出，`.env`（或导出变量）：

```dotenv
SHYID_BASE_URL=https://api.example.com
SHYID_ISSUER=https://api.example.com
SHYID_WEB_BASE_URL=https://app.example.com
SHYID_CORS_ALLOWED_ORIGINS=https://app.example.com
SHYID_COOKIE_SECURE=true
```

应用已启用 forwarded headers 支持，可以正确识别反向代理传入的协议和主机。

## 本地开发

自备 MySQL 8.4 与 Redis 7（本机安装或自管容器均可），然后：

```bash
export DB_HOST=127.0.0.1 DB_PORT=3306 DB_NAME=shyid DB_USER=shyid DB_PASSWORD=shyid
export REDIS_HOST=127.0.0.1 REDIS_PORT=6379 REDIS_PASSWORD=shyid-dev
mvn -f server-java/pom.xml spring-boot:run -Dspring-boot.run.profiles=local
```

前端要求 Node 22.12+：

```bash
corepack enable
pnpm --dir web install
pnpm --dir web dev
```

Vite 开发服务器默认运行在 `http://localhost:5173`，并把 `/api`、`/oauth2`、`/.well-known`、`/connect`、`/internal`、`/userinfo` 代理到 `:8088`，与后端同源，无需 CORS 配置。

`demo-client/` 是一个可选的 BFF 示例：

```bash
pnpm --dir demo-client install
pnpm --dir demo-client start
```

## 测试

```bash
# 后端测试依赖可用的 MySQL（集成测试走 Testcontainers 或本地实例）
export DB_HOST=127.0.0.1 DB_PORT=3306 DB_NAME=shyid DB_USER=shyid DB_PASSWORD=shyid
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

如果不使用本机 MySQL，可以先在已有实例上执行：

```bash
mysql -u root -p < init.sql
```

`init.sql` 只创建数据库和应用账号，业务表由 Flyway 在应用启动时创建。之后通过 `DB_HOST`、`DB_PORT`、`DB_NAME`、`DB_USER`、`DB_PASSWORD` 指向该实例。

## 安全提示

- 修改 `.env` 中的所有示例密码，`SHYID_ENCRYPTION_KEY` 用 `openssl rand -base64 32` 生成并保持稳定。
- 生产环境必须使用 HTTPS，并设置 `SHYID_COOKIE_SECURE=true`。
- `SHYID_ISSUER` 一旦对外使用就保持稳定；修改会导致已注册客户端和现有令牌失效。
- 只把 Web/API 端口暴露给反向代理；MySQL 和 Redis 保持内网访问。
- 定期备份数据库（mysqldump）。
