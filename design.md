# ShyID 设计文档

> 状态：Draft（已合入首轮设计评审意见），待批准
> 日期：2026-12-09
> 项目：ShyID — 独立用户系统与身份平台
> 选定架构：A 一体式模块化单体
> 部署：Podman Compose

---

## 0. 一句话

ShyID 是账号体系本身：一个账号就是「一个 ShyID」。它是独立部署的用户系统，包含账号、应用、积分、VIP；对外提供标准 OIDC / OAuth2，第三方系统可以用「ShyID 登录」。ShyID 不包含具体业务功能，只负责身份、应用接入、积分、VIP 和用户管理。

---

## 1. 目标与边界

ShyID 解决：独立于任何业务项目的账号体系（自己的库、自己的部署）；第三方系统不必重复实现注册 / 登录 / 会话；统一的应用管理、积分体系与 VIP 服务；微信 / GitHub / 通用 OIDC 等第三方登录。

### 1.1 目标

1. **独立用户系统**：ShyID 有自己的库和部署；不依赖任何业务应用；业务应用依赖 ShyID。
2. **账号**：注册 / 登录 / 资料 / 会话 / 设备管理 / 密码 / MFA。
3. **应用**：第三方系统注册、OIDC 客户端、回调地址、scopes、应用角色 / 成员、用户授权管理。
4. **积分**：通用钱包 + 流水；应用通过内部 API 发放 / 扣减 / 退款；管理员调整；对账。
5. **VIP**：套餐 / 订阅 / 到期 / 权益；充值购买（支付）；管理员授予；积分倍率、每日奖励、应用权限 / 配额、徽章。
6. **第三方登录**：
   - **出站**：ShyID 作为 OIDC Provider，第三方系统用「ShyID 登录」。
   - **入站**：用户可用微信 / GitHub / 通用 OIDC 登录 ShyID（可选）。
7. **管理台**：用户、应用、积分、VIP、卡密、会话、审计、用量统计。
8. **Podman 部署**：单应用容器 + MySQL + Redis；原生 TLS + certbot；可备份 / 升级 / 回滚。
9. **安全硬约束**：ShyID 自己的 Web 前端拿不到 token；HttpOnly Cookie；CSRF / CSP / HSTS；服务令牌只在服务端；第三方 app secret 不进前端。
10. **卡密**：管理员批量生成；用户兑换积分或激活 / 续期 VIP；一次性、可作废、可审计。

### 1.2 非目标

- 不内置具体业务功能；ShyID 只做身份、应用、积分、VIP 和用户管理。
- 不直接修改任何业务项目的代码；只提供标准协议、API、接入文档和测试客户端。
- **VIP 充值制**：会员仅通过充值（支付）或管理员授予获得，**不支持积分兑换 VIP**；支付渠道（微信支付 / 支付宝）与渠道资质在部署时配置。
- 不做多租户 SaaS；一个 ShyID 实例服务多个应用，但仍是单租户。
- 不做 SAML / CAS；只做 OIDC / OAuth2。
- 本次交付不做原生 App 客户端；Web 优先，第三方移动端可用 OIDC。

### 1.3 反目标

- 把业务逻辑塞进 ShyID，变成新的巨石。
- 应用直接读 ShyID 数据库。
- 把 ShyID 的 access token / refresh token / client secret 放进 ShyID 自己的前端。
- 把账号身份绑定到 username 或域名；换域名 / 改 ID 就要改所有接入方。
- 为了省事把第三方 app secret 或服务令牌放进前端 bundle。
- 用前端路由守卫当权限边界。

### 1.4 成功标准

- 一个第三方系统只注册 app / client / redirect URI / scopes，就能在半天内跑通「ShyID 登录」。
- 用户能注册 / 登录 / 管理会话 / 查看授权应用 / 查看积分和 VIP。
- 应用服务端能用 client credentials 查询用户、扣减 / 退款积分、读取 VIP 权益；调用幂等、可审计。
- VIP 套餐可创建、充值购买、授予、到期降级；权益在 token / API 中可读；支付回调验签、订单幂等、可对账。
- ShyID 自身前端不接触任何长期 token；安全验收全部通过。
- Podman 一键启动；备份 / 恢复 / 升级有文档。

---

## 2. 约束与技术栈

### 2.1 技术栈

- 后端：Spring Boot **4.1.x**、JDK 21、Spring Security 7、Spring Authorization Server 2.x、Spring Session JDBC、MyBatis-Plus、Flyway。
- **版本约束**：Spring Boot 3.5 的开源支持已于 2026-06-30 结束，不再接收免费安全补丁，**禁止使用**；4.0 的开源支持到 2026-12-31，也不选。Spring Boot 4.x 必须使用 `mybatis-plus-spring-boot4-starter`（3.5.13+），不能与 boot3 starter 混用。
- **S1 前置调研项**：开工前钉死 Spring Authorization Server 与 Boot 4.1 / Security 7 的实际兼容版本；确认其 refresh token 轮换 / 重用检测能力（见 4.4），不足则自研。
- 数据库：MySQL 8.4 LTS（替代原 PostgreSQL 方案）；PG 特性（jsonb / 部分唯一索引 / 函数索引）以 `json` / 生成列等价替代，成本可控。
- 前端：Vue 3 + Vite + TypeScript + Pinia + vue-router；公开页 Tailwind / 自定义样式，管理台 Naive UI（表格 / 表单 / 弹窗）。
- 构建：pnpm、Node 22；Vite 输出静态文件，Maven 打包时复制到 `src/main/resources/static`；SPA 路由回退到 `index.html`，但不得吞掉 `/api`、`/oauth2`、`/.well-known`、`/internal`、`/connect`、`/badges`；`/docks/{dockNo}` 是公开 SPA 路由，由回退机制服务；`/badges/*.svg` 由静态资源处理器显式服务（`Content-Type: image/svg+xml` + 长 `max-age` 缓存头），不走 SPA 回退。
- 认证服务器：Spring Authorization Server 提供标准 OIDC / OAuth2；不自造 token 协议。
- 会话：Spring Session JDBC，服务端存储，支持按用户列出 / 撤销会话。
- 密码哈希：Argon2id（BouncyCastle）。
- 数据库迁移：Flyway，版本化 SQL；启动时自动迁移。
- 测试：JUnit 5 + Spring Boot Test + Testcontainers MySQL + Playwright（关键流程）。

### 2.2 工程规范

- 分层：**Controller / 定时任务 / 消息消费者 → Service → Mapper**；业务代码不得直接调用 Mapper。
- 层间传参与返回使用 **Java record DTO**（请求 / 响应 / Service 入参出参）；数据库实体只在 Service 与 Mapper 之间使用，不直接返回给 Controller。
- **禁止**用 `Map<String, Object>` / `List<Map<String, Object>>` 作为业务层传参或返回类型：积分 / VIP / 支付是资金相关代码，Map 没有编译期检查，键名错误只能靠运行时发现。动态 / 扩展字段（如流水 `meta`、套餐 `benefits`）用独立的 record 或明确的 JSON 类型承载。
- SQL 不写显式提交语句；事务由 Spring 统一管理；Flyway 迁移脚本同样不写提交语句。
- 所有文件 UTF-8，不带 BOM。
- 不把密码、token、cookie、client secret 写进日志。

### 2.3 域名与访问形态

- **域名未定**。设计不绑定具体域名，一切以 `SHYID_BASE_URL` / `SHYID_ISSUER` 配置为准；下文示例统一使用 `https://id.example.com`，部署时替换为实际域名。
- ShyID 自己的 Web 会话 Cookie 为 **host-only**（绑定部署域名），不设置 `Domain` 跨域共享；第三方系统不使用 ShyID 的 Cookie，统一走 OIDC。
- 第三方系统可以在任意域名；通过 OIDC discovery / authorize / token / userinfo 接入。
- 应用服务端到 ShyID 的内部 API 走公网 HTTPS + OAuth2 client credentials，不依赖容器网络或 IP 白名单。
- 定域名 / 换域名：只改配置和 DNS，OIDC discovery 驱动；接入方改 issuer 即可。

### 2.4 命名与文案（展示名）

**账号体系叫 ShyID**；一个账号就是「一个 ShyID」。技术名（数据库 / API / OIDC scope）保持不变，展示名按下面统一。

| 概念 | 展示名 | 技术名 | 文案示例 |
| --- | --- | --- | --- |
| 账号体系 | **ShyID** | `shyid` | 「注册一个 ShyID」「登录 ShyID」 |
| 一个账号 | **一个 ShyID** / 我的 ShyID | `users` | 「我的 ShyID」 |
| 用户 | **Shy友** | `users` | 「欢迎回来，Shy友」 |
| 身份 / 资料页 | **ShyID 名片** | `users` / profile | 「编辑我的 ShyID 名片」 |
| 积分 | **光点** | `points` | 「赚光点 / 花光点」 |
| 积分余额 | **光点罐** | `point_accounts.balance` | 「我的光点罐：128」 |
| 签到 | **亮一下** | `checkin` | 「今天亮一下了吗？+5 光点」 |
| VIP | **Shine 会员** | `vip` | 「升级 Shine 会员」 |
| VIP 等级 | **微光 → 闪光 → 闪耀** | `vip_plans.level` | 免费 / 基础 / 高级 |
| 应用 | **Shy港** | `apps` | 「已停靠 3 个 Shy港」 |
| 应用授权 | **停靠** | `app_memberships` / consent | 「允许该 Shy港停靠」 |
| 卡密 | **卡密** | `cards` | 「输入卡密，兑换光点或 Shine 会员」 |
| 管理台对照 | **Shy友（用户）** / 光点（积分） / Shine 会员（VIP） / Shy港（应用） | — | 管理台可显示对照，避免运维歧义 |

**文案规则：**

- `ShyID` 大小写固定；`Shine` 首字母大写。
- 用户可见文案优先用展示名；管理台 / 接入文档首次出现时可加技术名对照。
- 第三方 OIDC 登录按钮统一为「使用 ShyID 登录」；授权页文案：「Shy港『XXX』请求访问你的 ShyID 名片」。
- 停靠徽章与验证页文案见 5.7。
- 不把「用户 / 积分 / VIP / 应用」直接用作产品名；技术文档 / 代码 / API 仍用技术名。

**品牌一句话：** ShyID：每个 Shy，都有自己的 Shine。

### 2.5 缓存、限流与 Redis

- **一次性引入 Redis**（应用容器 + MySQL + Redis，不分初版 / 后续）：
  - **缓存**：应用配置、用户资料、VIP 权益计算结果等 → Redis；进程内 Caffeine 仅作只读配置一级缓存（可选）。
  - **限流**：登录（IP + 用户名）、注册、签到、卡密兑换（用户 + IP）、VIP 订单创建（用户 + IP，防刷单占号）、内部 API（按 client）→ Redis 滑动窗口 / 令牌桶。
  - **登录失败计数与锁定** → Redis。
  - **一次性短生命周期数据**：验证码、一次性临时密码展示票据等；OAuth2 授权状态由 Spring Authorization Server 持久化在 `oauth2_authorization`，不放 Redis。
  - **分布式锁**：定时任务（VIP 到期、对账、支付对账、outbox relay）多实例互斥 → Redis 锁；数据库层仍以 `SKIP LOCKED` 为基础兜底。
- **边界（硬约束）**：
  - 会话仍用 **Spring Session JDBC**（MySQL）：可列出 / 撤销 / 审计，且 **Redis 故障不影响核心登录**。
  - Redis **不存用户、积分、VIP、订单的事实数据**；缓存可随时重建。
  - **降级策略**：Redis 不可用时，缓存 miss 回源数据库、限流退化为数据库兜底计数、定时任务退化为数据库锁；核心登录 / 积分 / VIP 事务不依赖 Redis。
- 部署：Redis 7 容器，仅容器网络可达，requirepass + AOF 持久化，数据目录挂载宿主机。

---

## 3. 总体架构

### 3.1 组件与依赖方向

```
Browser
  ├─ https://id.example.com           ShyID Web（登录 / 个人中心 / 管理台）
  │    └─ /api/v1/*, /oauth2/*       ShyID Server（同源）
  ├─ 第三方 Web / 移动端              OIDC 授权码 + PKCE
  │    └─ 跳转 id.example.com 登录
  └─ 第三方服务端                     /internal/v1/*（client credentials）
                                       │
                                       ▼
                                ShyID Server (Spring Boot)
                                       │
                              MySQL / Redis (ShyID)
```

依赖方向：

- 第三方应用 → ShyID：OIDC / OAuth2 / 内部 API。
- ShyID → 无业务应用依赖；只依赖自己的 MySQL / Redis。
- 业务数据留在应用；ShyID 只存身份、应用成员关系、积分、VIP、聚合用量。

### 3.2 模块地图

| 模块 | 职责 |
| --- | --- |
| `auth` | 本地登录、会话、OIDC Provider、入站第三方登录、MFA |
| `user` | 用户、角色、资料、邀请码、身份绑定、会话管理 |
| `app` | 应用注册、OIDC 客户端、应用成员 / 角色、授权管理、用量 |
| `points` | 积分账户、流水、规则、应用发放 / 扣减 / 退款、对账 |
| `vip` | 套餐、订阅、权益、配额、到期、支付购买 |
| `card` | 卡密批次、生成、兑换、作废、过期 |
| `admin` | 管理台 API：用户 / 应用 / 积分 / VIP / 审计 / 设置 |
| `integration` | 内部 API、Webhook（可选）、用量上报 |
| `event` | 领域事件、outbox、定时 relay、消费者 |
| `common` | 安全、错误、分页、幂等、限流、加密、审计 |

---

## 4. 账号与认证

### 4.1 角色模型

| 角色 | 权限 |
| --- | --- |
| `OWNER` | 全部管理权限；不可被删除；至少保留一个 |
| `ADMIN` | 用户 / 应用 / 积分 / VIP 管理；不能删除 OWNER |
| `USER` | 登录、个人资料、积分、VIP、授权应用；无管理权限 |

- 角色在服务端校验；前端隐藏按钮只是体验，不作为安全边界。
- 管理端接口统一 `/api/v1/admin/**`，由 Spring Security 过滤器校验角色。
- **应用内角色**：`app_memberships.role`，如 `viewer` / `member` / `admin` / 自定义；只在对应 app 生效。
- OIDC 授权时，ID Token / userinfo 只包含当前 client 所属 app 的角色，不泄露其他 app 的角色；多行并存时 `app_roles` 返回全部 ACTIVE 角色（数组）。

### 4.2 本地账号

- **站长初始化**：首次启动读取 `SHYID_OWNER_USERNAME` / `SHYID_OWNER_PASSWORD`；若密码为空，生成一次性随机密码，仅在首次初始化时输出到启动日志一次，并强制首次登录修改。这是「日志不记录密码」的唯一例外：值为随机生成、使用一次后即失效。
- **注册模式**：
  - `INVITE_ONLY`（默认）：必须邀请码。
  - `CLOSED`：仅管理员手动创建。
  - `OPEN`：开放注册（后续可加验证码 / 邮箱验证）。
  - `THIRD_PARTY_AUTO`：第三方首次登录自动建号（按 Provider 配置）。
- **用户名**：3–24 字符，字母 / 数字 / `_` / `-`；大小写不敏感唯一；保留字（admin、root、shyid、system 等）禁止。
- **密码**：10–128 字符；Argon2id（盐由算法生成）；不存明文；不写日志；修改密码后撤销其他会话。
- **登录节流**：按 IP + 用户名计数；5 次失败锁定 15 分钟（可配置；锁定只作用于该「IP + 用户名」组合，换 IP 的攻击者不会锁死其他来源上该用户的正常登录）；成功登录重置；失败不区分「用户不存在 / 密码错误」；审计。
- **找回密码**：本次交付不做邮件；管理员可生成一次性临时密码，用户首次登录必须修改；后续加邮件 / 验证码。

### 4.3 ShyID Web 会话

- 服务端会话（Spring Session JDBC），会话 ID 256 位随机（需自定义 `SessionIdGenerator`，默认为 UUID；绝对超时需自定义过期校验，Spring Session 开箱仅支持空闲超时）；Cookie 只存随机会话 ID。
- Cookie：`__Secure-SHYID_SESSION`
  - `HttpOnly`、`Secure`、`SameSite=Lax`、host-only（绑定部署域名）、`Path=/`
  - 不设 `Max-Age`（会话级 Cookie）；空闲 / 绝对超时由服务端会话判定并失效，避免固定 Max-Age 与滚动空闲超时的语义冲突
- 登录成功：旋转 session id（防会话固定）；清除旧会话；记录 IP 哈希 / UA。
- 超时：
  - 普通用户：空闲 7 天，绝对 30 天。
  - 管理员 / 站长：空闲 30 分钟，绝对 12 小时；敏感操作要求最近 15 分钟内重新认证或 TOTP。
- 会话管理：用户可查看设备列表、撤销单个 / 全部会话；管理员可强制下线。
- 登出：POST + CSRF；服务端删除会话；清 Cookie。
- 不使用 `remember-me` 持久令牌；不把会话 ID 写进 URL。

### 4.4 OIDC Provider（ShyID 作为第三方登录系统）

- **授权码 + PKCE**；公开客户端强制 PKCE，机密客户端也建议 PKCE。
- **客户端类型**：
  - 机密 Web（推荐 BFF）：服务端换 token，浏览器不接触 token。
  - 公开 SPA / 移动端：PKCE；access token 短期；refresh token 按需并轮换；要求安全存储。
  - 服务端服务：client credentials，仅访问内部 API。
- **客户端注册**：管理台创建；每个客户端绑定 `app_id`；配置 redirect URI、scopes、grant types、secret。**协议字段的唯一事实来源是 `oauth2_registered_client`**；`app_clients` 只保存 `client_id`、所属 `app_id`、客户端类型和启用状态，不复制 redirect URI / scopes，避免两份数据漂移。
- **Token**：
  - ID Token / Access Token 使用 JWT（RS256 或 ES256），JWKS 暴露公钥；支持密钥轮换。
  - Access Token 短期（5–15 分钟）；ID Token 短期；refresh token 仅在必要时启用并轮换。
  - **应用隔离 claim**：所有 access token（用户授权与 client credentials）签发时写入 `app_id` claim（取自 client 所属应用，不接受请求传入）；内部 API 以此判定调用方应用。无 `app_id` 的 token 一律拒绝。
  - **吊销语义（明确边界）**：access token 是自包含 JWT，签出后无法即时吊销。撤销授权 / 登出 / 禁用用户的即时效果是删除 `oauth2_authorization` 记录——refresh token 立即失效、`/oauth2/introspect` 返回 `inactive`；存量 access token 至多再存活一个 TTL（≤15 分钟）。需要即时生效的权限判定不依赖 access token，改走 userinfo / 内部 API。
  - **refresh token 轮换 + 重用检测**：落地前确认所选 Authorization Server 版本的实际能力（见 2.1 前置调研项），若无开箱即用的重用检测则自研——记录已签发 / 已轮换的 token 链，检测到已轮换 token 再次使用时撤销整条授权链。
  - 标准端点：见 9.4（`end_session_endpoint` 指向 `/connect/logout`）。
- **Scopes / claims**：
  - `openid`、`profile`、`email`、`points`、`vip`、`app_roles`。
  - 基础 claims：`sub`、`preferred_username`、`name`、`picture`、`email`、`email_verified`；`email` 可能为空 / 未验证，依赖方必须检查 `email_verified`，不得用未验证邮箱做账号关联。
  - VIP claims：`vip_level`、`vip_expires_at`。
  - 应用角色：`app_roles`（仅当前 app）。
  - 权益：`entitlements`（可选，按 scope）；详细配额走 API。
- **Consent**：首次授权展示应用名、scopes、请求的权限；用户可拒绝；记录 consent；用户可撤销。**所有 WEB / PUBLIC 客户端一律记录 consent**（`oauth2_authorization_consent`），不因 scope 少而跳过——consent 记录同时是应用能否操作该用户积分的依据（见 6.3）。
- **授权响应模式**：默认 `query`（标准授权码模式）；配合授权码一次性、TTL ≤60 秒、PKCE、`Referrer-Policy: no-referrer`，安全性已满足要求，且兼容所有标准 OIDC 客户端库（降低接入门槛）。对安全要求更高的应用可按 client 启用 `response_mode=form_post`，避免授权码进入 URL / 浏览器历史。
- **登出**：本地登出；RP-Initiated Logout；back-channel logout 可选。
- **安全**：state 一次性、nonce 绑定 ID Token、精确 redirect URI、禁止 implicit / 密码模式、ID Token 校验签名 / issuer / audience / exp / nonce。

### 4.5 入站第三方登录（用户登录 ShyID）

- **Provider 抽象**：
  - `AuthProvider`：`id`、`type`、`displayName`、`enabled`、`clientId`、`clientSecretCipher`、`scopes`、`authorizationUri`、`tokenUri`、`userInfoUri`、`redirectUri`。
  - 标准 OAuth2 / OIDC 使用 Spring Security OAuth2 Client + 数据库 `ClientRegistrationRepository`。
  - 微信使用专用适配器（响应格式不是标准 OIDC）：`WeChatOpenProvider` / `WeChatMpProvider` / `WeChatMiniProvider`。
- **身份表**：`user_identities` 保存 `provider` + `provider_user_id`（微信 openid / GitHub id 等）+ `union_id` + 可选 token 密文。
- **绑定规则**：
  - 已登录用户可在个人设置中绑定 / 解绑第三方身份。
  - 未登录时用第三方登录：若身份已绑定 → 直接登录；未绑定 → 按注册模式决定「自动建号」或「要求邀请码 / 绑定现有账号」。
  - 不允许仅凭相同邮箱自动合并账号（防账号接管）。
  - 解绑最后一个登录方式前必须设置密码或绑定其他身份。
- **微信注意**：
  - 网站扫码：开放平台网站应用；公众号网页授权：仅微信内浏览器；小程序：`wx.login` + `code2Session`。
  - 使用 `state` 防 CSRF；服务端校验 `state` 一次性；不信任前端传入的 openid / unionid，服务端用 code 换取；回调地址精确匹配；Provider 支持时使用 PKCE。
  - 有 unionid 时优先使用 unionid 做跨应用身份关联。
  - AppSecret 只存服务端 / 加密存储；永不进前端；管理台打码；日志脱敏。
- **Token 存储**：仅当需要调用第三方 API 时保存；AES-256-GCM 加密；密钥来自 `SHYID_ENCRYPTION_KEY`；解绑时删除并尽量远程撤销。
- **Provider 管理**：配置变更写审计；禁用 Provider 后不再接受新登录。

### 4.6 MFA

- 本次交付支持 TOTP；Passkey（WebAuthn）为后续扩展。
- 站长 / 管理员建议强制启用 TOTP；普通用户可选。
- TOTP 密钥 AES-256-GCM 加密存储；启用时生成一组一次性恢复码（约 8 个），仅展示一次；恢复码单次有效、用后作废；可重新生成（旧码作废 + 审计）。
- 敏感操作（改密码、撤销全部会话、VIP 授予、卡密批量生成）要求二次认证或最近认证。

### 4.7 账号生命周期

- 禁用：立即拒绝新登录；撤销现有会话；**同事务撤销该用户全部 OIDC 授权**（删除 `oauth2_authorization` 记录：refresh token、未消费授权码），存量 access token 按 4.4 的 TTL 语义自然失效；保留数据；审计。
- 删除：软删除 + 匿名化；`username` 置为 `deleted_<短随机后缀>`（不释放原用户名，防冒充）；撤销全部会话与 OIDC 授权；关联的 app memberships / points / VIP 处理规则明确；审计。
- refresh token 签发与刷新时校验用户 `status = ACTIVE`；用户禁用 / 删除后任何刷新请求直接拒绝。
- 用户可请求删除；管理员执行；第三方应用通过 Webhook 或内部 API 感知。

---

## 5. 应用接入

### 5.1 应用模型

| 概念 | 说明 |
| --- | --- |
| `app` | 一个接入方：第三方系统 / 自有系统 |
| `app_client` | 属于某个 app 的 OIDC / OAuth2 客户端（Web / Public / Service） |
| `app_membership` | 用户在某个 app 内的角色、状态、来源、过期时间 |
| `app_usage` | 应用上报的聚合用量事件（可选） |
| `app_webhook` | 用户 / 成员 / VIP 变更通知（可选） |

- 应用由管理员注册；不开放自助注册（后续可选）。
- **`app_id`（应用 slug）生成规则**：服务端生成，小写字母 / 数字 / `-`，3–32 字符；管理员可指定（校验格式与唯一，冲突拒绝）或留空自动生成（安全随机，撞唯一索引时重试）；创建后不可变。
- 每个应用独立 `app_id`、client、scope、audience、secret。
- 应用不能直接读 ShyID 数据库；只能通过 OIDC / 内部 API。

### 5.2 应用成员与角色

- `app_memberships`：`app_id` + `user_id` + `source` + `role` + `status` + `expires_at`；**主键 `(app_id, user_id, source)`**，同一用户在同一 app 可同时拥有 MANUAL 与 VIP 两行，互不覆盖。
- `source`：`MANUAL`（管理员）/ `DEFAULT`（应用默认角色）/ `VIP`（VIP 权益）。
- 多行并存时全部 ACTIVE 角色进入 claims（`app_roles` 数组），由应用自行取舍；ShyID 不做合并。
- VIP 权益只创建 / 更新 `source=VIP` 行；到期任务只删 `source=VIP` 且过期的行，MANUAL / DEFAULT 行不受影响。
- `apps.settings.auto_grant_role`：用户首次授权时自动授予的默认角色（`source=DEFAULT`）；可空。
- 应用管理员（可选）：`APP_ADMIN`，只管理本应用成员 / 用量，不碰平台级设置。

### 5.3 用户授权

- 首次 OIDC 授权展示 consent 页面：应用名、logo、scopes、请求的角色 / 权益。
- 用户可以查看「已授权应用」列表，撤销授权；撤销时同事务删除该用户在该应用全部客户端下的 `oauth2_authorization` 记录（refresh token、未消费授权码、consent），不再签发新 token，已签发 access token 按 4.4 的 TTL 语义自然过期。撤销后该应用对该用户的积分扣减 / 退款 / 余额查询权限同时失效（见 6.3）。
- 管理员可查看 / 强制撤销某个用户对某个应用的授权。

### 5.4 应用用量

- `app_usage_events`：`app_id`、`user_id`、`event_type`、`quantity`、`unit`、`metadata`、`idempotency_key`、`occurred_at`。
- 只接收计数 / 额度 / 时间 / 非敏感维度；不接收业务内容。
- 管理台按应用 / 用户 / 事件 / 时间聚合；应用可自行保留明细。
- 可选：用量配额与 VIP 权益结合（如 VIP 提高每应用配额）。

### 5.5 Webhook

- 事件：`user.created`、`user.disabled`、`user.deleted`、`vip.changed`、`app_membership.changed`、`payment.paid`。
- HMAC-SHA256 签名 + 时间戳 + delivery id；接收方去重；失败重试 + 死信。
- **SSRF 防护**：URL 强制 HTTPS + 域名（禁止 IP 直写）；投递前解析目标 IP，拒绝私网 / 环回 / 链路本地地址（`10/8`、`172.16/12`、`192.168/16`、`127/8`、`169.254/16`、`::1` 等）；禁用自动重定向，或重定向后逐跳重新校验；投递连接使用首次校验通过的 IP（防 DNS rebinding）。
- 应用可配置多个 Webhook；secret 加密存储；禁用后停止投递。

### 5.6 接入清单

1. 管理台创建 app，填写名称、logo、主页、类型。
2. 创建 client：类型（机密 / 公开 / 服务）、redirect URI、scopes、secret。
3. 配置应用角色 / 默认角色 / 应用权益。
4. 接入 OIDC：授权码 + PKCE、state、nonce、精确 redirect URI。
5. 服务端换 token；校验 ID Token；读取 `sub` / `app_roles` / `vip_level`。
6. 可选：内部 API 查询用户 / 扣积分 / 读 VIP 权益；用量上报。
7. 跑通登录、退出、撤销授权、会话过期；上线前做安全验收。
8. 可选：在业务系统 Footer 放置「停靠徽章」，展示 ShyID 接入身份（见 5.7）。

### 5.7 停靠徽章与停靠编号（Footer Badge）

业务系统可在 Footer 展示官方徽章 + 唯一停靠编号（类似备案号）：表明「已接入 ShyID 登录」，编号可在 ShyID 公开验证。品牌语义：该 Shy港**已停靠** ShyID。

**停靠编号（dock_no）**

- 应用创建时由 ShyID 生成，格式 `SHY-<8 位大写 Base32>`（如 `SHY-8F3KQ2MD`）；**不可变、全局唯一**，存 `apps.dock_no`；安全随机生成，撞唯一索引时重试（概率可忽略）。
- 仅表示「该应用已在 ShyID 注册」，不代表官方背书业务内容；应用停用（DISABLED）后验证页显示「已离港」，编号不回收、不复用。

**素材与引用**

- 按应用渲染的静态 SVG（编号不可变，可长缓存）：`/badges/{dockNo}/docked-light.svg`（默认）/ `docked-dark.svg`；内容为光点 / Shine 图形 + 「**ShyID 已停靠**」+「No.SHY-XXXXXXXX」；比例约 220×28。
- 引用：`<a href="https://<部署域名>/docks/{dockNo}" target="_blank" rel="noopener"><img src="https://<部署域名>/badges/{dockNo}/docked-light.svg" alt="ShyID 已停靠 No.{dockNo}" height="28"></a>`；`<img>` 无 CORS / Cookie，可长 max-age 缓存；不做动态数据。
- 管理台应用详情页提供预览 + 一键复制引用代码；可按主题切换 light / dark。

**验证页与规范**

- `GET /docks/{dockNo}`（公开 SPA，数据来自 `GET /api/v1/docks/{dockNo}`）：展示应用名 / logo / 主页 / 停靠时间 / 状态；仅 ACTIVE 可见，其余统一显示「编号无效或已离港」；固定说明「该编号由 ShyID 签发，仅表示技术接入，不代表 ShyID 对业务内容的认可」；接口按 IP 限流，管理台可关闭徽章展示（默认开）。
- 不得修改 / 裁切 / 变形徽章；`alt` 固定「ShyID 已停靠 No.<dock_no>」；必须链接到对应验证页；徽章与编号**不作为接入状态的证明**，权威来源是 OIDC 集成本身。

---

## 6. 积分系统

### 6.1 模型

- **全局钱包**：每个用户一个余额；流水带 `app_id` 标识来源 / 去向。
- **不可变流水**：所有变更写 `point_transactions`；余额是缓存，需可对账。
- **不允许负数**；条件更新 + 行锁。
- **幂等**：发放 / 扣减 / 退款都带唯一 `idempotency_key`。唯一性范围是 **应用内唯一**（`unique (idem_scope, idempotency_key)`，`idem_scope = ifnull(app_id, '')`），不是全局唯一——否则不同应用各自生成的键可能相撞，撞了会把别的应用的结果返回出去。平台自身产生的流水（签到、管理员调整）`app_id` 为空，同属一个 `idem_scope`。
- **幂等重放的参数校验**：同一幂等键再次请求时，必须比对 `user_id`、金额、类型与原流水；不一致直接拒绝（`409 idempotency_conflict`），不得返回原结果。

### 6.2 规则

- 获取：注册奖励、每日签到、管理员调整、应用调用内部 API 发放、卡密兑换、VIP 倍率。
- 每日签到（亮一下）：幂等键写入 `point_transactions.idempotency_key` 唯一约束，天然防并发重复签到；日期按 `Asia/Shanghai` 切日。基础奖励键 `checkin:{user_id}:{yyyy-MM-dd}:base`；VIP 额外奖励为独立流水，键 `checkin:{user_id}:{yyyy-MM-dd}:vip`，资格以签到事务开始时的 VIP 状态为准。
- 消费：应用调用内部 API 扣减；金额由应用请求 + ShyID 规则校验（单笔上限 / 每日上限）。
- 退款：应用调用内部 API 退款；**必须关联原扣减流水**（`ref_type=APP`、`ref_id=原流水 ID`）；支持多次部分退款，累计退款额不得超过原扣减额（退款事务内 `SELECT ... FOR UPDATE` 锁定原流水后复核累计额，防并发超退，超出拒绝）；幂等键 `refund:{原流水ID}:{请求ID}`（每次退款请求唯一）。
- 兑换 VIP：已移除。会员不支持积分兑换，仅通过充值购买（7.3）或管理员授予。
- 过期：本次交付不做；如启用，定时任务按批次扣减并写流水（开放问题）。
- VIP 倍率：应用发放积分时，ShyID 按用户当前 VIP 倍率计算实际入账；流水 `meta` 记录原始值 / 倍率 / 实发值，可事后复核。

### 6.3 应用接入

- 应用服务端用 client credentials 获取 token，scope `internal.points.award` / `internal.points.spend` / `internal.points.refund` / `internal.points.read`。
- `app_id` 从 token 的 `app_id` claim 取，不接受请求体伪造；`user_id` 由应用传入。
- **扣减必须基于用户授权（硬约束）**：`spend` / `refund` / 余额查询要求该用户对该应用存在**有效授权**——`oauth2_authorization_consent` 中有该用户对该应用任一客户端的记录。没有有效授权时返回 `403 user_not_authorized` 并审计。应用不能因为拿到 `internal.points.spend` scope 就扣任意用户的积分。
  - 用户撤销授权（5.3）后，上述权限立即失效；用户重新授权后恢复。
  - 没有任何 OIDC 登录环节的纯服务型应用，由管理员显式开启 `apps.settings.api.allow_unauthorized`（默认 `false`，仅 `FIRST_PARTY` 可开，修改写审计）；开启即表示该应用被信任，可操作任意用户积分并读取用户 / VIP 信息（覆盖 `user.read` / `vip.read`，见 9.5）。
- `award`（发放）不要求有效授权，只受 scope 与限流约束。
- 扣减金额受应用规则限制（单笔 / 每日 / 每分钟）；超限拒绝 + 审计。
- 所有调用幂等；重复请求返回同一结果（幂等键按应用隔离、重放校验参数，见 6.1）。
- 应用不能直接改余额；只能走内部 API。

### 6.4 管理

- 管理台查看用户余额 / 流水；手动调整（必填原因）要求 `Idempotency-Key`，幂等键 `adjust:{operator_id}:{Idempotency-Key}`，防重复提交双计；审计。
- 规则配置：注册奖励、签到奖励、应用消费上限、VIP 倍率。
- 对账任务：账户余额 vs 流水累计；异常告警；人工修复需审计。
- 报表：按应用 / 时间 / 类型聚合发放 / 消费 / 退款。

---

## 7. VIP、支付与卡密

### 7.1 套餐

- 套餐由管理员创建 / 修改 / 停用；停用不影响已生效订阅到期。
- 权益示例：
  - `pointsMultiplier`：积分倍率。
  - `dailyCheckinBonus`：每日签到额外积分。
  - `badge`：徽章 / 标识。
  - `supportLevel`：支持优先级（展示用）。
  - `appEntitlements`：按 `app_id` 配置角色 / 配额，如 `{"some-app":{"role":"pro","quotas":{"apiCallsPerDay":1000}}}`。

### 7.2 订阅

- 同一用户同时最多一个 ACTIVE 订阅（部分唯一索引）。
- 授予 / 延长 / 升级 / 取消 / 到期：
  - 管理员授予：指定套餐 / 时长 / 来源。
  - 支付购买：见 7.3；回调验签 + 订单幂等后创建 / 延长订阅。
  - 升级：结束旧订阅，创建新订阅；按规则折算或直接覆盖（开放问题）。
  - 取消：立即或到期取消；退款规则见 7.3 的支付默认规则（手动取消不自动退款）。
  - 到期任务：定时扫描过期订阅，标记 EXPIRED，撤销来源为 VIP 的应用成员 / 权益。
- 历史保留；审计。

### 7.3 支付购买 VIP（充值制）

- 套餐配置 `price_cents` / `currency`；`price_cents > 0` 才开放购买。
- **购买流程**：
  1. 用户选择套餐 → `POST /api/v1/vip/orders` 创建订单（`CREATED`），生成唯一 `order_no`。
  2. 服务端通过 `PaymentProvider` 抽象调用支付渠道（微信支付 / 支付宝），返回支付参数（扫码链接 / JSAPI 参数等）。
  3. 用户完成支付 → 渠道回调 `POST /api/v1/payments/notify/{channel}`（支付与退款通知共用端点，按报文类型分发）。
  4. 支付回调处理：**验签** → 渠道单号幂等 → 事务内：订单置 `PAID` → 创建 / 延长订阅 → 写审计 + outbox 事件（`payment.paid` / `vip.changed`）。
  5. 回调失败：依赖渠道重试 + 定时对账兜底（拉渠道账单核对订单状态，差异告警）。
- **订单状态机（完整转移）**：`CREATED → PAID / CLOSED`；`CLOSED → PAID`（关单后到账重开，见下）；`PAID → REFUNDING`；`REFUNDING → PARTIALLY_REFUNDED / REFUNDED / PAID`（全部退款单失败则回到 `PAID`）；`PARTIALLY_REFUNDED → REFUNDING`。`REFUNDING` = 存在处理中的退款单；`REFUNDED` = 累计退款额等于订单金额；`PARTIALLY_REFUNDED` = 有成功退款但未退满。
- **关单与到账竞态**：关单窗口必须小于渠道预支付有效期（微信扫码 / JSAPI 约 2 小时，按渠道配置）；定时关单只关 `CREATED` 订单。若关单后收到支付成功回调（钱已扣）：默认将订单重开为 `PAID` 并正常创建订阅（渠道支持时），否则自动原路退款 + 差异告警；两种分支均写审计与事件。
- **退款（异步）**：管理员发起 → 创建退款单（`payment_refunds`，`PROCESSING`，订单置 `REFUNDING`）→ 调渠道退款 API → 渠道异步退款回调 → 退款单置 `SUCCESS / FAILED` → 按订单状态机重新判定订单状态。创建退款单的事务内 `SELECT ... FOR UPDATE` 锁定订单并复核累计退款额 ≤ 订单金额（防并发部分退款超退），超出拒绝。退款回调丢失时，对账任务定期主动查询渠道退款单状态兜底。
- **支付默认规则（评审时补的默认值，尚未经业务确认；须在 S5 支付切片开工前拍板，见开放问题 2）**：
  - **重复购买**：已有 ACTIVE 订阅且购买同一套餐 → 到期时间顺延 `duration_days`；购买**不同**套餐 → 拒绝下单（`409 active_subscription_conflict`）。升级折算规则未定之前不收这笔钱，升级由管理员处理。
  - **到账时订阅冲突（竞态兜底）**：下单校验只在下单时生效；支付回调入账事务内须重新校验当前订阅状态——同套餐 ACTIVE → 顺延；不同套餐 ACTIVE（下单后经管理员授予 / 卡密兑换产生）→ 自动原路全额退款 + 差异告警 + 审计，不得只拒绝入账留下已扣款的死单。
  - **回调金额不一致**：渠道回调的金额 / 币种与订单不一致 → 不入账、订单不置 `PAID`、回调落表、告警并转人工处理。
  - **全额退款**（累计 = 订单金额）：对应订阅立即置 `CANCELLED`，同事务撤销 `source=VIP` 的应用成员行。
  - **部分退款**：默认**不取消订阅**（视为协商补偿）；管理员发起退款时可勾选「同时取消订阅」。
  - **管理员手动取消订阅**不自动触发退款；是否退款由管理员另行发起。
- **回调报文**：所有回调（含重复 / 失败 / 关单后到账）全量写入 `payment_callbacks`，不覆盖，作为对账与排障依据。
- **安全**：金额以服务端创建的订单为准，不信任回调外输入；回调端点按渠道验签、不纳入会话 / CSRF 体系；支付幂等 `(channel, channel_trade_no)`、退款幂等 `(channel, channel_refund_no)`。
- 渠道资质（商户号 / 密钥 / 证书）在部署时配置，未配置的渠道在下单时不可选。

### 7.4 卡密（兑换积分 / 激活 VIP）

- **类型**：
  - `POINTS` 光点卡：固定积分面额，兑换后直接入账；**不叠加 VIP 倍率**。
  - `VIP` 会员卡：指定 `plan_id` + `duration_days`，兑换后创建 / 延长订阅，来源 `CARD`。
- **生成（管理员）**：
  - 批量生成：选择类型、积分面额或 VIP 套餐、数量（1–1000，可配置）、有效期（可空）、备注；VIP 卡生成时校验套餐存在且启用；批次与卡密在同一事务写入；支持 `Idempotency-Key` 防止重试产生重复批次。
  - 卡密格式为随机 UUID v4（小写 hex，36 字符含连字符，如 `a3f5c9e2-7b41-4d86-9c2f-5e8a1b0d4f37`；安全随机生成，约 122 bit 熵）。入库只存 `code_hash`（SHA-256）与 `code_prefix`；**明文只在生成响应返回一次**（`Cache-Control: no-store`），不落库、不写日志，管理台一次性下载 CSV。
  - 生成、作废写审计；批量生成属于敏感操作，要求最近认证 / TOTP。
- **兑换（用户）**：
  - `POST /api/v1/cards/redeem`，登录 + CSRF + 限流；服务端规范化卡密（去连字符、hex 统一小写）、哈希查找、事务内 `SELECT ... FOR UPDATE` 校验 `status=ACTIVE` 且未过期，随后置 `REDEEMED`。
  - 积分卡：写 `point_transactions`（`type=EARN`、`source=CARD`、`ref_type=CARD`、`ref_id=card.id`、幂等键 `card:{card.id}`），更新余额；流水 `meta` 记录批次 / 卡密前缀。
  - VIP 卡：无 ACTIVE 订阅则创建（`source=CARD`）；同套餐 ACTIVE 则顺延 `duration_days`（不改原来源）；不同套餐 ACTIVE 拒绝（`409 active_subscription_conflict`，与支付默认规则一致）；同步 `source=VIP` 应用成员；发 `vip.changed` 事件。
  - 幂等：同一用户重复提交同一卡密返回原结果（不重复入账）；其他用户兑换已使用卡密返回 `409 card_already_redeemed`；无效 / 作废 / 过期统一返回 `card_invalid`，不泄露卡密是否存在。
  - 兑换成功 / 失败写审计；失败按 IP + 用户限流，防枚举。
- **边界**：卡密模块只负责批次 / 卡密状态与兑换校验；积分入账调用 points Service，VIP 开通 / 顺延调用 vip Service，不直接写账户 / 订阅表。
- **状态与作废**：
  - `ACTIVE / REDEEMED / DISABLED / EXPIRED`；只有 ACTIVE 可兑换。
  - 管理员可作废单张或整批未使用卡密；已兑换不可撤销（需通过积分调整 / VIP 取消单独处理）。
  - 过期任务将超过 `expires_at` 的 ACTIVE 卡置为 EXPIRED；兑换时也做惰性校验。
- **管理台**：批次列表 / 详情（生成数量、已兑换 / 未使用 / 作废 / 过期）、卡密列表（按批次 / 状态 / 类型 / 兑换人筛选）、作废；卡密明文不可再次查看。
- **限制**：积分卡面额、VIP 套餐 / 时长、批次数量、有效期均为白名单 / 上限校验；管理台只暴露允许的档位（开放问题 12 / 13）；套餐停用只影响新卡生成，已发出的卡仍可兑换。

---

## 8. 数据模型（MySQL 建模约定）

> 所有表由 Flyway 管理（MySQL 方言）；SQL 不写显式提交语句；字符集 `utf8mb4`、排序规则 `utf8mb4_0900_ai_ci`。

**类型映射约定**（下文表结构沿用概念类型，按此映射落地）：

| 概念类型 | MySQL 实现 |
| --- | --- |
| `uuid` | `char(36)`，应用生成 UUID；量大时可优化为 `binary(16)` |
| `bigserial` | `bigint` + `auto_increment` |
| `timestamptz` | `datetime(6)`，统一存 UTC（JDBC 连接固定 UTC 时区，如 `connectionTimeZone=UTC`） |
| `jsonb` | `json`（settings / benefits / payload 等数据量小，无索引需求） |
| `boolean` | `tinyint(1)` |

### 8.1 用户与身份

**users**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `uuid` PK | 不可变内部 ID；OIDC `sub` |
| `username` | `varchar(32)` | 唯一（`lower(username)` 唯一索引） |
| `display_name` | `varchar(32)` | 可改 |
| `password_hash` | `varchar(255)` | Argon2id；第三方-only 用户可为空 |
| `must_change_password` | `tinyint(1)` | 首次登录 / 管理员临时密码后强制改密；默认 0 |
| `email` | `varchar(255)` | 可选；本期只读（无邮箱验证能力，仅管理员录入，不提供用户端写路径）；不用于自动合并 |
| `email_verified` | `boolean` | 默认 false |
| `role` | `varchar(16)` | OWNER / ADMIN / USER |
| `status` | `varchar(16)` | ACTIVE / DISABLED / DELETED |
| `avatar_url` | `varchar(512)` | 可选；外链 |
| `bio` | `varchar(280)` | 可选 |
| `created_at` / `updated_at` | `timestamptz` | |
| `last_login_at` | `timestamptz` | 可空 |

索引：`username_lower` 生成列（`generated always as (lower(username))`）+ 唯一索引；`(role)`、`(status)`。

**user_identities**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `bigserial` PK | |
| `user_id` | `uuid` FK → users | |
| `provider` | `varchar(32)` | github / google / oidc:<id> / wechat_open / wechat_mp / wechat_mini |
| `provider_user_id` | `varchar(128)` | openid / GitHub id 等 |
| `union_id` | `varchar(128)` | 微信 unionid，可空 |
| `display_name` | `varchar(64)` | 第三方昵称快照 |
| `avatar_url` | `varchar(512)` | 第三方头像快照 |
| `access_token_cipher` | `text` | 可选，AES-GCM |
| `refresh_token_cipher` | `text` | 可选，AES-GCM |
| `token_expires_at` | `timestamptz` | 可空 |
| `created_at` / `updated_at` | `timestamptz` | |

唯一：`(provider, provider_user_id)`；索引 `(user_id)`、`(union_id)`。

**invites**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `code_hash` | `varchar(64)` PK | SHA-256；创建时只返回一次明文 |
| `created_by` | `uuid` FK → users | |
| `max_uses` | `int` | 默认 1 |
| `used_count` | `int` | 默认 0 |
| `expires_at` | `timestamptz` | 可空 |
| `disabled` | `boolean` | 默认 false |
| `created_at` | `timestamptz` | |

**user_mfa**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `user_id` | `char(36)` PK FK → users | 一个用户一套 TOTP |
| `secret_cipher` | `text` | TOTP 密钥，AES-256-GCM |
| `enabled` | `tinyint(1)` | 默认 0（进入 setup 流程即建行） |
| `enabled_at` | `timestamptz` | 可空 |
| `created_at` / `updated_at` | `timestamptz` | |

**mfa_recovery_codes**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `bigint auto_increment` PK | |
| `user_id` | `char(36)` FK → users | |
| `code_hash` | `varchar(64)` | SHA-256；明文仅生成时展示一次 |
| `used_at` | `timestamptz` | 可空；单次有效、用后作废 |

唯一：`(user_id, code_hash)`；索引 `(user_id, used_at)`。

### 8.2 会话与 OIDC

- **Spring Session JDBC**：`spring_session`、`spring_session_attributes`；通过 `FindByIndexNameSessionRepository` 按用户列出 / 撤销。
- **Spring Authorization Server JDBC**：
  - `oauth2_registered_client`
  - `oauth2_authorization`
  - `oauth2_authorization_consent`
- 客户端 secret 使用 `{bcrypt}` 哈希；管理台只在创建 / 轮换时显示一次明文。

### 8.3 应用

**apps**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `varchar(32)` PK | 应用 slug；生成规则见 5.1（小写字母 / 数字 / `-`，3–32 字符，创建后不可变） |
| `dock_no` | `varchar(16)` | 停靠编号；创建时安全随机生成（`SHY-` + 8 位 Base32），不可变，唯一 |
| `name` | `varchar(64)` | 显示名 |
| `description` | `varchar(512)` | 可选 |
| `logo_url` | `varchar(512)` | 可选 |
| `homepage_url` | `varchar(512)` | 可选 |
| `type` | `varchar(16)` | FIRST_PARTY / THIRD_PARTY / SERVICE |
| `status` | `varchar(16)` | ACTIVE / DISABLED |
| `settings` | `jsonb` | auto_grant_role、允许的 Provider、积分规则等 |
| `created_at` / `updated_at` | `timestamptz` | |

唯一：`(dock_no)`；索引 `(status)`。

**app_clients**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `bigserial` PK | |
| `app_id` | `varchar(32)` FK → apps | |
| `client_id` | `varchar(100)` | 对应 `oauth2_registered_client.client_id` |
| `kind` | `varchar(16)` | WEB / PUBLIC / SERVICE |
| `enabled` | `boolean` | |
| `created_at` | `timestamptz` | |

唯一：`(client_id)`；索引 `(app_id)`。

`app_clients` 不保存 redirect URI / scopes / grant types——这些协议字段只存在于 `oauth2_registered_client`（唯一事实来源，见 4.4）。

**app_memberships**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `app_id` | `varchar(32)` FK → apps | |
| `user_id` | `uuid` FK → users | |
| `role` | `varchar(32)` | viewer / member / admin / 自定义 |
| `status` | `varchar(16)` | ACTIVE / DISABLED |
| `source` | `varchar(16)` | MANUAL / DEFAULT / VIP |
| `expires_at` | `timestamptz` | 可空；VIP 来源用 |
| `granted_by` | `uuid` | 可空 |
| `created_at` / `updated_at` | `timestamptz` | |

主键：`(app_id, user_id, source)`；索引 `(user_id)`、`(source, expires_at)`。

**app_usage_events**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `bigserial` PK | |
| `app_id` | `varchar(32)` FK → apps | |
| `user_id` | `uuid` FK → users | 必填；匿名统计留在应用侧 |
| `event_type` | `varchar(64)` | 应用定义的事件 |
| `quantity` | `bigint` | 默认 1 |
| `unit` | `varchar(16)` | count / point / call 等 |
| `metadata` | `jsonb` | 只放非敏感计数维度 |
| `idempotency_key` | `varchar(128)` | 应用侧唯一 |
| `occurred_at` | `timestamptz` | |
| `created_at` | `timestamptz` | |

唯一：`(app_id, idempotency_key)`；索引 `(app_id, user_id, occurred_at)`、`(app_id, event_type, occurred_at)`。

**app_usage_daily**

`app_id`、`day date`、`event_type`、`user_id`、`count bigint`、`sum_quantity numeric`；主键 `(app_id, day, event_type, user_id)`；由定时任务 / 事件消费聚合。

**app_webhooks**

`id bigserial`、`app_id`、`url`、`secret_cipher`、`events text`、`enabled boolean`、`created_at`。
**webhook_deliveries**：`id`、`webhook_id`、`event_id`、`payload jsonb`、`status`、`attempts`、`next_retry_at`、`last_error`、`created_at`。

### 8.4 积分

**point_accounts**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `user_id` | `uuid` PK FK → users | |
| `balance` | `bigint` | `check (balance >= 0)`（MySQL 8.0.16+ 强制执行）；变更使用条件更新 + 行锁 |
| `updated_at` | `timestamptz` | |

**point_transactions**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `bigserial` PK | |
| `user_id` | `uuid` FK → users | |
| `app_id` | `varchar(32)` | 来源 / 去向应用；管理员调整可空 |
| `delta` | `bigint` | 正数入账，负数出账 |
| `type` | `varchar(32)` | EARN / SPEND / REFUND / ADJUST / EXPIRE |
| `source` | `varchar(32)` | SIGNUP / CHECKIN / ADMIN / APP / CARD / VIP_MULTIPLIER |
| `ref_type` | `varchar(32)` | APP / VIP / ADMIN / APP_EVENT / CARD |
| `ref_id` | `varchar(128)` | 业务 ID |
| `idempotency_key` | `varchar(128)` | 应用内唯一，见下方索引 |
| `idem_scope` | `varchar(32)` | 生成列 `ifnull(app_id, '')`；幂等键隔离维度 |
| `note` | `varchar(255)` | 管理调整原因 / 说明 |
| `balance_after` | `bigint` | 流水后余额 |
| `meta` | `jsonb` | 扩展信息：原始值 / VIP 倍率 / 实发值等 |
| `created_at` | `timestamptz` | |

索引：`unique (idem_scope, idempotency_key)`（`app_id` 可空，含 NULL 的复合唯一索引不生效，所以用生成列 `idem_scope`）、`(user_id, created_at desc)`、`(app_id, created_at desc)`、`(ref_type, ref_id)`。

**积分规则存储**：本次交付不单独建 `point_rules` 表。全局规则（注册奖励、签到奖励、默认消费上限）存 `settings` 表；应用级规则（单笔 / 每日 / 每分钟消费上限、倍率开关）存 `apps.settings`。规则键固定，由服务端校验；管理台只暴露白名单内的键。

### 8.5 VIP

**vip_plans**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `varchar(32)` PK | 套餐编码 |
| `name` | `varchar(64)` | 显示名 |
| `level` | `int` | 等级，用于比较 / 升级 |
| `description` | `varchar(512)` | 可选 |
| `duration_days` | `int` | 默认时长 |
| `price_cents` | `bigint` | 售价（分）；0 = 不开放购买（仅授予） |
| `currency` | `varchar(8)` | 默认 `CNY` |
| `benefits` | `jsonb` | 积分倍率、签到奖励、徽章等 |
| `app_entitlements` | `jsonb` | 按 app 的角色 / 配额 |
| `active` | `boolean` | |
| `sort` | `int` | |
| `created_at` / `updated_at` | `timestamptz` | |

**user_vip_subscriptions**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `bigserial` PK | |
| `user_id` | `uuid` FK → users | |
| `plan_id` | `varchar(32)` FK → vip_plans | |
| `status` | `varchar(16)` | ACTIVE / EXPIRED / CANCELLED |
| `source` | `varchar(16)` | ADMIN（管理员授予）/ PAYMENT（支付购买）/ GIFT（运营活动赠送，管理员录入）/ CARD（卡密兑换） |
| `started_at` | `timestamptz` | |
| `expires_at` | `timestamptz` | |
| `auto_renew` | `boolean` | 预留 |
| `created_at` / `updated_at` | `timestamptz` | |

部分唯一索引用生成列：`active_uniq` 生成列（`generated always as (if(status = 'ACTIVE', 1, null))`）+ `unique (user_id, active_uniq)`；索引 `(status, expires_at)`。

**payment_orders**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `char(36)` PK | 订单 ID |
| `order_no` | `varchar(32)` | 业务订单号，传给渠道；唯一 |
| `user_id` | `char(36)` FK → users | |
| `plan_id` | `varchar(32)` FK → vip_plans | 购买时的套餐；金额以 `amount_cents` 为准 |
| `amount_cents` | `bigint` | 订单金额（分）；以服务端为准 |
| `currency` | `varchar(8)` | |
| `channel` | `varchar(16)` | WECHAT / ALIPAY |
| `channel_trade_no` | `varchar(64)` | 渠道单号；回调幂等依据 |
| `status` | `varchar(24)` | CREATED / PAID / CLOSED / REFUNDING / PARTIALLY_REFUNDED / REFUNDED（状态机见 7.3） |
| `paid_at` | `timestamptz` | 可空 |
| `created_at` / `updated_at` | `timestamptz` | |

唯一：`(order_no)`、`(channel, channel_trade_no)`（`channel_trade_no` 创建时为 NULL，MySQL 唯一索引对 NULL 不约束、支付成功回填后生效——预期行为，勿改为强制非空）；索引 `(user_id, created_at)`、`(status, created_at)`。

**payment_refunds**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `char(36)` PK | |
| `order_id` | `char(36)` FK → payment_orders | |
| `refund_no` | `varchar(32)` | 退款单号，唯一 |
| `amount_cents` | `bigint` | 退款金额（分）；支持部分退款，累计 ≤ 订单金额 |
| `channel_refund_no` | `varchar(64)` | 渠道退款单号；回调幂等依据 |
| `status` | `varchar(16)` | PROCESSING / SUCCESS / FAILED |
| `reason` | `varchar(255)` | 管理员填写 |
| `created_at` / `updated_at` | `timestamptz` | |

唯一：`(refund_no)`、`(channel_refund_no)`；索引 `(order_id)`、`(status)`。

**payment_callbacks**

`id bigserial`、`channel varchar(16)`、`type varchar(16)`（PAY / REFUND）、`channel_trade_no varchar(64)`、`payload jsonb`（脱敏）、`process_status varchar(16)`（HANDLED / IGNORED / FAILED）、`error varchar(512)`、`created_at`。索引 `(channel, channel_trade_no, created_at)`。所有回调（含重复 / 失败 / 关单后到账）落表，不覆盖。

### 8.6 卡密

**card_batches**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `bigserial` PK | |
| `batch_no` | `varchar(32)` | 批次号；唯一 |
| `type` | `varchar(16)` | POINTS / VIP |
| `points_amount` | `bigint` | POINTS 面额；可空 |
| `plan_id` | `varchar(32)` FK → vip_plans | VIP 套餐；可空 |
| `duration_days` | `int` | VIP 时长；可空 |
| `quantity` | `int` | 生成数量 |
| `expires_at` | `timestamptz` | 卡密有效期；可空 |
| `note` | `varchar(255)` | 备注 |
| `created_by` | `uuid` FK → users | |
| `created_at` | `timestamptz` | |

**cards**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `bigserial` PK | |
| `batch_id` | `bigint` FK → card_batches | |
| `code_hash` | `char(64)` | SHA-256（规范化后 UUID）；唯一 |
| `code_prefix` | `varchar(16)` | 管理台展示用（卡密前几位） |
| `type` | `varchar(16)` | POINTS / VIP |
| `points_amount` | `bigint` | 可空 |
| `plan_id` | `varchar(32)` FK → vip_plans | 可空 |
| `duration_days` | `int` | 可空 |
| `status` | `varchar(16)` | ACTIVE / REDEEMED / DISABLED / EXPIRED |
| `expires_at` | `timestamptz` | 可空 |
| `redeemed_by` | `uuid` FK → users | 可空 |
| `redeemed_at` | `timestamptz` | 可空 |
| `redeem_ref` | `varchar(128)` | 积分流水 / 订阅 ID |
| `created_at` / `updated_at` | `timestamptz` | |

唯一：`(code_hash)`；索引 `(batch_id)`、`(status, expires_at)`、`(redeemed_by, redeemed_at)`。

### 8.7 设置与审计

**settings**：`key varchar(64) PK`、`value jsonb`、`updated_by`、`updated_at`。存注册模式、积分默认规则、VIP 默认值等。

**audit_logs**：`id bigserial`、`actor_user_id uuid`、`action varchar(64)`、`target_type varchar(32)`、`target_id varchar(128)`、`detail jsonb`、`ip_hash varchar(64)`、`created_at timestamptz`。索引 `(actor_user_id, created_at desc)`、`(action, created_at desc)`。

### 8.8 事件 outbox

**outbox_events**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `id` | `bigserial` PK | |
| `event_id` | `uuid` | 事件唯一 ID；消费者去重 |
| `aggregate_type` | `varchar(32)` | USER / POINTS / VIP / APP |
| `aggregate_id` | `varchar(128)` | 聚合根 ID |
| `event_type` | `varchar(64)` | user.created / points.changed / vip.expired 等 |
| `payload` | `jsonb` | 事件数据；不含密码 / token / secret |
| `status` | `varchar(16)` | PENDING / PUBLISHED / FAILED |
| `attempts` | `int` | 默认 0 |
| `next_retry_at` | `timestamptz` | 可空 |
| `created_at` / `published_at` | `timestamptz` | |

索引：`unique (event_id)`、`(status, next_retry_at)`、`(aggregate_type, aggregate_id)`。

领域事件：用户注册 / 禁用 / 删除、积分变动、VIP 授予 / 到期、支付完成、应用成员变更、Webhook 投递。业务事务内写 `outbox_events`；定时 relay 使用 `SELECT ... FOR UPDATE SKIP LOCKED` 读取 `PENDING` 事件；消费者按 `event_id` 幂等，失败重试 + 死信 / 告警；核心登录 / 积分 / VIP 不依赖 MQ。

---

## 9. API 设计

### 9.1 约定

- 统一前缀 `/api/v1`；OIDC 标准端点在根路径；内部 API `/internal/v1`。
- 破坏性变更新增 `/api/v2`；旧版本保留至少 6 个月。
- 请求 / 响应 JSON；错误格式：
  ```json
  { "error": "insufficient_points", "message": "积分不足", "requestId": "..." }
  ```
- 认证方式：
  - ShyID Web：HttpOnly 会话 Cookie。
  - 第三方 OIDC：授权码 + PKCE / client credentials。
  - 内部服务：client credentials JWT + scope 校验。
- 状态变更：CSRF token；幂等接口支持 `Idempotency-Key`。
- 分页：`page` / `pageSize` / `total`。
- 不返回 token 给 ShyID 自己的前端（OIDC token 端点供第三方客户端使用，且仅服务端 / PKCE 客户端）。

### 9.2 用户 API

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/v1/csrf` | 获取 CSRF token |
| GET | `/api/v1/docks/{dockNo}` | 公开：停靠编号验证（应用名 / logo / 状态 / 停靠时间）；无需登录，按 IP 限流 |
| POST | `/api/v1/auth/login` | 用户名 + 密码登录 |
| POST | `/api/v1/auth/logout` | 登出；CSRF 保护 |
| GET | `/api/v1/me` | 当前用户 + 全局角色 |
| PATCH | `/api/v1/me` | 编辑资料（显示名 / 头像 / 简介）；`email` 本期只读（见 8.1） |
| POST | `/api/v1/me/password` | 修改密码；撤销其他会话 |
| POST | `/api/v1/me/mfa/setup` | 生成 TOTP 密钥 + 二维码 |
| POST | `/api/v1/me/mfa/enable` | 校验验证码并启用 TOTP；返回一次性恢复码 |
| DELETE | `/api/v1/me/mfa` | 关闭 TOTP（需密码 + 当前验证码） |
| POST | `/api/v1/me/mfa/recovery-codes` | 重新生成恢复码（旧码作废） |
| POST | `/api/v1/auth/register` | 邀请码注册 |
| GET | `/api/v1/auth/providers` | 可用的第三方登录方式 |
| GET | `/api/v1/auth/{provider}/start` | 入站第三方登录入口；`intent=link` 时为绑定流程（需已登录） |
| GET | `/api/v1/auth/{provider}/callback` | 入站第三方回调 |
| GET | `/api/v1/me/apps` | 我可访问的应用 + 应用角色 / 权益 |
| DELETE | `/api/v1/me/apps/{appId}/consent` | 撤销对某应用的授权 |
| GET | `/api/v1/me/vip` | 当前 VIP |
| GET | `/api/v1/me/entitlements` | 全局 / 按应用权益 |
| POST | `/api/v1/vip/orders` | 创建 VIP 购买订单（充值；限流防刷单） |
| GET | `/api/v1/vip/orders` | 我的订单列表 |
| POST | `/api/v1/payments/notify/{channel}` | 支付回调（渠道服务端调用；验签、不纳入 CSRF） |
| GET | `/api/v1/points/me` | 我的积分余额 |
| GET | `/api/v1/points/transactions` | 我的积分流水 |
| POST | `/api/v1/points/checkin` | 每日签到 |
| POST | `/api/v1/cards/redeem` | 兑换卡密（光点 / VIP） |
| GET | `/api/v1/me/cards` | 我的卡密兑换记录 |
| GET | `/api/v1/sessions` | 我的登录设备 |
| DELETE | `/api/v1/sessions/{id}` | 撤销某个会话 |
| POST | `/api/v1/sessions/revoke-all` | 撤销全部其他会话 |
| GET | `/api/v1/me/identities` | 已绑定的第三方身份 |
| DELETE | `/api/v1/me/identities/{id}` | 解绑第三方身份 |

### 9.3 管理 API（`OWNER` / `ADMIN`）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/v1/admin/dashboard` | 概览 |
| GET | `/api/v1/admin/users` | 用户搜索 / 分页 |
| GET | `/api/v1/admin/users/{id}` | 用户详情 |
| PATCH | `/api/v1/admin/users/{id}` | 禁用 / 角色 / 资料 |
| POST | `/api/v1/admin/users/{id}/reset-password` | 生成一次性临时密码 |
| GET/POST | `/api/v1/admin/invites` | 邀请码 |
| PATCH/DELETE | `/api/v1/admin/invites/{codeHash}` | 禁用 / 删除 |
| GET/POST | `/api/v1/admin/apps` | 应用列表 / 创建 |
| PATCH | `/api/v1/admin/apps/{appId}` | 修改 / 启停 / 设置 |
| GET/POST | `/api/v1/admin/apps/{appId}/members` | 应用成员 |
| PATCH/DELETE | `/api/v1/admin/apps/{appId}/members/{userId}` | 修改角色 / 移除 |
| GET/POST | `/api/v1/admin/apps/{appId}/clients` | 客户端列表 / 创建 |
| PATCH | `/api/v1/admin/apps/{appId}/clients/{clientId}` | 修改 / 轮换 secret |
| GET | `/api/v1/admin/apps/{appId}/usage` | 应用用量 |
| GET | `/api/v1/admin/points/{userId}` | 积分余额 / 流水 |
| POST | `/api/v1/admin/points/{userId}/adjust` | 手动调整 |
| GET/POST | `/api/v1/admin/vip/plans` | VIP 套餐 |
| PATCH | `/api/v1/admin/vip/plans/{id}` | 修改 / 启停 |
| GET | `/api/v1/admin/vip/subscriptions` | 订阅列表 |
| POST | `/api/v1/admin/vip/subscriptions` | 授予 / 延长 |
| PATCH | `/api/v1/admin/vip/subscriptions/{id}` | 取消 / 修改 |
| GET | `/api/v1/admin/vip/orders` | 订单列表（按用户 / 状态 / 渠道筛选） |
| POST | `/api/v1/admin/vip/orders/{orderId}/refunds` | 发起退款（异步流程，见 7.3） |
| GET | `/api/v1/admin/vip/refunds` | 退款单列表 |
| POST | `/api/v1/admin/cards/batches` | 批量生成卡密（明文只返回一次） |
| GET | `/api/v1/admin/cards/batches` | 批次列表 |
| GET | `/api/v1/admin/cards/batches/{id}` | 批次详情 / 状态统计 |
| POST | `/api/v1/admin/cards/batches/{id}/disable` | 作废批次内未使用卡密 |
| GET | `/api/v1/admin/cards` | 卡密列表（按批次 / 状态 / 类型 / 兑换人） |
| PATCH | `/api/v1/admin/cards/{id}` | 作废单张卡密 |
| GET/POST | `/api/v1/admin/apps/{appId}/webhooks` | Webhook 列表 / 创建 |
| PATCH/DELETE | `/api/v1/admin/apps/{appId}/webhooks/{id}` | 修改 / 启停 / 删除 |
| GET/PATCH | `/api/v1/admin/settings` | 系统设置 |
| GET | `/api/v1/admin/audit` | 审计日志 |

### 9.4 OIDC 端点

- `GET /.well-known/openid-configuration`
- `GET /oauth2/authorize`
- `POST /oauth2/token`
- `GET /oauth2/jwks`
- `GET /userinfo`
- `POST /oauth2/revoke`
- `POST /oauth2/introspect`
- `GET /oauth2/consent`
- `POST /oauth2/consent`
- `GET /connect/logout`（`end_session_endpoint`）

### 9.5 内部 API（仅服务端，client credentials + scope）

| 方法 | 路径 | scope | 说明 |
| --- | --- | --- | --- |
| GET | `/internal/v1/users/{id}` | `internal.user.read` | 用户基本信息（最小字段集，授权约束见下） |
| GET | `/internal/v1/users` | `internal.user.directory` | 用户目录分页（默认不授予） |
| GET | `/internal/v1/apps/{appId}/members/{userId}` | `internal.app.read` | 应用成员 / 角色 |
| POST | `/internal/v1/usage/events` | `internal.usage.write` | 上报聚合事件 |
| POST | `/internal/v1/usage/events/batch` | `internal.usage.write` | 批量上报（幂等） |
| GET | `/internal/v1/usage/summary` | `internal.usage.read` | 用量汇总 |
| POST | `/internal/v1/points/award` | `internal.points.award` | 发放积分（幂等）；只发不扣的应用仅授此 scope |
| POST | `/internal/v1/points/spend` | `internal.points.spend` | 扣减积分（幂等） |
| POST | `/internal/v1/points/refund` | `internal.points.refund` | 退款（幂等） |
| GET | `/internal/v1/points/balance/{userId}` | `internal.points.read` | 余额查询 |
| GET | `/internal/v1/vip/{userId}` | `internal.vip.read` | VIP / 权益查询 |

- 内部 API 不开放浏览器 CORS；通过公网 HTTPS 暴露，使用 client credentials JWT + scope / audience 校验。
- `internal.user.directory` 是独立的高敏感 scope，**默认不授予任何应用**（避免枚举全站用户）；应用默认只能按已知 `user_id` 查询单个用户。
- `app_id` 从 token 的 `app_id` claim 取；**路径 / 请求体 / 查询参数中一律不可传入其他应用 ID**——如 `/internal/v1/apps/{appId}/...` 的 `{appId}` 必须等于 token 的 `app_id` claim，不一致返回 `403`；无 `app_id` 的 token 拒绝；不依赖 IP 白名单；按 client 限流；审计。
- `/internal/v1/users/{id}` 与 `/internal/v1/vip/{userId}` 同样要求用户对该应用有有效授权（同 6.3 的 consent 校验）；无授权返回 `403 user_not_authorized`。返回字段最小化：不含 `email` / `email_verified`（邮箱只经 OIDC claims 且用户同意 scope 下发）；豁免同 6.3 的 `allow_unauthorized`（仅 FIRST_PARTY）。
- `/internal/v1/points/spend`、`/internal/v1/points/refund`、`/internal/v1/points/balance/{userId}` 额外要求用户对该应用有有效授权（6.3）；`/internal/v1/points/award` 与用量上报不要求。
- 应用服务端如需转发真实客户端 IP，使用签名头；ShyID 仅在请求已认证为对应 client 时信任。

---

## 10. 安全设计（硬约束）

### 10.1 威胁模型

| 威胁 | 场景 | 缓解 |
| --- | --- | --- |
| XSS 窃取会话 | 注入脚本读取 token | HttpOnly Cookie；CSP；输出编码 |
| CSRF | 第三方站点诱导已登录用户操作 | SameSite=Lax；CSRF token；Origin / Referer |
| MITM | 公共网络劫持登录 / API | 全站 HTTPS；HSTS；Secure Cookie；强 TLS |
| 授权码拦截 | OAuth 回调被截获 | PKCE；state；nonce；精确 redirect URI；短 TTL；一次性 code |
| Token 泄漏 | token 出现在 URL / localStorage / 日志 | ShyID 前端不接触 token；HttpOnly；日志脱敏；服务端交换 |
| 开放重定向 | `return_to` / redirect URI 跳到恶意站点 | 严格白名单；精确匹配 |
| 暴力破解 | 撞库 / 猜密码 | Argon2id；IP + 用户名限流；锁定；审计；MFA |
| 账号接管 | 第三方邮箱相同就合并 | 不自动按邮箱合并；绑定需已登录；审计 |
| 跨应用越权 | 一个应用的 token 调另一个应用的数据 | token / service token 绑定 app；audience / scope 校验；查询带 app_id |
| 积分越权扣减 | 应用拿到 spend scope 后扣任意用户的积分 | spend / refund / 余额查询要求用户对该应用有有效授权（consent）；默认拒绝；撤销授权即失效；审计 |
| 幂等键串单 | 不同应用的幂等键相撞，返回他方结果 | 幂等键按应用隔离（`idem_scope`）；重放时校验参数 |
| 卡密暴力破解 / 重放 | 枚举卡密或重复兑换 | 高熵编码；哈希存储；限流；一次性原子兑换；审计 |
| 积分滥用 | 伪造扣费 / 重放 / 刷签到 | 服务端鉴权；幂等键；行锁；频率限制；审计；对账 |
| VIP 权益伪造 | 前端改 VIP 字段 | 权益来自签名 token / 服务端 API；应用不信任前端 |
| 服务令牌泄漏 | 应用密钥泄漏 | 仅服务端；最小 scope；轮换；审计 |
| 第三方密钥泄漏 | AppSecret 进前端 | 仅服务端存储；加密；管理台打码；不写日志 |
| 数据库泄漏 | 拖库拿到密码 / 身份 | Argon2id；第三方 token 加密；最小权限；不暴露端口；备份加密 |
| 容器逃逸 | 应用容器被攻破 | 非 root；只读根文件系统；drop capabilities；no-new-privileges；镜像扫描 |
| Webhook SSRF | 恶意 webhook URL 指向容器内 MySQL / Redis | 强制 HTTPS + 域名；私网 / 环回 IP 拒绝；重定向逐跳校验；固定首次校验 IP |

### 10.2 前端与凭证边界

浏览器 DevTools 永远能看到请求本身，这是浏览器机制，Web 应用无法让请求「不可见」。本设计保证：ShyID 自己的前端 JS 拿不到任何可复用凭证（会话在 HttpOnly Cookie，`document.cookie` 读不到；access / refresh token、client secret、服务令牌不下发前端），URL / 响应体 / localStorage / sessionStorage / 前端日志中不出现 token；ShyID 自身的敏感交换（如入站社交登录 code 换 openid）全部在服务端完成。第三方 OIDC 的 code 换 token 由接入方按其客户端类型处理（BFF 在服务端，公开 SPA 用 PKCE）；第三方前端、恶意浏览器扩展 / 受控终端 / 用户自行导出 Cookie 属于终端安全边界，不在 ShyID 控制范围内。

### 10.3 传输安全

- 全站 HTTPS；HTTP 只保留 ACME 验证与 301 跳转。
- TLS 1.2+（优先 1.3）；禁用弱套件；证书自动续期；续期失败告警。
- HSTS：`max-age=31536000; includeSubDomains`；稳定后再考虑 preload。
- 所有 Cookie `Secure`；禁止混合内容。
- API / 登录页 `Cache-Control: no-store`；静态资源带 hash 长缓存。

### 10.4 CSRF

- Spring Security CSRF 开启；状态变更请求（POST / PUT / PATCH / DELETE）必须带 token。
- SPA 通过 `GET /api/v1/csrf` 获取 token，存内存；请求头 `X-CSRF-TOKEN`；服务端校验。
- SameSite=Lax 作为第二道防线；同时校验 `Origin`（存在时）与 `Referer`（按需）。
- 登录、登出、绑定 / 解绑、改密码、积分调整、VIP 授予、卡密兑换全部纳入 CSRF。

### 10.5 CORS

- ShyID 自己的前端与 API 同源，不需要宽松 CORS。
- OIDC 公开客户端（SPA / 移动端）如从浏览器调 token 端点，按 client 配置允许的来源；精确匹配，允许 credentials 时禁止 `*`。
- 内部 API 不开放浏览器 CORS。
- 拒绝未知 Origin。

### 10.6 XSS 与内容安全

- 用户资料 / 应用描述等按纯文本渲染；不使用 `v-html` 渲染用户内容。
- 若后续支持 Markdown / 富文本：服务端白名单 + 前端 DOMPurify 二次清洗；禁止 `script`、事件属性、`javascript:` URL。
- CSP：
  - `default-src 'self'`
  - `script-src 'self'`
  - `style-src 'self' 'unsafe-inline'`
  - `img-src 'self' data: https:`
  - `connect-src 'self'`
  - `frame-ancestors 'none'`
  - `base-uri 'self'`
  - `form-action 'self'`
- 其他头：`X-Content-Type-Options: nosniff`、`Referrer-Policy: strict-origin-when-cross-origin`（登录 / 回调页 `no-referrer`）、`Permissions-Policy`、`X-Frame-Options: DENY`。
- 登录 / 管理页不引入外部 CDN；必须引入时使用 SRI + 固定版本。

### 10.7 OIDC / OAuth 安全

- PKCE、state、nonce、精确 redirect URI、授权码一次性（TTL ≤60 秒）为硬性要求（见 4.4）。
- Refresh token 轮换 + 重用检测；用户禁用 / 删除、授权撤销时级联删除 `oauth2_authorization`，refresh grant 校验用户 `status = ACTIVE`（见 4.7 / 5.3）。
- ID Token 校验签名 / issuer / audience / exp / iat / nonce，拒绝 `alg=none`；access token 短期、自包含、不可即时吊销（见 4.4）。
- 客户端 secret 哈希存储、只显示一次、可轮换；不使用 implicit / 密码模式。

### 10.8 数据安全

- 数据库只允许容器网络访问；不对公网发布端口。
- 应用数据库账号最小权限；迁移与运行账号可分开（硬化项）。
- 备份加密；保留期限；定期恢复演练。
- 最小化 PII：不强制邮箱 / 手机号；IP 只存哈希；UA 可截断。
- 账号删除 / 禁用：软删除或匿名化；关联数据处理规则明确。
- 大表保留策略：`app_usage_events` 保留 90 天（可配置），到期归档 / 删除，聚合数据在 `app_usage_daily`；`point_transactions` 为账本永久保留（量大时迁移至归档表；不用 MySQL 分区——分区表要求所有唯一索引包含分区列，与 `unique (idem_scope, idempotency_key)` 冲突）；`audit_logs` 180 天；`spring_session` / `oauth2_authorization` 过期自动清理。
- 审计日志保留 180 天（可配置）；登录失败记录 30 天。

### 10.9 日志与监控

- 结构化日志（JSON）到 stdout；Podman 收集。
- 禁止记录：密码、Cookie、Authorization、token、client secret、卡密明文、微信 code、完整 IP（用哈希）。唯一例外：首次初始化输出的一次性随机站长密码（见 4.2）。
- 请求 ID 贯穿；错误响应带 requestId，不暴露堆栈。
- 关键事件：登录成功 / 失败、锁定、改密、角色变更、应用 / 客户端变更、积分调整、VIP 授予 / 到期、卡密生成 / 兑换 / 作废、支付成功 / 回调失败 / 退款、扣费 / 退款失败。
- 健康检查 `/healthz`；可加 Prometheus 指标（后续扩展）。
- 告警：证书到期、连续登录失败、积分 / 退款异常、支付 / 退款对账差异、备份失败、VIP 到期任务失败。

### 10.10 Podman / 容器安全

- 容器以非 root 用户运行（UID 10001）。
- 只读根文件系统（`read_only: true`）+ `tmpfs /tmp`；应用只写数据库。
- `cap_drop: ALL`；`security_opt: no-new-privileges:true`；不使用 privileged。
- 默认 seccomp；不挂载 Docker / Podman socket。
- 数据库不发布端口；只加入内部网络。
- 镜像固定版本 / digest；构建与运行分离；定期扫描（Trivy）。
- `.env` 权限 600；生产优先使用 Podman secrets；secret 不 baked 进镜像。
- 卷挂载使用 `:Z`（SELinux）并限制权限；证书只读。
- 资源限制（内存 / CPU）；日志轮转；重启策略。
- 宿主机防火墙只开放 80 / 443 / SSH；SSH 限制来源。
- Rootless 如需绑定 80 / 443，配置 `net.ipv4.ip_unprivileged_port_start=80` 或使用 rootful；文档写明。

### 10.11 安全验收清单

- [ ] 会话 Cookie：HttpOnly / Secure / SameSite=Lax / host-only / `__Secure-` 前缀
- [ ] ShyID 前端 JS 无法读取任何 token；localStorage / sessionStorage 无凭证
- [ ] 所有状态变更接口校验 CSRF
- [ ] CORS 仅允许白名单来源；OIDC 公开客户端按 client 配置
- [ ] CSP / HSTS / nosniff / frame-ancestors / Referrer-Policy 生效
- [ ] 登录失败限流与锁定生效；错误信息不泄露用户是否存在
- [ ] OIDC：PKCE、state、nonce、精确 redirect URI、短 code TTL
- [ ] 应用 / client / 应用角色隔离；跨应用 token 不可用
- [ ] 内部 API 只接受合法 client credentials；scope / audience 正确；不依赖 IP 白名单
- [ ] 积分扣减 / 退款幂等；退款不超过原扣减额；余额不可为负；流水可对账；签到每日一次
- [ ] 积分 `spend` / `refund` / 余额查询与 `user.read` / `vip.read`：用户未授权该应用时拒绝；撤销授权后立即失效
- [ ] 幂等键按应用隔离；同键不同参数被拒绝
- [ ] access token 含 `app_id` claim；内部 API 校验 `app_id`；无 `app_id` 的 token 被拒绝
- [ ] `app_clients` 与 `oauth2_registered_client` 无重复的协议字段
- [ ] 订单状态机含 `CLOSED → PAID` 重开、`REFUNDING` / `PARTIALLY_REFUNDED`；回调金额不一致不入账
- [ ] `internal.user.directory` scope 默认不授予
- [ ] VIP 订阅唯一 ACTIVE；到期任务撤销 VIP 权益；权益来自签名 claims / API
- [ ] 支付回调验签；订单 / 渠道单号幂等；超时订单自动关闭；支付与退款对账任务运行；并发部分退款不超退（订单 / 原流水加锁复核）
- [ ] 卡密编码高熵（UUID v4，约 122 bit）、仅存哈希、明文只在生成时返回一次
- [ ] 卡密兑换原子一次性；同用户重试幂等，他人已兑换拒绝；作废 / 过期不可用
- [ ] 卡密兑换限流与失败审计；日志不含明文
- [ ] 积分卡不叠加 VIP 倍率；VIP 卡来源 `CARD`，权益按套餐下发
- [ ] Redis 不存事实数据；故障降级不影响核心登录 / 积分 / VIP
- [ ] outbox 事件不含密码 / token / secret；消费者幂等；核心流程不依赖 MQ
- [ ] Webhook URL 强制 HTTPS + 域名；私网 / 环回地址拒绝（SSRF）
- [ ] 容器非 root、只读根文件系统、cap_drop、无 privileged
- [ ] 数据库不暴露公网；备份可恢复
- [ ] 日志无密码 / token / Cookie / secret
- [ ] 依赖与镜像扫描通过（或已知风险已记录）

---

## 11. 部署与运维

只使用 **Podman / podman-compose**；不引入 Kubernetes。一个 Spring Boot 应用容器 + 一个 MySQL 容器 + 一个 Redis 容器；TLS 由 Spring Boot 原生提供（PKCS12 keystore），证书由宿主机 certbot 签发 / 续期。数据目录挂载到宿主机 `./data/`；容器无状态，日志走 stdout。如服务器已有反向代理，可关闭原生 TLS，ShyID 只暴露内网 HTTP。

### 11.1 镜像

多阶段 `Containerfile`：

1. **前端**：`node:22-bookworm`，安装 pnpm，构建 `web/`，产出 `dist/`。
2. **后端**：`maven:3.9-eclipse-temurin-21`，复制 `web/dist` 到 `server-java/src/main/resources/static`，`mvn package` 产出 `shyid-server.jar`。
3. **运行**：`eclipse-temurin:21-jre-jammy`，安装 `curl` / `ca-certificates`，创建非 root 用户，复制 jar，暴露 8088（HTTP）/ 8443（HTTPS），健康检查 `/healthz`。

### 11.2 Compose 形态

```text
services:
  mysql:
    image: mysql:8.4
    container_name: shyid-mysql
    volumes: ./data/mysql:/var/lib/mysql
    environment: MYSQL_DATABASE / MYSQL_USER / MYSQL_PASSWORD / MYSQL_ROOT_PASSWORD
    command: --character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci
    healthcheck: mysqladmin ping
    # 不发布端口

  redis:
    image: redis:7
    container_name: shyid-redis
    command: redis-server --requirepass ${REDIS_PASSWORD} --appendonly yes
    volumes: ./data/redis:/data
    # 不发布端口

  shyid:
    build: .
    container_name: shyid
    ports: 80:8088, 443:8443
    env_file: .env
    volumes:
      ./data/certs:/app/certs:ro
      ./data/acme:/app/acme:rw
    depends_on: mysql, redis healthy
    read_only: true
    tmpfs: /tmp
    cap_drop: ALL
    security_opt: no-new-privileges:true
    healthcheck: curl /healthz
```

- 生产环境镜像使用明确 tag / digest；本地可 `podman build`。
- 容器网络内部；MySQL / Redis 无 published ports。
- 如服务器已有反向代理：`SSL_ENABLED=false`，只绑定 `127.0.0.1:8088`，由反代终止 TLS。
- Rootless 端口 <1024 的配置写入部署文档。

### 11.3 TLS 与证书

- certbot webroot 签发部署域名（示例 `id.example.com`）；打包 PKCS12 到 `./data/certs/keystore.p12`；`SSL_KEY_STORE_PASSWORD` 写入 `.env`。
- Spring Boot 原生 TLS：8443 为 HTTPS 主端口；8088 为 HTTP（健康检查 / ACME / 301 跳转）。
- 续期 hook：重新打包 PKCS12 + `podman restart shyid`。
- 证书文件权限最小化；私钥不进入镜像 / git。
- 若使用现有反代：关闭原生 TLS，设置 `server.forward-headers-strategy=framework`，信任代理来源。

### 11.4 环境变量（`.env.example` 草案）

| 变量 | 说明 |
| --- | --- |
| `DB_NAME` / `DB_USER` / `DB_PASSWORD` / `DB_HOST` / `DB_PORT` | MySQL 连接 |
| `SHYID_BASE_URL` | 部署域名；域名待定，如 `https://id.example.com` |
| `SHYID_ISSUER` | OIDC issuer；默认同 base URL |
| `SHYID_COOKIE_NAME` | `__Secure-SHYID_SESSION` |
| `SHYID_OWNER_USERNAME` / `SHYID_OWNER_PASSWORD` | 首次启动站长账号；密码为空则随机生成并打印一次 |
| `SHYID_ENCRYPTION_KEY` | 32 字节 base64；第三方 token 加密 |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | Redis（缓存 / 限流 / 锁） |
| `SSL_ENABLED` / `SSL_KEY_STORE` / `SSL_KEY_STORE_PASSWORD` | 原生 TLS |
| `WECHAT_*` / `GITHUB_*` | 入站第三方登录（后期） |
| `WECHAT_PAY_*` / `ALIPAY_*` | 支付渠道配置（商户号 / 密钥 / 证书）；未配置渠道不可下单 |
| `POINTS_*` | 注册奖励 / 签到奖励 / 默认上限 |
| `VIP_*` | 默认套餐（可选） |
| `CARD_*` | 卡密批量上限 / 兑换限流等 |
| `JAVA_OPTS` | JVM 参数 |

- `.env` 不提交；权限 600；生产优先 Podman secrets。
- 管理台可覆盖部分设置（存 `settings` 表），但密钥类仍以环境变量 / 加密存储为准。

### 11.5 备份 / 升级 / 回滚

- 备份：`podman exec shyid-mysql mysqldump -ushyid -p"$DB_PASSWORD" --single-transaction --routines shyid > backup.sql`；加密后异地保存；定期演练恢复。
- 升级：备份 → 构建 / 拉取新镜像 → `podman compose up -d` → Flyway 自动迁移 → 健康检查 → 冒烟。
- 回滚：切回上一个镜像 tag；数据库迁移需向前兼容；必要时从备份恢复。
- 日志：`podman logs -f shyid`；结构化 JSON；轮转。
- 监控：`/healthz`；证书到期提醒；备份失败提醒；积分 / VIP 异常提醒。

### 11.6 首次部署

1. DNS：部署域名（待定）A / AAAA 指向服务器。
2. 获取证书；打包 PKCS12；配置 `.env`。
3. `podman compose up -d`；查看日志获取站长初始密码。
4. 登录 `https://<部署域名>/admin`；立即修改密码；启用 TOTP。
5. 创建应用 / client / 应用角色；创建邀请码。
6. 配置入站第三方登录（可选）。
7. 配置备份 cron；验证恢复。

### 11.7 安全运维

- 定期更新依赖 / 镜像；关注安全公告。
- 定期审查会话 / 强制下线异常设备。
- 轮换第三方 secret / client secret；更新后重启相关服务。
- 备份恢复演练；证书续期检查。
- 事件响应：发现异常 → 撤销会话 / 禁用用户 / 轮换密钥 → 审计 → 修复 → 复盘。

---

## 12. 切片与验收

交付目标仍是完整系统；**内部按垂直切片推进**：每个切片可独立运行、测试、部署、验收，前一切片验收通过后才进入下一切片。不采用「全部写完再验收」的一次性交付——那样只会在最后阶段同时暴露所有模块的问题，且没有一条链路能提前上线。

### 12.1 内部切片

| 切片 | 范围 | 验收门槛 |
| --- | --- | --- |
| S1 基座 + 账号 + OIDC | 工程骨架、Flyway、`users` / 邀请码 / 会话 / CSRF / 安全头、Redis（登录限流）、Podman Compose、OIDC 全部端点 + consent + 撤销、管理台最小集（用户 / 应用 / client）、**第三方测试客户端（demo 接入应用）** | 第三方测试客户端半天内跑通「ShyID 登录」；10.11 中会话 / CSRF / CORS / CSP / OIDC 各项通过 |
| S2 应用成员 + 内部 API | `app_memberships`、client credentials + `app_id` claim、内部 API 框架（鉴权 / 限流 / 审计）、用量上报 | 跨应用 token 被拒绝；无 `app_id` 的 token 被拒绝；`internal.user.directory` 默认不授予 |
| S3 积分 | 账户 / 流水、签到、award / spend / refund、管理调整、对账 | 并发扣减、重复退款、越权扣减、幂等串单测试全部通过 |
| S4 VIP（授予制） | 套餐、订阅、权益、到期任务、`source=VIP` 成员行、积分倍率、outbox | 唯一 ACTIVE；到期撤销权益；权益伪造测试通过 |
| S5 支付 | 订单、微信 / 支付宝渠道、回调、退款、对账 | **可被外部阻塞**：需要商户资质 + 7.3 支付默认规则确认；不阻塞 S1–S4 / S7 上线 |
| S6 入站登录 + Webhook + 接入物料 | GitHub / 通用 OIDC 入站、Webhook、停靠徽章、接入文档、E2E | 入站登录不按邮箱自动合并；Webhook SSRF 测试通过；微信渠道按资质另行接入 |
| S7 卡密 | `card_batches` / `cards`、管理员批量生成 / 作废、用户兑换积分 / 激活 VIP、过期任务、审计 | 并发兑换仅一次成功；重复兑换幂等 / 拒绝；作废 / 过期不可用；积分卡不叠加倍率；VIP 卡发放 `source=CARD` 订阅 |

- **S1 内部按两个里程碑推进**：M1 = 工程骨架 + Flyway + 账号 / 会话 / CSRF / 安全头 + Redis 登录限流 + Compose；M2 = OIDC 全端点 + consent + 撤销 + 管理台最小集 + 测试客户端。验收门槛不变。
- 每个切片的完成定义：单元测试 + 集成测试 + 对应安全验收项通过 + 可部署 + 文档同步更新。
- 切片依赖：S2 依赖 S1；S3 依赖 S2；S4 依赖 S3（积分倍率写积分流水）与 S2；S5 依赖 S4；S7 依赖 S3 / S4；S6 可与 S3 / S4 / S5 并行，S7 可与 S5 / S6 并行。
- 2.5 的 Redis 不分阶段，在 S1 即引入（登录限流），后续切片只扩展用途。

### 12.2 后续扩展（不纳入本次）

- Passkey / WebAuthn（本次交付 TOTP）。
- 应用自助注册 / 应用管理员（APP_ADMIN）。
- 多实例水平扩展（会话 JDBC / Redis 锁 / SKIP LOCKED 已预留）。
- RocketMQ transport（多实例 / 高吞吐时，outbox 仍是事实来源）。
- 微信入站登录具体渠道（按开放平台 / 公众号 / 小程序资质接入）。

### 12.3 测试层次

- **单元测试**：积分计算、幂等、密码 / token 校验、VIP 权益计算、URL 白名单。
- **集成测试**：Testcontainers MySQL；登录 / 会话 / CSRF / CORS / OIDC 流程（MockMvc / 真实 HTTP）。
- **E2E**：Playwright 覆盖 SPA 的登录 / 会话 / 应用授权 / 积分 / VIP / 管理台。
- **安全测试**：逐项对照 10.11 安全验收清单执行；另做开放重定向、XSS、SQL 注入、越权（用户 / 应用 / 积分 / VIP / 会话 / 卡密）、OIDC code 重放、积分并发扣减 / 重复退款、VIP 权益伪造、卡密枚举 / 重复兑换等专项测试。
- **部署测试**：Podman 构建、启动、健康、备份恢复、证书续期模拟。
- **负载 / 稳定性**：登录 / 积分 / VIP / 卡密并发；单实例基线。

### 12.4 验收标准

- 每个切片通过 12.1 的验收门槛即可合并 / 上线；S1–S7 全部完成视为完整交付。
- 功能：全部切片完成后 1.4 的成功标准全部满足。
- 平台：新建 app / client / 应用角色可跑通；内部 API 只接受合法 client credentials。
- 安全：10.11 清单全部通过；无高危 / 严重漏洞。
- 运维：备份可恢复；升级 / 回滚有文档；证书续期可自动。
- 代码：分层规范、无直接 Mapper 调用、无显式 SQL 提交、UTF-8 无 BOM。

---

## 13. 开放问题（待确认 / 可在实现时定）

1. **VIP 套餐与权益**：具体几档、售价、时长、权益（积分倍率 / 配额 / 应用角色 / 徽章）？
2. **VIP 升级 / 取消 / 退款规则**：7.3 已给出默认规则（同套餐顺延、异套餐拒绝下单、全额退款取消订阅、部分退款默认不取消），须在 S5 支付切片开工前确认或修改；升级折算仍未定。
3. **积分规则**：注册奖励、签到奖励、应用发放 / 消费上限、是否过期、VIP 倍率具体值？（积分仅作为应用内激励货币）
4. **注册模式**：默认邀请码，还是开放注册？是否需要邮箱验证？
5. **邮件**：是否需要邮箱验证 / 找回密码？本次交付不做（email 只读，见 8.1）；若需要，补 SMTP 与邮箱写路径。
6. **入站第三方登录**：先接 GitHub、通用 OIDC 还是微信？微信走网站扫码 / 公众号 / 小程序？（取决于资质）
7. **Scopes / claims**：第三方应用具体需要哪些字段 / 权限？是否需要自定义 scope？
8. **Webhook 事件范围**：首批启用哪些事件（用户 / VIP / 应用成员 / 支付）？
9. **MFA**：站长 / 管理员是否强制 TOTP？普通用户是否可选 Passkey？
10. **账号删除**：用户可否自助删除？删除后积分 / VIP / 审计保留策略？
11. **用量统计**：应用是否上报？保留多久？是否需要配额告警？
12. **卡密面额与档位**：积分卡面额档位？VIP 卡套餐 / 时长档位？是否需要自定义面额？
13. **卡密规则**：是否绑定用户、是否支持多次使用、明文是否需要二次导出、过期是否可延长？VIP 卡是否锁定套餐权益快照？

---

## 14. 决策记录

### 14.1 架构选型

| 方案 | 内容 | 结论 |
| --- | --- | --- |
| A 一体式模块化单体 | 一个 Spring Boot 服务 + 一个库：账号 / OIDC / 应用 / 积分 / VIP / 管理台 | **选定** |
| B 认证核心 + 业务服务分离 | `shyid-core` 与 `shyid-business` 两个服务、两个库 | 否决（当前规模运维 / 事务成本过高） |
| C 纯认证中心 | ShyID 只做账号 / OIDC；积分 / VIP 放外部 | 否决（积分 / VIP 需要统一事务和账本） |

为什么选 A：

- 独立：ShyID 有自己的库和部署，不依赖任何业务应用。
- 事务简单：积分扣减 + 流水、VIP 订阅 + 权益、用户 + 身份绑定都在一个库内。
- 运维最轻：一个 Java 容器 + MySQL + Redis。
- 可演进：代码按模块分包，未来需要拆分时，积分 / VIP 可以独立出去，不改变对外协议。
- 满足「账号 + 应用 + 积分 + VIP + OIDC」的完整闭环。

被排除的方案：

- **外部 IdP（Logto / Authentik / Keycloak / Casdoor）**：引入额外服务和依赖；积分 / VIP 仍要自建；与「独立」冲突。
- **只做 OAuth2 代理 / 网关**：无法承载积分、VIP、应用成员管理。
- **纯前端路由守卫**：不能保护 API；所有权限必须服务端判定。
- **把积分 / VIP 放到每个应用内部**：账本分散、无法统一对账。

可演进性：

- 对外协议：标准 OIDC + 版本化 HTTP API；未来拆服务时接入方无感。
- 身份标识：内部 `user_id` 为不可变 UUID；`username` 可改；所有外部系统只存 `sub`。
- 域名 / 部署变化：OIDC discovery + 环境变量配置 issuer；换域名只需改配置和 DNS。

### 14.2 关键决策

| 决策 | 结论 | 原因 |
| --- | --- | --- |
| 项目名 | ShyID | 用户系统 / 身份品牌统一 |
| 部署 | Podman Compose + MySQL 8.4 + Redis 7 | 单机足够，运维简单；与使用者 MySQL 运维经验一致 |
| 数据库 | MySQL 8.4 LTS，替代原 PostgreSQL 方案 | 生态熟悉度；PG 特性以 `json` / 生成列等价替代，成本可控 |
| 认证协议 | 标准 OIDC / OAuth2 | 第三方系统接入无需私有协议 |
| Token 策略 | ShyID 前端不接触 token；HttpOnly Cookie | 满足「前台 network 不造成危险」的硬要求 |
| 第三方登录 | 出站 OIDC + 入站 Provider 抽象 | 既做 IdP，也能用微信 / GitHub 登录 |
| 身份标识 | 不可变 UUID `user_id`；username 可改 | 换 ID / 域名不影响接入方 |
| 平台模型 | `app_id` 一等公民；应用注册 + 成员 + 用量 | 新应用零改核心接入 |
| 积分模型 | 全局钱包 + 流水带 `app_id` | 统一账本、可对账、应用可消费 |
| VIP 模型 | 全局订阅 + 应用级权益 | 权益可按应用下发，不重复订阅 |
| 支付 | VIP 充值制：完整支付流程（订单 / 回调 / 退款 / 对账）纳入交付 | 会员仅通过充值获得，不支持积分兑换；渠道按资质配置 |
| 卡密 | 管理员批量生成；一次性兑换；UUID v4 编码；只存哈希、明文生成时返回一次；积分卡 / VIP 卡 | 可控发放、可审计、防枚举与重放 |
| 域名 | 待定；`SHYID_BASE_URL` / issuer 全配置化，OIDC discovery 驱动 | 域名未定；定域 / 换域只改配置与 DNS，不改接入方 |
| Redis | 一次性引入（缓存 / 限流 / 锁 / 一次性数据）；会话仍 JDBC | 完全体一次到位；Redis 不存事实数据，故障可降级，核心链路不依赖 |
| 业务边界 | 不内置具体业务功能 | 保持用户系统独立、可复用 |
| 消息 / 异步 | 本次交付 DB outbox + 定时任务；RocketMQ 可选后续 | 单实例够用，运维简单；核心流程不依赖 MQ |
| 交付方式 | 完整系统为目标，内部按垂直切片推进（S1–S7） | 每个切片可独立验收上线；支付受资质阻塞时不拖累其余模块 |
| 框架版本 | Spring Boot 4.1 | 3.5 的开源支持已于 2026-06-30 结束，身份系统不能跑在无安全补丁的框架上 |
| 层间传参 | Java record DTO，禁止 `Map` 传参 | 资金相关代码需要编译期检查；原「避免实体类、用 Map」的写法与 MyBatis-Plus 实体模型冲突 |
| 客户端数据 | `oauth2_registered_client` 是协议字段的唯一事实来源 | 避免与 `app_clients` 双份存储漂移 |
| 积分扣减授权 | spend / refund / 余额查询要求用户对该应用有有效授权（consent） | scope 只证明「应用是谁」，不证明「用户同意」 |
| 积分幂等键 | 应用内唯一（`idem_scope`）+ 重放参数校验 | 全局唯一会让不同应用的键相撞并返回他方结果 |
| 内部 API | 公网 HTTPS + client credentials；不依赖 IP 白名单 | 应用服务端不在同一网络；token 短 TTL + scope |
| 数据边界 | 业务数据留在应用；ShyID 只存身份 / 积分 / VIP / 聚合用量 | 隐私与解耦 |

---

## 参考

- OWASP ASVS 4.0 / OWASP Top 10
- OAuth 2.1 / OpenID Connect Core
- Spring Security / Spring Authorization Server 文档
- 微信开放平台 / 公众平台 / 小程序登录文档（接入时以官方最新文档为准）

---

## 15. 实施勘误（2026-12-09）

以下为实施调研与真实构建后的勘误，原文保留，以本节为准；详细依据见 `docs/adr/0001-runtime-versions.md`。

| # | 原文位置 | 勘误 |
| --- | --- | --- |
| D1 | §2.1 | Spring Authorization Server 无 2.x GA；改用 `spring-security-oauth2-authorization-server` 7.1.3（随 Spring Security 7.1.3） |
| D2 | §2.1 | JUnit 5 改为 JUnit Jupiter 6.0.3（Boot 4.1.3 管理） |
| D3 | §4.4 | 浏览器客户端默认 BFF；公开客户端默认不签发 refresh token，若必须支持则自研并单独评审 |
| D4 | §8.2 | Spring Session `PRIMARY_ID` / `SESSION_ID` 改为 `VARCHAR(64)`，`initialize-schema=never`，由 Flyway 建表 |
| D5 | §2.1 | Flyway 使用 `spring-boot-starter-flyway` + `flyway-mysql`，不能只加 `flyway-core` |
| D6 | §2.1 | MyBatis-Plus 使用 `mybatis-plus-spring-boot4-starter` 3.5.18.1（最低 3.5.13） |
| D7 | §10.4 | 不使用 `csrf.spa()`；显式配置 `CsrfTokenRepository` + `CsrfTokenRequestHandler`，同时接受 `X-CSRF-TOKEN` 与 `_csrf` 表单参数 |
| D8 | §8.2 / §4.4 | Security 7 默认 Jackson 3；自定义 principal 需 `SecurityJacksonModules` + `PolymorphicTypeValidator` |

补充实现约束：

- 公开客户端不签发 refresh token；S1 的 demo client 用机密 Web / BFF。
- `oauth2_authorization_consent.principal_name` 固定为 user UUID；登录 username 只作查找键。
- `oauth2_authorization_consent.registered_client_id` 关联 `oauth2_registered_client.id`，不是 `client_id`。
- `app_clients.enabled` / `apps.status` 必须让 OIDC token 请求 fail-closed。
- S1 起所有 WEB / PUBLIC 客户端强制 `requireAuthorizationConsent(true)`。

