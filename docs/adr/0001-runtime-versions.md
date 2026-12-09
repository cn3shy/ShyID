# ADR 0001 — Runtime versions and Boot 4 / Security 7 decisions

- 状态：Accepted（随实施计划批准）
- 日期：2026-12-09
- 关联：`design.md` §2.1 / §4.4 / §6.4 / §8.2 / §10.4

## 背景

`design.md` 写作时假设 Spring Authorization Server 2.x、JUnit 5、Spring Session 默认 schema。实际核对 Maven Central 与 Boot 4.1.3 BOM 后，这些假设需要修正；其中几项会直接导致构建失败或安全约束落空。

## 决策

| 组件 | 版本 | 依据 |
| --- | --- | --- |
| JDK | 21.0.9 | 本机 `C:\DEV\jdk\jdk21`；Boot 4.1 基线 JDK 17+ |
| Spring Boot | 4.1.3 | 4.1.x 当前可用 patch；4.1.0–4.1.2 不得用于生产 |
| Spring Security | 7.1.3 | Boot 4.1.3 BOM 管理 |
| Spring Authorization Server | `spring-security-oauth2-authorization-server` 7.1.3 | 无 2.x GA；已并入 Security 7 |
| Spring Session JDBC | 4.1.2 | Boot 4.1.3 BOM 管理 |
| Flyway | 12.4.0 | Boot 4.1.3 BOM 管理；MySQL 8.4 满足最低版本 |
| JUnit | Jupiter 6.0.3 | Boot 4.1.3 BOM 管理；禁止 pin 5.x |
| Testcontainers | 2.0.5 | Boot 4.1.3 BOM 管理；2.x artifact 前缀 |
| MyBatis-Plus | 3.5.18.1 | `mybatis-plus-spring-boot4-starter`；3.5.13 起支持 Boot 4 |
| MySQL | 8.4.13 LTS | 验证时使用临时便携实例（已清理）；生产用 `mysql:8.4.13`；`utf8mb4_0900_ai_ci` |
| Jackson | 3.1.8 | Boot 4.1.3 BOM 管理；Security 7 使用 Jackson 3 |
| Node / pnpm | 22.12+ / 12.x | 本机 Node 25 可用；生产构建用 Node 22.12+ |
| Vite / Vue / Pinia / Naive UI | 8.3.8 / 3.5.45 / 4.1.0 / 2.45.3 | 前端稳定线；Vite 8 需 Node 22.12+ |

## 已验证

- `mvnw -DskipTests package` 通过（JDK 21 / Maven 3.9.16）。
- `help:effective-pom`：Security 7.1.3、Spring Session 4.1.2、Flyway 12.4.0、JUnit 6.0.3、Testcontainers 2.0.5、Jackson 3.1.8、MySQL Connector/J 26.10.0。
- Flyway V1–V3 在 MySQL 8.4.13 全新库迁移成功。
- Spring Session `PRIMARY_ID` / `SESSION_ID` 均为 `VARCHAR(64)`，attributes 外键生效。
- `GET /.well-known/openid-configuration` 200；issuer、authorization/token/jwks/userinfo/end_session 端点正确。
- `GET /oauth2/jwks` 200，返回 RSA JWK。
- `GET /healthz` 200。

## 尚未验证（M2 前必须完成）

- refresh token 轮换（`reuseRefreshTokens(false)`）与旧 token 重放行为；SAS 7.1.3 是否提供令牌族撤销。
- 公开 PKCE 客户端是否签发 refresh token。
- 并发刷新同一 token 的 grace window。
- 自定义 principal 的 `principal_name = user UUID` 与 Jackson 3 反序列化。
- 禁用 `app_clients` / `apps` 后 OIDC 请求 fail-closed。
- `/oauth2/introspect`、`/oauth2/revoke` 的实际行为。

## 后果

1. **V2 会话 schema 不能沿用官方 `CHAR(36)`**；`PRIMARY_ID` 和 `SESSION_ID` 都是 `VARCHAR(64)`。
2. **不要使用 `http.csrf(csrf -> csrf.spa())`**；显式配置 `CsrfTokenRepository` + `CsrfTokenRequestHandler`，同时接受 `X-CSRF-TOKEN` 和 consent 表单的 `_csrf`。
3. **浏览器客户端默认走 BFF**；公开 SPA 默认不签发 refresh token，若必须支持则自研并有独立 ADR。
4. **SAS 7.1.3 配置使用 Security 7 DSL**：`OAuth2AuthorizationServerConfigurer` + `securityMatcher(endpointsMatcher)` + `with(...)`；`applyDefaultSecurity` / `authorizationServer()` 静态工厂不存在。
5. **Jackson 3**：自定义 principal 进入 `oauth2_authorization.attributes` 时需 `SecurityJacksonModules` + `PolymorphicTypeValidator`。
6. 设计文档以附录 §15 记录勘误，不回写历史段落。

## 被否决的方案

- Boot 4.2.0 / Security 7.2：超出 design 的 4.1.x 锁定，先不跨线。
- 独立 SAS 2.x：没有 GA。
- JUnit 5：Boot 4.1.3 管理 JUnit 6，混用会 `NoSuchMethodError`。
- 直接用 Spring Session 默认 schema：256 位 ID 会截断 / 超长。
