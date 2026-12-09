# S1 验收记录

> 基线：`docs/plans/2026-12-09-shyid-implementation-plan.md` §6
> 最后更新：2026-12-09

## 环境

| 项 | 值 |
| --- | --- |
| JDK | 21.0.9（`C:\DEV\jdk\jdk21`） |
| Maven | 3.9.16（IntelliJ 内置；仓库内 `mvnw` 已生成） |
| MySQL | 8.4.13 临时便携实例（验证后已清理；重新验证需按 README 准备） |
| Node / pnpm | Node 25 / pnpm 12.11.2（构建要求 Node 22.12+） |
| 容器 | 本机暂无 Podman / Docker / WSL；Compose 验收待补 |

## M1 进度

- [x] S1-M1-01 仓库骨架与规范（README / .editorconfig / .gitattributes / .env.example）
- [x] S1-M1-02 后端骨架（Boot 4.1.3 / JDK 21；`/healthz` 200；Maven Wrapper）
- [x] S1-M1-03 版本钉死（effective POM 与真实构建；SAS discovery / JWKS 200）
  - [ ] refresh token 轮换 / 重放 / 公开客户端行为（M2 前补）
- [x] S1-M1-04 核心迁移 V1（MySQL 8.4.13 迁移成功）
- [x] S1-M1-05 会话与 SAS 迁移 V2/V3（`PRIMARY_ID` / `SESSION_ID` 均 `VARCHAR(64)`；SAS 表 + refresh family 表）
- [x] S1-M1-06 分层与 ArchUnit（controller/job/consumer 不依赖 mapper；service 禁止 raw Map 签名）
- [x] S1-M1-07 安全基线（CSP / X-Frame-Options / Referrer-Policy / Permissions-Policy / nosniff；CSRF；host-only Cookie；绝对超时；43 字符 session id）
- [x] S1-M1-08 本地账号与邀请码（站长初始化、邀请码注册、登录 / 登出 / me / 改密；Argon2id）
- [x] S1-M1-09 会话管理（设备列表、撤销单台、撤销全部其他会话；撤销全部要求最近认证）
- [~] S1-M1-10 登录限流与锁定（当前用 `rate_limit_counters` 的数据库实现；Redis 滑动窗口待 Redis 运行环境就绪）
- [x] S1-M1-11 审计与 requestId（登录 / 失败 / 改密 / 会话撤销 / 注册 / 站长初始化；`X-Request-Id`）
- [x] S1-M1-12 前端骨架（Vue 3 / Vite 8 / TS / Pinia / 粉色 token；`vue-tsc + vite build` 通过）
- [x] S1-M1-13 登录 / 注册 / 强制改密（对接真实 API；CSRF 内存持有；登录后重取）
- [x] S1-M1-14 账户最小页（名片编辑、安全、登录设备；撤销单台 / 全部）
- [x] S1-M1-15 管理台 shell（208px 导航 + 概览 / 用户 / 应用 / 客户端 / 邀请码 / 审计 / 设置占位）
- [~] S1-M1-16 Compose 与镜像（Containerfile / compose.yaml / compose.dev.yaml 已写；本机无 Podman，未实际构建）
- [x] S1-M1-17 M1 测试（后端 7 个测试通过；前端 `vue-tsc + vite build` 通过；Playwright 3 个通过）
  - [x] CI workflow 已写（backend MySQL 8.4 service + frontend build；待首次 Actions 运行确认）
- [ ] S1-M1-18 M1 验收（S1-M2 OIDC / 管理台最小集 / demo 客户端仍待完成）

## S1-M2 进度

- [x] V4 apps / app_clients；管理端创建应用 / 客户端；secret 一次性；禁用 fail-closed
- [x] token `app_id` claim；ID token 基础 claims（name / preferred_username / email 按 scope）
- [x] consent 服务端页 + 用户「已停靠」列表 / 撤销授权
- [x] refresh token family 重用检测（旧 refresh 重放撤销整条链）
- [x] 管理端 users（搜索 / 禁用级联 / 角色 / 临时密码）
- [x] 管理端 invites（生成 / 列表 / 停用 / 删除）
- [x] 管理端 dashboard / audit / settings
- [x] 管理台前端页面接入真实 API
- [x] demo-client BFF + `docs/integration/oidc-quickstart.md`；Playwright 第三方登录通过
- [ ] MFA / TOTP（可顺延到 S2 前）
- [ ] S1 完整安全验收清单（§10.11 会话 / CSRF / CORS / CSP / OIDC / secret）
- [ ] Podman Compose 实机启动（本机未安装 Podman）

## 已验证命令

```powershell
$env:JAVA_HOME = 'C:\DEV\jdk\jdk21'
$env:Path = 'C:\DEV\jdk\jdk21\bin;' + $env:Path
.\server-java\mvnw.cmd -f server-java\pom.xml test
```

结果：`Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`。

## 手工验证（2026-12-09）

- 站长 `owner` 登录 → `/api/v1/me` 200 → 登出 204 → 再访问 `/me` 401。
- 邀请码注册 `shyfriend` → 201；登录 200；`SPRING_SESSION.PRINCIPAL_NAME` 为 user UUID，`MAX_INACTIVE_INTERVAL=604800`。
- 同一用户两个会话：设备列表 2 条；撤销另一台 204，另一台再访问 401；撤销全部其他会话 204。
- 登录后旧 CSRF token 被清除；SPA 必须重新 `GET /api/v1/csrf`。
- OIDC：`/oauth2/authorize` → `/login` → consent 页 200 → approve 302（带 code）→ `/oauth2/token` 200（access + refresh + id token）→ refresh 200（新 refresh）。
- 旧 refresh 重放返回 400 `invalid_grant`；自研 `RefreshTokenFamilyAuthorizationService` 会撤销整条 family，重放后新 refresh 也返回 400；历史表为 ROTATED / REVOKED。
- access token / ID token 均含 `app_id=demo`；ID token 含 `name` / `preferred_username` / `auth_time`。
- `/userinfo` 200，返回 `sub` / `name` / `preferred_username`。
- consent 页由服务端 Thymeleaf 渲染，复用粉色 token；表单含 `_csrf`，与 SAS 链共用 `CsrfTokenRepository`。
- 管理端：创建 app 201、创建 WEB client 201（secret 一次性、`Cache-Control: no-store`）、client 列表不再返回 secret。
- 用户端：`GET /api/v1/me/apps` 返回已停靠的 demo；`DELETE /api/v1/me/apps/demo/consent` 204；再次查询为空。
- 响应头：CSP / X-Frame-Options DENY / Referrer-Policy / Permissions-Policy / nosniff；本地无 HSTS、无 Secure Cookie（生产开启）。
- 前端：`vue-tsc + vite build` 通过；Playwright（本机 Chrome）验证登录页渲染、品牌句、邀请码入口和错误提示。
- 视觉：粉雾底 + 墨梅品牌窗 + 霓粉光点 + 绛玫瑰主按钮；截图在 `server-java/target/login2.png`（构建产物，不提交）。

## 备注

- 验证时使用临时便携 MySQL；结束后已停止进程并删除 `C:\DEV\mysql`。后续验证按 README 使用 Podman Compose 或已有 MySQL。
- 本机未下载 / 安装 Redis；登录限流当前使用数据库兜底实现，Redis 滑动窗口待运行环境就绪。
- `/oauth2/introspect`、`/oauth2/revoke` 已由 SAS 暴露，具体行为在 M2 验收。
- SAS 7.1.3 没有开箱 refresh token 重用检测的结论仍待 M2 实测；V3 已预留 `oauth2_refresh_token_history`。
