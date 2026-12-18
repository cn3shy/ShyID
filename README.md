# ShyID

> 每个 Shy，都有自己的 Shine。

ShyID 是一个独立部署的统一用户身份与 OIDC 登录系统。它只负责账号、平台角色、登录会话、应用客户端和最小应用授权上下文，不内置积分、会员、支付、卡密等业务模块。

## 功能

- 注册、登录、登出、改密、TOTP 两步验证与会话管理
- 平台角色：`USER`、`DEVELOPER`、`ADMIN`、`OWNER`
- 开发者自助创建自己的业务应用与 OAuth 客户端，并可选择登录范围为“所有 ShyID”或“成员授权制”
- 成员授权制支持用户主动申请、应用归属开发者或管理员审批；开发者不能搜索全量 ShyID 用户
- 管理员可在统一应用工作台集中维护应用、OAuth 客户端、成员、待审批申请和归属人
- 应用成员只作为登录白名单，不再配置应用级身份
- 管理员审计支持关键词、对象类型和时间范围检索，并可展开查看操作详情
- 管理设置使用下拉框、开关与卡片布局，并对设置值执行强类型校验
- 开发者工作区提供内置接入指南与代码复制
- OAuth2 / OIDC 授权码 + PKCE、同意页、Refresh Token 轮换与重放检测
- `PUBLIC` 公开客户端可用于桌面/本机客户端，支持系统浏览器回环登录、Refresh Token 轮换与撤销
- 受控 Scope 目录：`openid`、`profile:nickname`、`profile:avatar`、`email`
- GitHub / 通用 OIDC 入站登录
- 邮箱验证、换绑、找回密码与首次设置密码
- Passkey/WebAuthn 登录、管理员强制 MFA、Step-up 认证与 `acr/amr/auth_time`
- RP-Initiated Logout、Back-Channel Logout 与“退出全部应用”
- OAuth 回调/登出地址管理、Secret 双密钥轮换、客户端诊断、Device Authorization Grant
- 多公钥 JWKS，支持签名密钥无停机轮换
- 安全基线：HttpOnly 会话 Cookie、CSRF、CORS 白名单、CSP、HSTS、登录限流与审计

## 技术栈

| 层 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot 4.1、Spring Security 7、Spring Authorization Server、MyBatis-Plus |
| 数据 | MySQL 8.4、Redis 7.4 |
| 前端 | Vue 3、Vite、TypeScript、Pinia、Element Plus |
| 交付 | 后端 jar + 前端静态 dist，自托管运行 |

## 目录

```text
server-java/      后端 API 与 OIDC Provider
web/              前端 SPA
init.sql          最终版身份、OIDC、Passkey、应用、成员与审计表
.env.example      运行时环境变量清单
```

## 运行后端

后端需要 JDK 21、MySQL 8.4 和 Redis 7。

```bash
mysql -u root -p < init.sql
export DB_HOST=127.0.0.1 DB_PORT=3306 DB_NAME=shyid DB_USER=shyid DB_PASSWORD=...
export REDIS_HOST=127.0.0.1 REDIS_PORT=6379 REDIS_PASSWORD=...
export SHYID_BASE_URL=https://api.example.com
export SHYID_ISSUER=https://api.example.com
export SHYID_WEB_BASE_URL=https://app.example.com
export SHYID_CORS_ALLOWED_ORIGINS=https://app.example.com
export SHYID_COOKIE_SECURE=true
export SHYID_ENCRYPTION_KEY=...
# 生产环境应挂载至少 2048 位的 PKCS#8 RSA 私钥并保持稳定
export SHYID_JWT_PRIVATE_KEY_PATH=/etc/shyid/jwt-private.pem
export SHYID_JWT_KEY_ID=shyid-2026-01
java -jar server-java/target/shyid-server-0.1.0-SNAPSHOT.jar
```

构建：

```bash
mvn -B -ntp -f server-java/pom.xml -DskipTests package
corepack pnpm --dir web build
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
| Revocation | `/oauth2/revoke` |

`WEB` 客户端使用 `client_secret_basic`。`PUBLIC` 客户端不持有 secret，必须使用 `S256` PKCE，可通过 `http://127.0.0.1/callback` 这类回环地址让系统浏览器回调本机；请求时可以使用随机端口。`PUBLIC` 客户端在授权码兑换后获得可轮换的 Refresh Token，刷新 Token 与调用 `/oauth2/revoke` 时使用 `none` 认证方法，仅发送 `client_id` 与对应 Token。仓库只维护最终版 `init.sql`；已有数据库升级 SQL 单独生成，不纳入仓库。

Token/UserInfo 的通用身份信息：

- `sub`：用户唯一 ID，应当作为下游系统的关联主键；`preferred_username` 和 `name` 是用户名和展示名，应当用于界面展示
- `email`、`email_verified`：仅在授权 `email` scope 时返回
- `identity_scope`：`shyid` 或目标应用 ID
- `role`：单字段 ShyID 身份。`Owner/Admin -> Admin`；归属应用的 Developer 可选 `Admin/User`；其余为 `User`

## 当前精简范围

已从本仓库移除：积分/光点、VIP/Shine 会员、支付、卡密、停靠徽章、用量上报、Webhook/outbox 以及对应的管理页面和 API。
