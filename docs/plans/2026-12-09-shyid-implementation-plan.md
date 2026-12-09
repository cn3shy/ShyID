# ShyID 实施计划

> 状态：执行中（S1-M1 完成；S1-M2 核心完成，MFA / Podman Compose 实机 / 完整安全验收待补）
> 基线：`design.md`（2026-12-09，已合入首轮设计评审意见）
> 粒度：S1–S7 总计划；S1 细化到文件 / 任务级
> 仓库：`https://github.com/cn3shy/ShyID`（`main`）
> 本文件：`docs/plans/2026-12-09-shyid-implementation-plan.md`

---

## 0. 这份计划是什么

把 `design.md` 转成可执行的交付顺序，而不是重新设计。设计文档里已经定下的架构、技术栈、数据模型、API、安全约束和 S1–S7 切片，本计划不再重开；只补充「先做什么、做到什么程度算完成、哪些可以并行、哪些必须等」。

- **首个可演示目标**：S1 完成后，第三方 demo 客户端能在半天内跑通「使用 ShyID 登录」。
- **主链**：S1 → S2 → S3 → S4。
- **可并行**：S6（入站登录 / Webhook / 徽章）、S7（卡密）在各自前置完成后并行；S5（支付）在资质和默认规则确认后可插入，不阻塞其余切片。
- **交付定义**：每个切片都可以独立部署、演示、验收；不以「全部写完」作为第一次验收。

## 1. 计划原则

1. **`design.md` 是唯一事实来源。** 计划与设计冲突时以设计为准；实现中发现设计不可行，先写 ADR 并回到设计评审，不在代码里静默改协议。
2. **垂直切片，切片内闭环。** 每个切片包含迁移、Service、API、前端、测试、安全验收和文档，不做「先把所有表建完」的横向推进。
3. **契约先行。** 切片内并行前先冻结 API DTO / 路径 / 状态码 / 错误码；前端基于冻结的 TypeScript 类型开发，后端改契约必须先改契约文件。
4. **共享文件单一 owner。** Flyway 迁移、`SecurityConfig`、token claims、公共 DTO、根 `pom.xml` 由主线程或指定 agent 独占，并行 agent 只能改自己白名单内的文件。
5. **每个任务的完成定义（DoD）一致**：代码 + 测试 + 无密钥/无敏感日志 + UTF-8 无 BOM + 构建通过 + 相关文档更新。切片级 DoD 再加上「可部署 + 对应安全验收项通过」。

## 2. 方案选择与交付顺序

### 2.1 计划粒度：选 A

| 方案 | 内容 | 结论 |
| --- | --- | --- |
| A 总计划 + S1 细化 | S1–S7 一张总图；S1 到文件 / 任务级；后续切片开工前再展开 | **选定** |
| B 七切片全部细化 | 现在把 S2–S7 都写到文件级 | 否决：S5 受资质阻塞，S2–S7 的接口会随前序切片调整，大量返工 |
| C 只写 S1 | 只交付 S1 计划 | 否决：看不到跨切片依赖，S6/S7 的并行窗口无法提前安排 |

### 2.2 切片顺序

```text
S1 基座 + 账号 + OIDC
 └─▶ S2 应用成员 + 内部 API
      ├─▶ S3 积分 ──▶ S4 VIP（授予制） ──┬─▶ S7 卡密
      │                                  └─▶ S5 支付（门槛满足后）
      └─▶ S6 入站登录 + Webhook + 徽章（可与 S3 / S4 并行；payment.paid 随 S5）
```

- 主链先走 S1→S2→S3→S4；S6 只依赖 S1/S2，可在 S3 / S4 期间并行；S7 依赖 S3/S4。
- S5 不阻塞 S1–S4 / S6 / S7；开工硬门槛见 §7 的 S5 与 §9 开放问题 2。
- 单人 / 单 agent 顺序执行时，推荐顺序：S1 → S2 → S3 → S4 → S6 → S7 → S5（S5 一旦解锁可提前插入；S6 也可提前到 S3 前并行）。

### 2.3 并行执行模型

**不能并行的层级**：S1 是所有切片的前置，S2 依赖 S1，S3 依赖 S2，S4 依赖 S2/S3。不要在 S1 未合并时开 S2 的 worktree，否则会话、安全配置、OIDC 配置会反复冲突。

**切片内可以并行的工作流**：

| 工作流 | 何时可开始 | 输入 | 输出 |
| --- | --- | --- | --- |
| 后端：迁移 → 实体 / Mapper → Service → Controller | 契约冻结后 | 本切片表结构、DTO | 可运行的 API + 集成测试 |
| 前端：页面 / 组件 / API 客户端 | 契约冻结后 | TypeScript 类型、错误码 | 页面 + Vitest / Playwright |
| 测试与安全验收 | 后端 API 可用后 | 安全清单条目 | 测试用例 + 验收记录 |
| 文档 / demo | 契约冻结后 | API、接入流程 | 接入文档、demo、ADR |

**并行规则**：

1. 每个并行 agent 一个 `git worktree` + 短分支（`feat/s1-08-local-auth`），从最新 `main` 切出，完成后按依赖顺序合并；禁止多个 agent 同时改同一文件。
2. 共享文件白名单与 owner：Flyway 迁移文件、`common/config/SecurityConfig.java`、`common/config/JacksonConfig.java`、`common/security/**`、`common/web/GlobalExceptionHandler.java`、`common/ratelimit/**`、`auth/oidc/OAuth2TokenCustomizer.java`、`event/OutboxWriter.java`、`ShyIdProperties.java`、`application*.yml`、`pom.xml`、`web/src/api/types.ts`、`web/src/api/http.ts`、`web/src/api/csrf.ts`、`web/src/stores/auth.ts`、`web/src/router/index.ts`、`web/package.json`、`web/vite.config.ts`、`deploy/compose*.yaml`、`templates/oauth2/consent.html`、`web/src/styles/tokens.css`。这些文件由主线程或指定 owner 修改；并行 agent 只能在自己的白名单内改，冲突改动通过 issue / 报告提出。骨架文件由主线程在并行前先落盘。
3. 迁移编号在 §6.2 一次性预留；并行 agent 不得新增未预留的版本号，避免 Flyway 校验冲突。
4. 同时最多 3 个实现 agent + 1 个验证 agent；集成顺序按 §2.2，不按完成时间。
5. 每个 agent 的任务包必须写明：目标、文件白名单、禁改文件、验收命令、需要回传的测试输出。没有验收命令的任务不允许开工。

## 3. 仓库蓝图

```text
ShyID/
├── design.md
├── README.md                    # 项目说明、快速启动、切片进度
├── .editorconfig
├── .gitattributes
├── .gitignore
├── .env.example                 # 本地开发示例；生产用 deploy/.env.example
├── docs/
│   ├── plans/                   # 本计划与切片展开
│   ├── adr/                     # 关键决策（版本、consent、限流降级…）
│   ├── integration/             # 第三方接入文档
│   └── ops/                     # 部署 / 备份 / 升级 / 排障
├── server-java/
│   ├── pom.xml
│   ├── mvnw / mvnw.cmd / .mvn/
│   └── src/
│       ├── main/java/com/shyid/
│       │   ├── ShyIdApplication.java
│       │   ├── common/          # config / security / error / web / audit / ratelimit / crypto / idempotency
│       │   ├── auth/            # 本地登录、会话、OIDC、入站 Provider、MFA
│       │   ├── user/
│       │   ├── app/
│       │   ├── points/
│       │   ├── vip/
│       │   ├── card/
│       │   ├── admin/
│       │   ├── integration/
│       │   └── event/
│       ├── main/resources/
│       │   ├── application.yml / application-local.yml / application-prod.yml
│       │   ├── db/migration/    # Flyway，见 §6.2
│       │   ├── templates/oauth2/consent.html
│       │   └── static/          # 构建产物复制到 target/classes/static，不提交 dist
│       └── test/java/com/shyid/
├── web/
│   ├── package.json / pnpm-lock.yaml / vite.config.ts / tsconfig*.json
│   ├── index.html
│   ├── public/fonts/            # 自托管中文字体子集
│   ├── src/
│   │   ├── main.ts / App.vue / router/ / stores/
│   │   ├── api/                 # http、csrf、auth、me、admin、types
│   │   ├── styles/              # tokens.css、base.css、public.css、admin.css
│   │   ├── layouts/             # Public / Account / Admin
│   │   ├── components/
│   │   └── views/               # auth / account / admin / public
│   └── tests/                   # Vitest + Playwright
├── demo-client/                 # S1 的第三方 BFF 测试客户端（Node 22 + openid-client）
├── deploy/
│   ├── Containerfile
│   ├── compose.yaml             # 生产：app + mysql + redis
│   ├── compose.dev.yaml         # 本地只起 mysql + redis
│   ├── .env.example
│   └── scripts/                 # 备份 / 证书 / 健康检查
└── .github/workflows/           # CI
```

**命名约定**

- Java 包根 `com.shyid`；模块包与设计 §3.2 同名：`auth` / `user` / `app` / `points` / `vip` / `card` / `admin` / `integration` / `event` / `common`。
- 分层固定为 `controller` / `job` / `consumer` → `service` → `mapper`；实体放 `model`，DTO 放 `dto`，全部用 record。
- 禁止在业务层使用 `Map<String, Object>` / `List<Map<String, Object>>`；需要扩展字段时用明确的 record 或 JSON 字段类型。
- 前端 API 类型与后端 DTO 同名（`UserProfileResponse` ↔ `UserProfileResponse`），错误码共用一份常量清单。
- 迁移文件命名 `V<n>__<snake_topic>.sql`，只追加，不修改已合并文件。

## 4. 运行时、依赖与构建

### 4.1 版本矩阵

> 调研基准日 2026-12-09。调研环境的 WebFetch 对 Maven Central / 官方文档有限制，精确 BOM patch 以 S1-03 的 `help:effective-pom` 和真实构建为准；表中「置信度」标注了这一点。**不要把未验证的版本号直接写进 release 分支的 `pom.xml`。**

**四个会改变实施方式的结论**

1. **不存在 Spring Authorization Server 2.x GA。** 2.0 只有里程碑版本，项目已并入 Spring Security 7。实现改用 `org.springframework.security:spring-security-oauth2-authorization-server:7.1.3`，版本随 Security，而不是独立的 2.x。
2. **SAS 支持 refresh token 轮换，但没有开箱的「重用检测 + 令牌族撤销」。** 旧 token 重放返回 `invalid_grant`，但已签发的新 token 仍可继续刷新；检测重放并撤销整条授权链需要自研。
3. **公开客户端默认拿不到 refresh token。** 官方 PKCE 指南建议浏览器客户端走 BFF；设计 §4.4 中「公开 SPA 按需签发 refresh token」需要改为 BFF 优先，若必须支持则自研并单独评审。
4. **Boot 4 的自动配置按模块拆分。** Flyway 必须用 `spring-boot-starter-flyway` + `flyway-mysql`；Spring Session JDBC 必须用 `spring-boot-starter-session-jdbc`，且默认 `PRIMARY_ID` / `SESSION_ID CHAR(36)` 与 256 位会话 ID 冲突，必须用 Flyway 自建 `VARCHAR(64)` 并设置 `initialize-schema=never`。

| 组件 | 建议版本 | 关键说明 | 置信度 |
| --- | --- | --- | --- |
| JDK | 21（21.0.x） | Boot 4.1 基线 JDK 17+；设计目标 JDK 21 可用 | 高 |
| Spring Boot | **4.1.3+** | 4.1.3 修复 CVE-2026-59414（`EndpointRequest` / `PathRequest` 尾斜杠授权绕过）；4.1.0–4.1.2 不得用于生产 | 高 |
| Spring Security | **7.1.3** | Boot 4.1.3 管理；7.1.0–7.1.2 受 CVE-2026-59273（`ELRequestMatcher` SpEL 注入）影响；Lambda DSL | 高 |
| Spring Authorization Server | **`spring-security-oauth2-authorization-server` 7.1.3** | 坐标不变、版本随 Security；Boot starter 为 `spring-boot-starter-security-oauth2-authorization-server`；旧 `spring-authorization-server.version` 属性失效，改 `spring-security.version` | 高 |
| Spring Session JDBC | Boot 管理的 4.1.x | 用 `spring-boot-starter-session-jdbc`；自建 schema，`SESSION_ID VARCHAR(64)`，`initialize-schema=never`；绝对超时自研 | 中 |
| MyBatis-Plus | **3.5.18.1**（最低 3.5.13） | 必须 `mybatis-plus-spring-boot4-starter`；分页同版本 `mybatis-plus-jsqlparser`；`IService` / `ServiceImpl` 包名改为 `com.baomidou.mybatisplus.spring.service[.impl]` | 高 / 中 |
| Flyway | **12.4.0**（Boot 管理） | 必须 `spring-boot-starter-flyway` + `flyway-mysql`；只加 `flyway-core` 会静默不迁移；MySQL 8.4 最低支持 11.13.3 | 高 / 中 |
| MySQL | **8.4.13 LTS** | 镜像 `mysql:8.4.13`；`utf8mb4` / `utf8mb4_0900_ai_ci` | 高 |
| MySQL Connector/J | Boot 管理 | 不要手写旧 8.x；精确版本用 effective POM 确认 | 低 / 中 |
| Redis | **7.4.11** | 不升 Redis 8；requirepass + AOF | 高 |
| Testcontainers | **2.0.5**（Boot 管理） | 2.x artifact 加 `testcontainers-` 前缀（`testcontainers-mysql`、`testcontainers-junit-jupiter`）；Java 无官方 Redis 模块，用 `GenericContainer`；Podman 下注意 `DOCKER_HOST` / Ryuk | 中 / 高 |
| JUnit | **Jupiter 6.0.3**（Boot 4.1.3 管理） | Boot 4 管理 JUnit 6，不要 pin JUnit 5，否则可能 `NoSuchMethodError`；Surefire 3.0+ | 高（已核对 BOM） |
| Playwright | **1.65.2** | 1.65 起不再测试 Node 20；Node 22 满足 | 高 |
| Vue | **3.5.45** | 3.6 仍在 RC，不上生产 | 高 |
| Vite | **8.3.8** | 需 Node `>=22.12`；Vite 8 使用 Rolldown，插件兼容性在 S1 构建验证 | 高 |
| Pinia | **4.1.0**（最低 4.0.3） | ESM-only；`@vue/devtools-api` v8 显式安装 | 中 |
| Naive UI | **2.45.3** | Vue 3.5 兼容；CSS-in-JS 依赖 `style-src 'unsafe-inline'` | 高 |
| Node | **22.12+**（22.x LTS） | Vite 8 硬性要求 | 高 |
| pnpm | **12.28.0**（或 11.28.x） | 以 `pnpm -v` 为准；`packageManager` 固定 | 中 |
| vue-router | **5.5.1** | 与 Vue 3.5 配套 | 中 |

**SAS refresh token 结论与兜底**

- 轮换：`TokenSettings.builder().reuseRefreshTokens(false)` 显式开启；默认 `true` 会重复使用同一 refresh token。
- 重用检测：SAS 不会在检测到旧 token 重放后撤销新 token；需自研 token family 历史表（只存 SHA-256），或在 BFF 层集中处理。
- 公开客户端：默认不签发 refresh token；S1 的 demo client 用机密 Web / BFF。公开 SPA 若必须持有 refresh token，需要自定义 token endpoint / provider，工期与风险单独评审。
- 授权码重用检测与 refresh token 重用检测不是同一机制，不要混淆。
- 自研兜底最小设计：`oauth2_refresh_token_history(token_hash, family_id, authorization_id, client_id, user_id, issued_at, rotated_at, status)`；签发 / 轮换同事务写入；命中 `ROTATED` / `REVOKED` 时删除该 family 下全部 `oauth2_authorization`，写审计，返回 `invalid_grant`。仅存哈希。

**Boot 4 / Security 7 对 S1 的直接影响**

- `HttpSecurity.and()` 移除，强制 Lambda DSL；`authorizeRequests` 改 `authorizeHttpRequests`；`AntPathRequestMatcher` / `MvcRequestMatcher` 改 `PathPatternRequestMatcher`，`**` 只能在模式末尾。
- SAS 并入 Security 7：`OAuth2AuthorizationServerConfigurer` 包路径变化；`applyDefaultSecurity(...)` 与 `authorizationServer()` 静态工厂已删除；协议链必须 `@Order(Ordered.HIGHEST_PRECEDENCE)`，否则 `/oauth2/token` 会被登录链拦截。
- 不要用 `http.csrf(csrf -> csrf.spa())` 作为最终方案：它会覆盖自定义 `CsrfTokenRepository`，且 header 名与本设计不符。显式配置 repository + `CsrfTokenRequestHandler`，使用 `X-CSRF-TOKEN` 与 `/api/v1/csrf`；登录旋转 session 后前端重新取 token。
- `SessionIdGenerator` 仍是 Spring Session 接口；自定义 256 位后用 Flyway 把 `SPRING_SESSION.SESSION_ID` 建为 `VARCHAR(64)`，并实测 `changeSessionId()` 与 Spring Session JDBC 的交互（旧行删除、属性保留）。
- Jackson 3 成为默认：`SecurityJackson2Modules` → `SecurityJacksonModules`；`oauth2_authorization.attributes` 存自定义 principal 时需自定义 `JsonMapper` 与 `PolymorphicTypeValidator`，否则重启后反序列化失败。
- OAuth2 starter 改名：`spring-boot-starter-security-oauth2-client` / `...-resource-server` / `...-authorization-server`。
- `JwtTypeValidator` 默认只接受 `typ=JWT` 或缺失；若 access token 使用 `at+jwt`，需注册自定义 validator。

**需要批准的 design.md 勘误**

| # | design.md 位置 | 现状 | 计划采用 | 原因 |
| --- | --- | --- | --- | --- |
| D1 | §2.1 | Spring Authorization Server 2.x | Security 7.1.3 内置 Authorization Server | 2.x 无 GA，已并入 Security 7 |
| D2 | §2.1 | JUnit 5 | JUnit Jupiter 6 | Boot 4.1 管理 JUnit 6 |
| D3 | §4.4 | 公开 SPA 按需签发 refresh token | 默认 BFF；M1-03 实测 SAS 行为后确认；若实际会签发，再决定是否恢复公开 refresh；必须支持时自研 | SAS 默认不向 public client 签发 |
| D4 | §8.2 | Spring Session JDBC 默认 schema | 自建 `PRIMARY_ID` / `SESSION_ID VARCHAR(64)`，`initialize-schema=never` | 256 位会话 ID 超出 `CHAR(36)` |
| D5 | §2.1 | Flyway（未指定 starter） | `spring-boot-starter-flyway` + `flyway-mysql` | Boot 4 自动配置拆分 |
| D6 | §2.1 | MyBatis-Plus 3.5.13+ | 3.5.18.1（最低 3.5.13） | Boot 4.1 适配与分页依赖 |
| D7 | §10.4 | CSRF 仅描述 SPA token | 显式 repository + request handler，禁用 `csrf.spa()` | 避免覆盖自定义 repository |
| D8 | §8.2 / §4.4 | 未提 Jackson 3 / JDBC 序列化 | 自定义 principal 需 `JsonMapper` + `PolymorphicTypeValidator`；owner 为 `common/config/JacksonConfig`（S1-M1-05） | Security 7 默认 Jackson 3 |

> 以上 8 项在批准本计划时一并确认；确认后写 `docs/adr/0001-runtime-versions.md`，并同步修订 `design.md` 对应段落。未确认前不得在实现中静默偏离。

**S1-03 必须验证的清单**

1. `mvnw dependency:tree` / `help:effective-pom`：Security 7.1.3、SAS 7.1.3、Spring Session 4.1.2、Flyway 12.4.0、Testcontainers 2.0.5、JUnit 6.0.3、MyBatis-Plus 3.5.18.1 无混版。
2. 空库 Flyway 迁移：`SPRING_SESSION.SESSION_ID` 宽度 ≥ 64；`oauth2_registered_client` / `oauth2_authorization` / `oauth2_authorization_consent` 三表存在。
3. SAS 轮换：`reuseRefreshTokens(false)`；旧 token 刷新返回 `invalid_grant`；新 token 可用；重放旧 token 后新 token 是否仍有效（预期仍有效）。
4. 公开 PKCE 客户端：实际检查 token 响应是否含 `refresh_token`；记录并决定 BFF / 自研。
5. 并发刷新同一 token：记录成功 / 失败数量，拍板 grace window。
6. JDBC + Jackson 3：重启后 refresh 仍可用；自定义 principal 可反序列化；删除 `oauth2_authorization` 后 refresh 立即失效、introspect `inactive`；禁用用户后 refresh 拒绝。
7. 会话固定 + CSRF：登录前后 session id 变化、旧行删除、属性保留；`/api/v1/csrf` 在登录前后重新取 token；缺 token / 错 token / 异常 Origin 均 403。
8. 安全回归：Boot 4.1.3 的 CVE-2026-59414 回归（Actuator 尾斜杠）、Security 7.1.3 的 CVE-2026-59273 回归；JWT `typ` / `alg` 校验。

> 上表为调研起点；S1-03 必须在真实构建中钉死版本并写 `docs/adr/0001-runtime-versions.md`。无法验证的版本不得进入 `pom.xml` 的 release 分支。

### 4.2 本地开发

```text
浏览器 :5173 (Vite dev)
   ├─ /api, /oauth2, /.well-known, /connect, /internal → 代理到 :8088
   └─ 其余 → Vite

Spring Boot :8088 ← MySQL :3306 / Redis :6379（compose.dev.yaml）
```

命令：

```bash
# 基础设施
podman compose -f deploy/compose.dev.yaml up -d

# 后端
./mvnw -f server-java/pom.xml spring-boot:run -Dspring-boot.run.profiles=local
# Windows: mvnw.cmd ...

# 前端（Node >= 22.12，Vite 8 硬性要求）
node -v
corepack enable
pnpm --dir web install
pnpm --dir web dev
```

本地 HTTP 下 `Secure` Cookie 不会发送，使用 `SHYID_COOKIE_SECURE=false` 和开发 Cookie 名 `SHYID_SESSION`；生产必须恢复 `__Secure-SHYID_SESSION`。该差异只允许出现在 `application-local.yml`。

### 4.3 构建与打包

- 前端：`pnpm --dir web build` 产出 `web/dist`。
- 后端：Maven profile `frontend` 运行 `pnpm install --frozen-lockfile && pnpm build`，把 `web/dist` 复制到 `target/classes/static`（不写回 `src/main/resources`，避免污染源码）；默认 profile 不构建前端。
- 容器：`deploy/Containerfile` 多阶段构建（Node 22.12+ → Maven/JDK 21 → JRE 21），运行用户 UID 10001，`read_only`、`tmpfs /tmp`、`cap_drop: ALL`、`no-new-privileges`。
- SPA 回退：`SpaWebConfig` 只回退未命中的非静态路径；显式排除 `/api/**`、`/oauth2/**`、`/.well-known/**`、`/internal/**`、`/connect/**`、`/badges/**`、`/healthz`；`/docks/{dockNo}` 走 SPA 回退。
- `/badges/*.svg` 在 S6 由静态资源处理器显式服务，`Content-Type: image/svg+xml` + 长缓存，`Cache-Control: public, max-age=31536000, immutable`。

### 4.4 配置与环境变量

- 配置通过 `@ConfigurationProperties` record 绑定，禁止散落 `@Value`。
- 所有密钥只从环境变量 / Podman secrets 读取：`SHYID_ENCRYPTION_KEY`、`DB_PASSWORD`、`REDIS_PASSWORD`、`SSL_KEY_STORE_PASSWORD`、支付/第三方密钥。
- `.env` 不提交；`deploy/.env.example` 只放占位符。
- 日志禁止输出密码、Cookie、Authorization、token、client secret、卡密明文、微信 code、完整 IP。

## 5. 前端视觉系统

覆盖 S1 前端；停靠验证页属于 S6，此处先定视觉与 token；consent 由服务端渲染，但复用同一套 token。

### 5.1 方向选择：选「岸线」

两个提案：

- **A「夜港」**：深海墨底、一盏信标粉，登录与 consent 像夜里进港。隐喻强，但中文小字与长表格在暗底疲劳，管理台必须另做浅色，实际变成两套系统，也接近「近黑 + 单一高亮」的通用套路。
- **B「粉岸」**（选定）：粉雾白为岸、墨梅色为字，全页只一枚霓粉光点与一条 1px 停靠线，公开页不用卡片；深色只作「值班窗」，用于登录品牌块与停靠编号牌。浅底不稀奇，识别度压在停靠线、不对称栅格和一点克制的粉上。

选 B 的理由：Shy港、停靠、停靠编号是 ShyID 独有的词，把「靠岸」做成骨架，通用 SaaS 不会这么做；「Shy 的安静 + 一点 Shine」也只该有一颗光点。粉色是用户指定的主强调，但只用于光点、关键填充和 VIP 语义，不让整页变成粉色 SaaS。自查：无奶油 / 衬线 / 陶土色，不是近黑 + 荧光绿，无报纸细线、全大写 eyebrow、字距标签、箭头按钮；公开页零卡片；等宽只给编号。

### 5.2 Token

| 名称 | Hex | 用途 |
| --- | --- | --- |
| 粉雾 `--mist` | `#FBF3F4` | 页面底 |
| 墨梅 `--ink` | `#2C1B24` | 正文、深色面、主按钮 |
| 霓粉 `--beacon` | `#D9557E` | 光点、关键填充、深底强调 |
| 绛玫瑰 `--rose` | `#9B3B5F` | 链接、焦点、VIP 语义 |
| 暗珊瑚 `--reef` | `#A32E3E` | 错误、危险 |
| 灰梅 `--silt` | `#6D5A62` | 次要文字 |
| 青玉 `--jade` | `#2F6B62` | 成功、已停靠（语义色） |

霓粉不作浅底小字（对比不足），浅底链接与焦点用绛玫瑰；青玉只表达成功 / 在线状态。公开页 Tailwind 只映射这些 CSS 变量，不另立色板。

字体均 SIL OFL-1.1，自托管 woff2，禁 CDN：品牌句 / 空状态用**霞鹜文楷**，界面与正文用**思源黑体** 400 / 600，停靠编号、client_id、一次性密码用 **Noto Sans Mono**。`pyftsubset` 按 GB2312 常用字 + 界面词表切片，`unicode-range` 懒加载，`font-display: swap`，仓库保留 OFL 文件；字体由 `default-src 'self'` 放行。

正文 16/28，行宽 608px（约 38 字）；辅助 13/22；页面标题 32/44；小节 18/28；管理台 14/22；中文不加字距。间距基数 4：4 / 8 / 12 / 16 / 24 / 32 / 48 / 64；12 栏、1120 宽、24 槽。圆角：控件 3、结构面 0、光点与状态 999。阴影只给弹层：`0 16px 40px rgba(44,27,36,.16)`。焦点：2px 绛玫瑰 + 2px 偏移 + 1px 白隔断，深底换霓粉。

### 5.3 页面布局

#### 登录

```text
┌──────────────────────────────────────────────────────┐
│ ShyID                                       [注册]    │
│                                                       │
│   每个 Shy，                    欢迎回来，Shy友        │
│   都有自己的 Shine。            用户名                 │
│         ●                       ┌─────────────────┐   │
│   ──────┴────────────────────   │                 │   │
│   登录后回到你停靠的 Shy港       └─────────────────┘   │
│                                 密码                   │
│                                 ┌─────────────────┐   │
│                                 │                 │   │
│                                 └─────────────────┘   │
│                                 [   登录 ShyID    ]   │
│                                 还没有 ShyID？用邀请码注册│
└──────────────────────────────────────────────────────┘
```

7/5 两栏：左栏品牌句与靠岸线，右栏 360px 表单；全部左对齐，标签在上，按钮与输入同宽。窄屏单列，品牌句压成一行，表单在前。

#### consent（服务端渲染）

```text
┌──────────────────────────────────────────┐
│ ShyID                                     │
│                                           │
│  ┌────┐  Shy港「画室」请求访问你的        │
│  │logo│  ShyID 名片                       │
│  └────┘     ●                             │
│  ───────────┴──────────────────────────   │
│  它将获得                                 │
│  ShyID 名片        名字、头像             │
│  Shine 会员        微光                   │
│  光点              余额（只读）            │
│                                           │
│  [ 允许停靠 ]     [ 暂不允许 ]            │
│  可在「已停靠的 Shy港」随时撤销。          │
└──────────────────────────────────────────┘
```

560px 单列，整块居中、内部左对齐；scope 用定义列表，值右对齐，按钮左起。复用同一 tokens，app logo 走 `img-src https:`，不引外链 CSS / JS，表单 POST 带 CSRF。

#### 停靠验证 `/docks/{dockNo}`

```text
┌────────────────────────────────────────────┐
│ ShyID                            停靠验证   │
│                                            │
│         ●                                  │
│  ───────┴───────────────────────────────   │
│   ┌──────┐   画室                          │
│   │ logo │   在港 · 停靠于 2026-11-02      │
│   └──────┘                                 │
│   ┌──────────────────────────────────┐     │
│   │ No. SHY-8F3KQ2MD                 │     │
│   └──────────────────────────────────┘     │
│   该编号由 ShyID 签发，仅表示技术接入，     │
│   不代表 ShyID 对业务内容的认可。           │
└────────────────────────────────────────────┘
```

520px 列居中、文字左对齐；全页唯一容器是墨梅底编号牌，编号用等宽。离港时只留「编号无效或已离港」与固定免责句。

#### 账户首页

> 以下为账户首页的目标形态；S1 只实现名片、安全与设备，光点 / 停靠区随 S3 / S2 填充。

```text
┌──────────────────────────────────────────────────────┐
│ ShyID  我的 ShyID  安全  登录设备  已停靠   [管理台]   │
│                                                       │
│  我的 ShyID · 阿岸                     [编辑名片]      │
│  ───────────────●──────────────────────────────────   │
│  @an    Shine 微光   在岸                              │
│                                                       │
│  最近光点                             光点罐           │
│  +5   亮一下            12-09         128 光点         │
│  −20  画室              12-08         [亮一下]         │
│  ─────────────────────────────────────────────────    │
│  已停靠的 Shy港 3 个                          管理     │
│  画室 / 笔记 / 相册                                    │
└──────────────────────────────────────────────────────┘
```

顶栏通栏；身份带只有一条底线、不做卡片；下接 8/4 分栏，左流水、右光点罐，数字与日期右对齐。移动端单列，导航移到底部。

#### 管理台 shell

```text
┌───────────┬──────────────────────────────────────────┐
│ ShyID 管理台│  Shy友（用户）     [搜索]  [新建邀请码]   │
│           │  ──────────────────────────────────────   │
│ 概览       │  用户名  角色   状态   最后登录    操作    │
│ Shy友 ●   │  an      USER   在岸   12-09       ⋯      │
│ Shy港      │  bo      ADMIN  离岸   12-02       ⋯      │
│ 光点       │                                           │
│ Shine 会员 │  ‹ 1 2 3 ›           共 128 位 Shy友       │
│ 卡密       │                                           │
│ 审计       │                                           │
└───────────┴──────────────────────────────────────────┘
```

208px 浅底导航 + 流式内容；当前项用光点标记，内容左对齐、操作列右对齐。筛选压成一行，表格 36px 行高，无卡片、无斑马纹。

### 5.4 记忆点

**「靠岸光点」**：每页一颗 6px 霓粉点，停在 1px 停靠线上，标记该页的身份锚点（登录 = 品牌句、consent = 应用、停靠页 = 编号、账户 = 姓名、管理台 = 当前导航）。亮即 Shine，停即停靠，一颗即 Shy。首次进入 240ms 画线淡入，签到成功只闪一次；`prefers-reduced-motion` 下全部静态。

### 5.5 管理台主题

Naive 只维护一份 `GlobalThemeOverrides`：primary = 墨梅、success = 青玉、warning = `#8A5A16`、error = 暗珊瑚、borderRadius = 3、fontSize = 14；焦点环用绛玫瑰。表格 `size="small"`、36px 行、固定表头、分页右对齐，不逐组件深改。Naive 的 CSS-in-JS 依赖 CSP 已允许的 `style-src 'unsafe-inline'`。共享色彩语义、字体、圆角、焦点环、状态词（在岸 / 离港 / 停用）；不共享文楷、展示字号、608 阅读列、大留白，改用 4 / 8 / 12 密度与全宽；霓粉只留作导航当前项。

### 5.6 文案

按钮 = 动词 + 对象；错误说明发生了什么、怎么恢复；空状态给出下一步；展示名优先，技术名只在管理台括号对照。

- 「登录 ShyID」；失败：「登录没有成功。请检查用户名和密码；连续 5 次失败会锁定 15 分钟。」
- 「注册一个 ShyID」；邀请码错：「这个邀请码不能用，请向给你邀请码的人确认。」
- 强制改密标题「先换一个只有你知道的密码」，按钮「保存并继续」；不一致：「两次输入不一致，请重新输入。」
- 签到「亮一下」；成功：「亮了。光点罐 +5。」
- 设备空态：「还没有其他设备登录你的 ShyID。看到不认识的设备，撤销它并改密码。」
- consent：「允许停靠」/「暂不允许」；「可在『已停靠的 Shy港』随时撤销。」
- 停靠页无效：「编号无效或已离港」，后接固定免责句。
- 管理台空态：「还没有 Shy友。创建邀请码，邀请第一个 Shy友。」

### 5.7 无障碍

正文 ≥ 4.5:1（墨梅 / 粉雾约 13:1，绛玫瑰约 6.8:1，灰梅约 5:1），图形与边框 ≥ 3:1；霓粉在浅底只作填充与状态点。交互元素 `:focus-visible` 必须显示焦点环；输入须有可见 label，必填写明，不用 placeholder 代替；错误加 `aria-invalid` 与 `aria-describedby`，表单顶部给可跳转摘要，不只靠红色。管理台加 skip link；公开页触控 ≥ 44px，管理台 ≥ 32px。

### 5.8 S1 前端任务

> FE-xx 是前端工作视角的任务包；执行时与 §6.3 / §6.4 的 S1-M1/M2 任务合并排期，不重复计工作量。

| ID | 任务 | 关键文件 | 完成定义 |
| --- | --- | --- | --- |
| FE-01 | Token 与字体 | `web/src/styles/tokens.css`、`fonts.css`、`web/public/fonts/` | 色板 / 字阶 / 间距 / 圆角 / 阴影 / 焦点环成变量；woff2 同源、OFL 入库、无外链 |
| FE-02 | 骨架与路由 | `web/src/main.ts`、`App.vue`、`router/index.ts`、`PublicLayout.vue` | 公开布局、登录守卫、强制改密跳转、404 |
| FE-03 | 登录 | `views/auth/LoginView.vue` | 登录、锁定与错误文案、`returnTo` 白名单、键盘可提交 |
| FE-04 | 邀请码注册 | `views/auth/RegisterView.vue` | 邀请码 / 用户名 / 密码校验，错误回显 |
| FE-05 | 首次强制改密 | `views/auth/ChangePasswordView.vue` | 不可跳过；成功回账户并提示其他设备下线 |
| FE-06 | 账户首页 / 名片 | `views/account/ProfileView.vue`、`components/MeCard.vue` | 读写 `/me`；纯文本渲染；可编辑显示名 / 头像 / 简介 |
| FE-07 | 安全与设备 | `views/account/SecurityView.vue`、`views/account/SessionsView.vue` | 改密、会话列表、撤销单台 / 全部；二次确认 |
| FE-08 | API 客户端与 CSRF | `api/http.ts`、`csrf.ts`、`errors.ts` | CSRF 内存持有并加头；401 / 403 / 409 与 requestId 统一；无凭证入 storage |
| FE-09 | 管理台 shell | `views/admin/AdminLayout.vue`、`styles/admin-theme.ts` | 208px 导航、角色守卫、主题覆盖、small 密度 |
| FE-10 | 管理台用户 | `views/admin/UsersView.vue`、`views/admin/UserDetailView.vue` | 搜索分页、角色 / 状态、临时密码只显示一次 |
| FE-11 | 管理台应用 / client | `views/admin/AppsView.vue`、`views/admin/AppDetailView.vue` | dock_no 展示、secret 只显示一次、协议字段只读 |
| FE-12 | consent 服务端页 | `server-java/src/main/resources/templates/oauth2/consent.html`、`web/src/styles/consent.css` | 同 token、scope 展示名、允许 / 拒绝 POST、键盘与 AA；`consent.css` 作为独立 Vite entry 以固定文件名输出到 `static/css/` |
| FE-13 | Playwright 冒烟 | `web/e2e/s1.spec.ts`、`playwright.config.ts` | 登录 → 改密 → 账户 → 撤设备；注册；管理台；consent；CSRF 头 |

### 5.9 自查结论

放弃「夜港」因其暗底会迫出两套主题并撞上近黑高亮套路；「粉岸」把 §2.4 的 Shy港 / 停靠词汇直接转成版式，公开页零卡片、单一粉色只给光点与关键状态，避开列出的全部通用 AI 套路。字体均为 OFL 可自托管，consent 不引入 Vue 或外链，管理台与公开页只共享语义层 token。

## 6. S1 详细计划

### 6.1 范围与验收门槛

S1 = M1 + M2：

- **M1**：工程骨架、Flyway、账号 / 邀请码 / 会话 / CSRF / 安全头、Redis 登录限流、Podman Compose。
- **M2**：OIDC 全部端点 + consent + 撤销、管理台最小集（用户 / 应用 / client）、第三方测试客户端。

**S1 验收门槛（设计 §12.1）**：第三方测试客户端半天内跑通「ShyID 登录」；§10.11 中会话 / CSRF / CORS / CSP / OIDC 各项通过。

### 6.2 Flyway 迁移编号（一次性预留）

| 版本 | 文件 | 归属切片 | 内容 |
| --- | --- | --- | --- |
| V1 | `V1__core_auth.sql` | S1 | `users`、`invites`、`user_mfa`、`mfa_recovery_codes`、`settings`、`audit_logs`、`rate_limit_counters`、`idempotency_keys` |
| V2 | `V2__spring_session.sql` | S1 | `spring_session`、`spring_session_attributes`（`PRIMARY_ID` / `SESSION_ID` 均 `VARCHAR(64)`） |
| V3 | `V3__oauth2_server.sql` | S1 | `oauth2_registered_client`、`oauth2_authorization`、`oauth2_authorization_consent`、`oauth2_refresh_token_history`（自研重用检测用） |
| V4 | `V4__apps_and_clients.sql` | S1 M2 | `apps`、`app_clients` |
| V5 | `V5__app_memberships.sql` | S2 | `app_memberships` |
| V6 | `V6__app_usage.sql` | S2 | `app_usage_events`、`app_usage_daily` |
| V7 | `V7__outbox_events.sql` | S2 | `outbox_events`（后续切片共用） |
| V8 | `V8__points.sql` | S3 | `point_accounts`、`point_transactions` |
| V9 | `V9__vip.sql` | S4 | `vip_plans`、`user_vip_subscriptions` |
| V10 | `V10__payment.sql` | S5 | `payment_orders`、`payment_refunds`、`payment_callbacks` |
| V11 | `V11__user_identities_webhooks.sql` | S6 | `user_identities`、`app_webhooks`、`webhook_deliveries` |
| V12 | `V12__cards.sql` | S7 | `card_batches`、`cards` |

`rate_limit_counters` 是 Redis 故障时的数据库兜底计数表（键哈希 + 窗口 + 计数），属于运维数据，不承载业务事实；实现设计 §2.5 的降级策略。`idempotency_keys(scope, idem_key, request_hash, response_ref, status, created_at, expires_at)` 是 S5 / S7 共用的请求幂等表，唯一 `(scope, idem_key)`；同键不同参返回 409。`oauth2_refresh_token_history` 只存 token 的 SHA-256 与 family，用于 SAS 未提供重用检测时的自研兜底（见 §4.1）。

**幂等 scope 约定（冻结）**：S5 创建订单 `scope = payment.order:{userId}`；S7 批量生成卡密 `scope = card.batch:{adminUserId}`。`request_hash` = 规范化后的 actor + endpoint + 路径参数 + 请求体的 SHA-256；`response_ref` = 订单 ID / 批次 ID；`status` = PROCESSING / COMPLETED。不同用户、不同端点、不同操作不得共用 scope；测试必须覆盖「跨用户同键」「跨端点同键」不串单。

> **迁移顺序纪律**：迁移按版本号顺序合并，不按切片完成时间。S1 的 V1–V4 未合并前，S2–S7 的 worktree 不得向共享库应用 V5+；每个 worktree 用临时数据库，CI 每次全新库 `flyway migrate` + `validate`。

### 6.3 M1 任务（文件级）

| ID | 任务 | 关键文件 / 类 | 完成定义 |
| --- | --- | --- | --- |
| S1-M1-01 | 仓库骨架与规范 | `README.md`、`.editorconfig`、`.gitattributes`、`.env.example`、目录结构 | LF + UTF-8 无 BOM；README 可照做启动；`.gitignore` 覆盖 `target/`、`web/dist/`、`.env` |
| S1-M1-02 | 后端骨架 | `server-java/pom.xml`、`mvnw`、`ShyIdApplication`、`application*.yml`、`ShyIdProperties` | local profile 启动；`GET /healthz` 200；JSON 日志含 requestId |
| S1-M1-03 | 版本钉死 ADR | `docs/adr/0001-runtime-versions.md`、最小 SAS 冒烟测试 | Boot 4.1.3+ / Security 7.1.3 / SAS 7.1.3 / Spring Session 4.1.x / Flyway starter / MyBatis-Plus 3.5.18.1 实际编译通过；effective POM 无混版；SAS 轮换 / 重用检测 / 公开客户端 refresh 结论与 §4.1 D1–D8 勘误落 ADR |
| S1-M1-04 | 核心迁移 V1 | `V1__core_auth.sql`、`user/model/User.java`、`mapper/UserMapper.java` | MySQL 8.4 全新库 `flyway migrate` 通过；`lower(username)` 生成列唯一索引生效；`rate_limit_counters` / `idempotency_keys` 可用；`balance` 等后续切片约束在对应切片验证 |
| S1-M1-05 | 会话与 SAS 迁移 V2/V3 | `V2__spring_session.sql`、`V3__oauth2_server.sql`、`common/config/JacksonConfig` | 自建 Spring Session schema：`PRIMARY_ID` / `SESSION_ID` 均 `VARCHAR(64)`、`PRINCIPAL_NAME` 索引、attributes 外键，`initialize-schema=never`；V3 含 `oauth2_refresh_token_history`；SAS JDBC 仓库启动成功；集成测试写入 / 读出会话与客户端；Jackson 3 下重启可反序列化 |
| S1-M1-06 | 分层与 ArchUnit | `common/persistence/MyBatisConfig`、`ArchitectureTest` | controller/job/consumer 不得依赖 mapper；service 签名不得出现 `Map`；测试在 CI 中失败即阻断 |
| S1-M1-07 | 安全基线 | `common/config/SecurityConfig`、`common/security/SpaCsrfTokenRequestHandler`、`AbsoluteSessionTimeoutFilter`、`SessionIdGenerator`、`RecentAuthenticationGuard` | Cookie：`__Secure-SHYID_SESSION`、HttpOnly、Secure、SameSite=Lax、host-only、无 Max-Age；显式 CSRF repository + request handler（不用 `csrf.spa()`），同时接受 `X-CSRF-TOKEN` 与 `_csrf` 表单参数，登录后重新取 token；`lastAuthenticationAt` 支持敏感操作再认证；§10.11 会话 / CSRF / CORS / CSP / 安全头条目通过 |
| S1-M1-08 | 本地账号 | `auth/controller/AuthController`、`auth/service/LocalAuthService`、`user/service/InviteService`、`OwnerBootstrapRunner` | 站长初始化；邀请码注册；登录 / 登出 / `/me` / 改密；首次强制改密；用户名 3–24 / 保留字 / 大小写不敏感唯一；密码 10–128、Argon2id；改密要求最近认证；失败不区分「用户不存在 / 密码错」 |
| S1-M1-09 | 会话管理 | `auth/controller/SessionController`、`auth/service/SessionService` | 按用户列出设备；撤销单个 / 全部其他会话；撤销后请求立即 401；撤销全部要求最近认证 |
| S1-M1-10 | Redis 限流与锁定 | `common/ratelimit/RateLimiter`、`RedisSlidingWindowRateLimiter`、`DbRateLimitFallback` | 登录按 IP + 用户名计数；5 次失败锁 15 分钟；成功重置；Redis 停止时回退 DB 计数且核心登录可用 |
| S1-M1-11 | 审计与可观测 | `common/audit/AuditService`、`common/web/RequestIdFilter`、`GlobalExceptionHandler` | 登录 / 锁定 / 改密 / 注册 / 会话撤销写审计；错误响应带 requestId；日志无敏感字段 |
| S1-M1-12 | 前端骨架 | `web/src/api/http.ts`、`csrf.ts`、`types.ts`、`router/index.ts`、`stores/auth.ts`、`styles/tokens.css`、`web/vite.config.ts` | Vite 8 / Rolldown + Pinia 4 + vue-router 5 + Naive 2.45 最小构建通过（失败写 ADR 并回退）；Vite 代理可用；CSRF token 只在内存；localStorage / sessionStorage 无凭证；未登录跳转保留本地 `returnTo` |
| S1-M1-13 | 登录 / 注册 / 强制改密 | `views/auth/LoginView.vue`、`RegisterView.vue`、`ChangePasswordView.vue` | 邀请码注册、登录、首次登录强制改密；表单错误可读；键盘可完成 |
| S1-M1-14 | 账户最小页 | `views/account/ProfileView.vue`、`SecurityView.vue`、`SessionsView.vue`、`AccountLayout.vue` | 查看 / 编辑显示名、头像、简介；改密；查看并撤销会话 |
| S1-M1-15 | 管理台 shell | `views/admin/AdminLayout.vue`、`router` 管理区、角色守卫 | OWNER / ADMIN 可进入；USER 访问 `/admin` 被拒；仅隐藏按钮不作为权限 |
| S1-M1-16 | Compose 与镜像 | `deploy/Containerfile`、`compose.yaml`、`compose.dev.yaml`、`.env.example`、`deploy/scripts/` | `podman compose up -d` 起 app + mysql + redis；健康检查通过；非 root / 只读根 / cap_drop 生效；Redis requirepass + AOF + 数据卷；生产 MySQL / Redis 不发布端口；原生 TLS + certbot 续期脚本落入 `deploy/scripts/`（证书可后置） |
| S1-M1-17 | M1 测试与 CI | 测试类、`.github/workflows/ci.yml` | 单测 + Testcontainers 集成测试 + 前端 build；CI 阻断失败 |
| S1-M1-18 | M1 验收 | 验收记录 `docs/ops/s1-acceptance.md` | 站长登录闭环、注册、会话撤销、Redis 降级、安全头全部通过 |

**M1 关键实现决定**

- **CSRF**：GET `/api/v1/csrf` 返回 `{ token, headerName }`；token 存会话，前端只放内存；所有 POST/PUT/PATCH/DELETE 带 `X-CSRF-TOKEN`。登录、登出、绑定、改密、管理操作全部纳入。
- **会话超时**：登录时按角色设置 `maxInactiveInterval`（普通 7 天 / 管理 30 分钟），绝对超时用会话属性 + `AbsoluteSessionTimeoutFilter` 判定（普通 30 天 / 管理 12 小时）；不使用 remember-me，不设 Cookie `Max-Age`。
- **会话 ID**：自定义 `SessionIdGenerator`，32 字节安全随机 Base64URL；登录成功旋转 ID，删旧会话。
- **登录限流降级**：`RateLimiter` 接口两种实现；Redis 异常时写 `rate_limit_counters` 并告警，核心登录 / 积分 / VIP 事务不依赖 Redis。
- **SPA 回退**：不吞 `/api`、`/oauth2`、`/.well-known`、`/internal`、`/connect`、`/badges`；`/docks/{dockNo}` 留给前端路由。前端 401 只允许跳转到站内路径，防开放重定向。
- **日志**：结构化 JSON 到 stdout；IP 只存哈希；UA 截断；唯一例外是首次初始化随机站长密码，只打印一次且强制改密。

### 6.4 M2 任务（文件级）

| ID | 任务 | 关键文件 / 类 | 完成定义 |
| --- | --- | --- | --- |
| S1-M2-01 | 应用与客户端模型 | `V4__apps_and_clients.sql`、`app/model/App.java`、`app/service/AppService` | `app_id` / `dock_no` 服务端生成且不可变；`app_clients` 不复制 redirect URI / scopes；协议字段只存在 `oauth2_registered_client` |
| S1-M2-02 | 管理端用户 API | `admin/controller/AdminUserController` | 用户搜索 / 详情 / 禁用 / 角色 / 临时密码；禁用同事务撤销全部会话与该用户所有 `oauth2_authorization` / consent，refresh 拒绝非 ACTIVE；OWNER 不可被禁用 / 删除 / 降级最后一个；全部审计 |
| S1-M2-03 | 管理端应用 / 客户端 API | `admin/controller/AdminAppController`、`ClientService`、`app/security/AppClientStateRepository` | 创建 app / client；secret 只显示一次、`{bcrypt}` 存储、可轮换；redirect URI 精确匹配；WEB / PUBLIC 强制 `requireAuthorizationConsent(true)`、PUBLIC 强制 PKCE、SERVICE 仅 client_credentials；kind 与 grant 不一致拒绝；`app_clients.enabled` / `apps.status` 通过自定义 `RegisteredClientRepository` fail-closed，禁用后 token 请求拒绝 |
| S1-M2-04 | Authorization Server 配置 | `auth/oidc/AuthorizationServerConfig`、`JwkConfig`、`OAuth2AuthorizationService` / consent 仓库、`auth/oidc/RefreshTokenFamilyService` | 按 Security 7.1.3 DSL 配置（无 `applyDefaultSecurity`；协议链 `@Order(HIGHEST_PRECEDENCE)`）；discovery 文档正确；授权码 + PKCE；授权码 TTL ≤ 60 秒；公开客户端强制 PKCE、默认不签发 refresh；禁止 implicit / 密码模式；授权响应默认 query，按 client 可启用 form_post；启用 `/oauth2/introspect`、`/oauth2/revoke`；consent 的 `principal_name` 固定为 user UUID；refresh 轮换 + 自研重用检测（V3 历史表，命中已轮换 token 撤销整条 family，写审计，返回 `invalid_grant`） |
| S1-M2-05 | Token claims | `auth/oidc/OAuth2TokenCustomizer`、`AppIdClaimValidator` | 所有 access token 写入 `app_id`（来自 client 所属 app，不接受请求传入）；无 `app_id` 的 token 被内部 API 拒绝（S2 验证）；ID token / userinfo 基础 claims 正确 |
| S1-M2-06 | 登录接入 OIDC | `auth/security/OidcLoginEntryPoint`、`RequestCache` 配置 | 未登录访问 `/oauth2/authorize` 跳到 `/login` 并保留原请求；登录后回到授权请求；登出清理 |
| S1-M2-07 | Consent 页 | `templates/oauth2/consent.html`、`auth/consent/ConsentController` | 服务端渲染（SAS 过滤链内）；展示应用名、scopes、请求的角色；表单渲染 `_csrf` 隐藏字段，安全链同时接受 header 与表单 token；拒绝回 `access_denied`；所有 WEB / PUBLIC 客户端因 S1-M2-03 的 `requireAuthorizationConsent(true)` 一律记录 consent |
| S1-M2-08 | 授权查看与撤销 | `auth/controller/ConsentController`（用户端）、`user/service/ConsentService` | `GET /api/v1/me/apps`；`DELETE /api/v1/me/apps/{appId}/consent` 同事务删除该用户在该 app 全部客户端的 `oauth2_authorization` 与 consent；撤销后 refresh token 失效、introspect 返回 inactive；审计 |
| S1-M2-09 | UserInfo 与登出 | `auth/oidc/UserInfoMapper`、`/connect/logout` | userinfo 返回设计 §4.4 的 claims；RP-initiated logout 指向 `/connect/logout`；本地登出 POST + CSRF |
| S1-M2-10 | 管理台最小页面 | `views/admin/UsersView.vue`、`AppsView.vue`、`AppClientsView.vue`、`DashboardView.vue`、`SettingsView.vue`、`AuditView.vue` | 列表 / 创建 / 禁用 / 角色 / 轮换 secret；一次性 secret 展示有明确警示；`/admin/dashboard` / `settings` / `audit` 最小查询；操作后刷新 |
| S1-M2-11 | Demo 客户端与接入文档 | `demo-client/`、`docs/integration/oidc-quickstart.md` | Node 22 + `openid-client` 的 BFF；按文档从零注册 app/client 到登录成功 ≤ 半天；文档含回调、state、nonce、退出、撤销 |
| S1-M2-12 | MFA（TOTP） | `auth/mfa/**`、`views/account/SecurityView.vue` | setup / enable / disable / 恢复码；secret AES-256-GCM；恢复码只展示一次、单次有效；**disable 与重新生成恢复码必须密码 + 当前 TOTP 或最近认证**，写审计；管理员建议启用但不强制；可顺延到 S2 开工前，不阻塞 S1 验收 |
| S1-M2-13 | S1 E2E 与安全验收 | Playwright 用例、`docs/ops/s1-acceptance.md` | 站长登录 → 建邀请码 → 注册 → 建 app/client → demo 登录 → consent → 账户撤销 → 登出全链路；§10.11 会话 / CSRF / CORS / CSP / OIDC / secret 条目通过 |
| S1-M2-14 | 管理端邀请码 | `admin/controller/AdminInviteController`、`views/admin/InvitesView.vue` | 创建 / 列表 / 禁用 / 删除；明文只返回一次；使用计数；CSRF；审计；S1 验收必须有产品内创建邀请码路径 |
| S1-M2-15 | 管理台基础 API | `admin/controller/AdminDashboardController`、`AdminSettingsController`、`AdminAuditController` | dashboard 概要；settings 白名单读写；audit 分页筛选；服务端 OWNER / ADMIN 校验；查询与修改审计 |

**M2 关键实现决定**

- **Consent 用服务端渲染**：`/oauth2/consent` 位于 Spring Authorization Server 过滤链内，待处理授权请求的状态由 SAS 持有，SPA 通过 API 复刻会引入第二份状态。用 Thymeleaf 渲染一张「停靠许可」页，复用前端 token 的 CSS，表单 POST 回 SAS；其余公开页与账户页仍是 SPA。该决定写入 ADR。
- **登录页仍是 SPA**：OIDC 入口只负责把未认证请求重定向到 `/login` 并保存原始请求；登录 API 成功后返回 `returnTo`，前端跳回授权端点。
- **JWK**：本地启动生成 RSA 密钥并持久化到忽略目录，生产从 `./data/certs` 或环境变量加载；JWKS 暴露公钥；预留 key id 轮换。
- **Jackson 3 / JDBC 序列化**：Security 7 默认 Jackson 3；`oauth2_authorization.attributes` 若存自定义 principal，必须配置 `SecurityJacksonModules` + `PolymorphicTypeValidator`，并把「重启后 refresh 仍可用」纳入 S1 验收。
- **secret 一次性展示**：`oauth2_registered_client.client_secret` 存 `{bcrypt}`；管理台创建 / 轮换响应是唯一明文出口，`Cache-Control: no-store`，不写日志。
- **客户端类型**：WEB 机密（推荐 BFF）、PUBLIC（强制 PKCE）、SERVICE（client credentials）；`app_clients.kind` 与 SAS grant types / authentication methods 必须一致。
- **Consent 记录是积分授权依据**：S1 起所有 WEB / PUBLIC 客户端都记录 consent，S3 的 spend / refund / 余额查询直接依赖这张表，不另建授权表。
- **Consent 关联链**：`oauth2_authorization_consent.registered_client_id` 指向 `oauth2_registered_client.id`，不是 `client_id`；校验链固定为 `registered_client_id → registered_client.id → client_id → app_clients.client_id`。`principal_name` 固定写 user UUID（ADR）：登录时 username 只作查找键，`Authentication.getName()` 返回 user UUID，否则用户名可改会导致授权断裂。
- **Refresh family**：装饰 `OAuth2AuthorizationService.findByToken(..., REFRESH_TOKEN)` 或刷新 provider 钩子；签发 / 轮换同事务写 V3 `oauth2_refresh_token_history`；命中 `ROTATED` / `REVOKED` 时删除该 family 下全部 `oauth2_authorization`、写审计、返回 `invalid_grant`；并发 grace window 由 S1-M1-03 拍板。
- **禁用即失效**：`app_clients.enabled=false` 或 `apps.status=DISABLED` 必须让 OIDC token 请求 fail-closed；不能只改 ShyID 自己的表而让 SAS 里的 registered client 继续有效。

### 6.5 S1 验收清单

- [ ] `podman compose -f deploy/compose.yaml up -d` 后 `/healthz` 200，MySQL / Redis 不发布公网端口。
- [ ] 站长首次登录 → 强制改密；OWNER 不可被删除 / 禁用 / 降级。
- [ ] 管理员创建邀请码 → 用户注册 → 登录 → 会话列表 → 撤销 → 立即 401；邀请码明文只显示一次。
- [ ] 登录失败 5 次锁定 15 分钟；换 IP 不锁死其他来源；错误信息不泄露用户是否存在。
- [ ] 停掉 Redis 后登录、会话、改密仍可用；限流降级为数据库计数。
- [ ] 改密 / 撤销全部会话在最近认证超时后被拒绝；重新输入密码后可完成。
- [ ] 禁用用户后旧会话 401、refresh `invalid_grant`、introspect `inactive`。
- [ ] 创建 app / client；secret 只出现一次；redirect URI 精确匹配；WEB / PUBLIC 强制 consent；禁用 client 后 token 请求失败。
- [ ] demo-client 完成授权码 + PKCE + state + nonce；consent 页展示正确、表单带 `_csrf`；拒绝授权返回 `access_denied`。
- [ ] access token 含 `app_id`；userinfo 返回 `sub` / `preferred_username` / 基础 claims。
- [ ] 用户撤销授权后 refresh token 失效、introspect `inactive`；已轮换 refresh token 重放会撤销整条 family（若走自研路径）。
- [ ] Cookie / CSP / HSTS（生产）/ nosniff / frame-ancestors / Referrer-Policy 全部符合 §10.11。
- [ ] 前端 localStorage / sessionStorage / URL 中无 token、client secret、服务令牌。
- [ ] 日志无密码 / Cookie / Authorization / token / secret / 完整 IP。
- [ ] 镜像非 root、只读根文件系统、cap_drop、no-new-privileges。

## 7. S2–S7 切片计划

### S2 — 应用成员 + 内部 API

- **依赖**：S1 验收通过：Flyway、`users`、OIDC 授权码 + consent + 撤销、管理台应用 / client、Redis 限流与审计骨架、`oauth2_registered_client` 为协议字段唯一来源。
- **范围**：应用成员与角色；首次授权自动授予 `source=DEFAULT`；JWT 写入 `app_id` / `app_roles`；`/internal/v1` 独立安全链（client credentials、scope、audience、强制 `app_id` claim、路径 `appId` 等于 claim）；consent 校验；按 client 限流与审计；用量上报与日聚合；`internal.user.directory` 默认不授予；管理端成员 / 用量；账号生命周期见 S2-12。不含积分、VIP、Webhook。
- **数据迁移**：`V5__app_memberships.sql`、`V6__app_usage.sql`、`V7__outbox_events.sql`（编号已预留）。V5 按 §8.3 的 `app_memberships` 主键 `(app_id, user_id, source)`；V6 建 `app_usage_events` + `app_usage_daily`；V7 建 `outbox_events`（§8.8）；S2 建表、写成员变更事件，并在 S2-11 建立 relay。脚本无显式提交。

**主要任务**

| ID | 任务 | 关键文件 / 类 | 完成定义 |
| --- | --- | --- | --- |
| S2-01 | 迁移与索引 | `V5__app_memberships.sql`、`V6__app_usage.sql`、`V7__outbox_events.sql` | 空库 Flyway 一次通过；表 / 索引 / 生成列对齐 §8.3、§8.8 |
| S2-02 | 成员与角色服务 | `app/service/AppMembershipService`、`AppMembershipMapper` | 按主键幂等授予；MANUAL / DEFAULT / VIP 互不覆盖；仅 ACTIVE 进入角色集合；成员变更同事务写 `outbox_events` |
| S2-03 | 首次授权默认角色 | `app/event/AppConsentGrantedListener`、`AppMembershipService.grantDefault` | 读取 `apps.settings.auto_grant_role`；首次 consent 建 DEFAULT 行；重复授权不重复 |
| S2-04 | Token claims | `auth/oidc/OAuth2TokenCustomizer` | 所有 JWT 带 `app_id`；`app_roles` 仅当前 app；不泄露其他 app 角色 |
| S2-05 | 内部安全链 + appId 守卫 | `integration/security/InternalApiSecurityConfig`、`InternalAudienceValidator`、`AppIdClaimGuard` | `/internal/**` 独立链；无会话 / CSRF / CORS；校验 aud / scope；无 `app_id` 或路径不符拒绝 |
| S2-06 | consent 校验 | `app/service/AppConsentService`、`app/model/AppApiSettings` | 按 `oauth2_authorization_consent.registered_client_id → oauth2_registered_client.id → client_id → app_clients.client_id` 关联；`principal_name` 必须是 user UUID；无授权 403 `user_not_authorized`；撤销即时生效；`apps.settings.api.allow_unauthorized` 默认 false、仅 FIRST_PARTY 可开、修改审计，开启时才豁免 consent |
| S2-07 | 限流与审计 | `integration/ratelimit/InternalRateLimiter`、`InternalAuditService` | Redis 滑动窗口；超限 429；审计 client / app / 路径 / 结果 / requestId，不记 token |
| S2-08 | 用量上报与聚合 | `integration/usage/UsageEventService`、`UsageDailyAggregator`、`UsageEventMapper` | `(app_id, idempotency_key)` 唯一；批量幂等；日聚合对齐 §8.3；90 天清理 |
| S2-09 | 内部控制器与 scope 默认集 | `InternalUserController`、`InternalDirectoryController`、`InternalAppMemberController`、`InternalUsageController`、`InternalScopeCatalog`；record DTO | 用户字段最小化（无 email）；directory 不在默认 scope；成员路径 appId 校验 |
| S2-10 | 管理端成员 / 用量 / 应用设置 | `admin/controller/AdminAppMemberController`、`AdminAppUsageController`、`AdminAppSettingsController` | 分页筛选；变更与查询写审计；`PATCH /api/v1/admin/apps/{appId}` 的 settings 白名单含 `api.allow_unauthorized`，默认 false、仅 FIRST_PARTY 可开、修改审计；其他未知键拒绝 |
| S2-11 | Outbox relay | `event/OutboxRelayJob` | `SELECT ... FOR UPDATE SKIP LOCKED` + Redis 锁；PENDING → 投递 → PUBLISHED / FAILED + 退避；S4 / S6 复用；核心流程不依赖 relay |
| S2-12 | 账号生命周期与 CLOSED 模式 | `admin/controller/AdminUserLifecycleController`、`user/service/UserLifecycleService` | 管理员创建用户（CLOSED）；删除规则：`status=DELETED`、`username=deleted_<随机>`（不释放原用户名）、清空密码 / 邮箱 / 头像 / 简介；撤销全部会话与 OIDC authorization / consent；删除 `user_identities` 与 token 密文；`app_memberships` 置 DISABLED、`user_vip_subscriptions` 置 CANCELLED；`point_accounts` / `point_transactions` 保留（账本永久，S3 接冻结语义）；审计保留；**最后一个 OWNER 不可删除 / 禁用**；补 `POST/DELETE /api/v1/admin/users`（design §9.3 缺，需同步勘误）；OPEN 模式按 Q4 后置；测试覆盖最后 OWNER、级联与账本保留 |

**接口清单**

- 变更 `GET /api/v1/me/apps`：增加成员来源 / 角色 / 过期时间。
- 变更 `POST /oauth2/token`、`GET /userinfo`：JWT 增加 `app_id`，按 scope 输出 `app_roles`。
- `GET/POST /api/v1/admin/apps/{appId}/members`；`PATCH/DELETE /api/v1/admin/apps/{appId}/members/{userId}`；`GET /api/v1/admin/apps/{appId}/usage`。
- `POST /api/v1/admin/users`（CLOSED 创建）、`DELETE /api/v1/admin/users/{id}`（软删除 / 匿名化）；design §9.3 需同步补这两条。
- `PATCH /api/v1/admin/apps/{appId}`（settings 白名单，含 `api.allow_unauthorized`）。
- `GET /internal/v1/users/{id}`；`GET /internal/v1/users`；`GET /internal/v1/apps/{appId}/members/{userId}`；`POST /internal/v1/usage/events`；`POST /internal/v1/usage/events/batch`；`GET /internal/v1/usage/summary`。

**测试**

- 单元：成员 source / 主键幂等、默认角色、claim 聚合、appId 守卫、consent 判定、usage 幂等。
- 集成：Testcontainers + MockMvc；A / B 两个 client credentials token；内部链 401 / 403；无会话可访问；批量上报重复不增行；日聚合核对；outbox PENDING → PUBLISHED。
- consent 关联：同一 app 两个 client、用户名变更后仍能找到 consent；`registered_client_id` 关联链正确。
- `allow_unauthorized`：默认 false；非 FIRST_PARTY 开启被拒；开启写审计；关闭后立即恢复 consent 校验。
- 安全：§10.11 内部 API / 应用隔离 / directory 项；无 IP 白名单；无浏览器 CORS；日志无 token。

**验收门槛**

对应 §12.1 S2「跨应用 token 被拒绝；无 `app_id` 的 token 被拒绝；`internal.user.directory` 默认不授予」，具体化：

- A 的 token 调 `/internal/v1/apps/B/...`，或用 body 传 B 的 `app_id` → 403 并审计；B 数据不返回。
- 去除 `app_id` claim 的 token → 401 / 403；audience 错误或 scope 不足 → 401 / 403。
- 新建 client 默认 scope 不含 directory；调用 → 403 `insufficient_scope`；显式授予需审计。
- 未 consent 的用户读取 → 403 `user_not_authorized`；撤销后立即拒绝；用量重复上报只计一次。

**风险 / 决策点**

- 默认角色触发点：consent 保存后同事务授予；若 SAS 事务边界不可控，退化为 after-commit + 幂等补偿，最迟 S2 开工钉死。
- audience 格式设计未定：默认取 `app_id` 作为每应用 audience，最迟 S2 开工钉死。
- `app_roles` 统一按 `status=ACTIVE` 且 `expires_at` 为空或未过期过滤（与 S4-08 一致）；避免 VIP 到期任务清理前的窗口把过期角色写进 claims。
- 管理端 `members/{userId}` 路径不含 source：默认只改 MANUAL 行，DEFAULT / VIP 只读；多 source 定位方式最迟 S2 开工确认。

### S3 — 积分

- **依赖**：S2（内部 API 框架、`app_id` / scope / consent、审计、限流、outbox 表、`apps.settings`）。
- **范围**：`point_accounts` / `point_transactions`、条件更新 + 行锁、不可变流水、`idem_scope` 应用内幂等、注册奖励、签到、内部 award / spend / refund / 余额、consent、应用限额、退款关联原流水、管理调整、对账、报表、前端光点罐 / 签到 / 流水 / 管理端。不含 VIP 订阅、支付、卡密、积分过期。
- **数据迁移**：`V8__points.sql`（编号已预留）。按 §8.4 建两表；`check (balance >= 0)`；`idem_scope` 生成列 + `unique (idem_scope, idempotency_key)`；索引对齐 §8.4；不建 `point_rules`，规则存 `settings` / `apps.settings`。

**主要任务**

| ID | 任务 | 关键文件 / 类 | 完成定义 |
| --- | --- | --- | --- |
| S3-01 | 迁移 | `V8__points.sql` | 两表、约束、生成列、索引一次迁移通过 |
| S3-02 | 账户与余额 | `points/service/PointAccountService`、`PointAccountMapper` | 惰性建户；条件更新 + 行锁；写 `balance_after`；余额不可负 |
| S3-03 | 流水与幂等 | `points/service/PointTransactionService`、`PointTransactionMapper` | 只插入不更新；重复键回读并比对 `user_id` / `delta` / `type`；不一致 409 `idempotency_conflict` |
| S3-04 | 注册奖励 | `points/event/SignupRewardListener`、`PointsRuleService` | 监听 `user.created`；键 `signup:{userId}`；`app_id` 空、source `SIGNUP`；不补历史用户 |
| S3-05 | 签到 | `points/service/CheckinService`、`CheckinController` | `Asia/Shanghai` 切日；base / vip 两条流水；VIP 资格取事务开始状态；并发仅一次 |
| S3-06 | 内部积分 API | `integration/points/InternalPointsController`、`PointsService`（跨切片 facade）、`PointsAwardService`、`PointsSpendService`、`PointsRefundService`；record DTO | award / spend / refund / balance；`app_id` 取 claim；spend / refund / 余额校验 consent；`PointsService.awardFromCard`（不加倍、幂等键 `card:{id}`）供 S7 调用，内部委托 award Service |
| S3-07 | 限额与倍率 | `points/service/PointsLimitService`、`VipMultiplierPort` | 读 `settings` / `apps.settings`；单笔 / 每日 / 每分钟；Redis 计数 + 流水兜底；award `meta` 记原始 / 倍率 / 实发 |
| S3-08 | 退款关联与累计 | `PointsRefundService`、`PointTransactionMapper` | 锁原 SPEND；`ref_type=APP`、`ref_id=原流水`；累计退款 ≤ 原扣减；键 `refund:{原流水ID}:{请求ID}` |
| S3-09 | 管理调整 | `admin/controller/AdminPointsController`、`AdminPointsAdjustService` | 必填 `Idempotency-Key`；键 `adjust:{operatorId}:{key}`；必填原因；审计；不得透支 |
| S3-10 | 对账与报表 | `points/job/PointsReconciliationJob`、`PointsReportService` | 定时锁；余额 vs `sum(delta)`；差异告警 + 人工修复审计；按 app / 时间 / 类型聚合 |
| S3-11 | 前端 | `views/points/PointsJarView.vue`、`CheckinButton.vue`、`PointsTransactionsView.vue`、`views/admin/AdminPointsView.vue`、`stores/points.ts` | 光点罐 / 亮一下 / 流水 / 管理调整；展示名按 §2.4；POST 带 CSRF；不接触 token |

**接口清单**

- `GET /api/v1/points/me`；`GET /api/v1/points/transactions`；`POST /api/v1/points/checkin`。
- `POST /internal/v1/points/award`；`POST /internal/v1/points/spend`；`POST /internal/v1/points/refund`；`GET /internal/v1/points/balance/{userId}`。
- `GET /api/v1/admin/points/{userId}`；`POST /api/v1/admin/points/{userId}/adjust`。
- 扩展 S1-M2-15 已建的 `GET /api/v1/admin/dashboard`：增加聚合报表参数（不新增路由）。

**测试**

- 单元：条件更新、幂等重放参数比对、退款累计、签到切日、倍率 meta、规则上限。
- 集成：并发扣减；重复 / 并发部分退款；越权扣减；跨应用同幂等键；余额非负；并发签到；管理调整重复提交；对账。
- 安全：§10.11 积分 / 幂等项；consent 撤销即时；无 `Map` 传参；流水不可变；日志无敏感值。

**验收门槛**

对应 §12.1 S3「并发扣减、重复退款、越权扣减、幂等串单测试全部通过」，具体化：

- 余额 100，两笔 80 并发 → 1 成功 1 `insufficient_points`，终值 20，任何时刻不为负。
- 原扣 100，两笔 60 并发退款 → 1 成功 1 `refund_exceeds_original`，累计 ≤ 100；同键同参重放返回原结果，同键不同参 409。
- A 的 token 对未授权用户 spend / refund / 查余额 → 403；撤销授权后立即失效；B 的 token 不可操作 A 的授权用户。
- A / B 同幂等键各自成功、互不返回对方结果；签到 10 并发仅 1 条 base，VIP 额外仅 1 条；管理调整重复提交只记一次。
- 对账差异为 0；§10.11 积分 / 幂等 / 余额项通过。

**风险 / 决策点**

- 开放问题 3 积分规则值未定：以 `settings` / `apps.settings` 可配置实现；联调默认注册 0、签到基础 5、单笔 1000、每日 10000、每分钟 60、VIP 额外 0；最迟 S3 开工前确认（见 §9 #3），不硬编码。
- 注册奖励触发与补发策略设计未定：默认 `user.created` after-commit + 幂等键 `signup:{userId}`，失败重试 / 对账补偿；S3-04 需要回填 S1 注册路径的事件发布点（同事务写 outbox `user.created`），这是 S3 允许触碰 S1 代码的例外，变更需主线程审阅；是否改为注册同事务，最迟 S3 开工确认。
- 签到 VIP 额外奖励与倍率依赖 S4：S3 以 `VipStatusPort` / `VipMultiplierPort` 抽象并用 stub 测两条流水，S4 接入；倍率取整默认向下取整，最迟 S4 开工确认。
- §6.4 报表无独立路由：扩展 S1-M2-15 已建的 `GET /api/v1/admin/dashboard` 与 `GET /api/v1/admin/points/{userId}` 聚合参数；若需独立报表页，最迟 S3 开工确认并同步 §9.3。
- 积分过期本次不做；`EXPIRE` 仅保留枚举，不实现任务。

### S4 — VIP（授予制）

- **依赖**：S2、S3。
- **范围**：套餐、订阅、权益、到期、`source=VIP` 成员行、积分倍率、outbox；不含支付。
- **数据迁移**：`V9__vip.sql`（编号已预留）。建 `vip_plans`、`user_vip_subscriptions`；`active_uniq` 为 `if(status='ACTIVE', 1, NULL)` 生成列，配 `unique(user_id, active_uniq)`，索引 `(status, expires_at)`；时间统一 UTC，JSON 列映射强类型 record。

**主要任务**

| ID | 任务 | 关键文件 / 类 | 完成定义 |
| --- | --- | --- | --- |
| S4-01 | 迁移与分层骨架 | `V9__vip.sql`、实体、Mapper | 唯一 ACTIVE 实测生效；Controller→Service→Mapper；DTO 全 record，禁 Map |
| S4-02 | 套餐管理 | `vip/service/VipPlanService`、`VipBenefits` / `AppEntitlements` record | 增改停 / 排序；`price_cents=0` 仅授予；benefits 白名单校验；停用不影响存量；审计 |
| S4-03 | 管理员授予 / 延长 / 取消 | `vip/service/VipSubscriptionService` | 来源参数化（管理端 ADMIN / GIFT）；同套餐从 `max(now, expires_at)` 顺延；异套餐结束旧建新；取消立即或自然到期；唯一冲突 409；另提供 `grantFromCard`：无 ACTIVE 创建、同套餐顺延、异套餐 409（来源 CARD，供 S7 调用） |
| S4-04 | 到期任务 | `vip/job/VipExpiryJob` | Redis 锁 + `SKIP LOCKED` 兜底；扫 ACTIVE 且已到期；置 EXPIRED；单订阅只处理一次 |
| S4-05 | 成员行同步 | `vip/service/VipMembershipSync` | 只增删改 `source=VIP` 行；按 `app_entitlements` 写角色 / 到期；不碰 MANUAL / DEFAULT |
| S4-06 | 权益计算 | `vip/service/EntitlementService` | 无 ACTIVE 为空；否则 benefits + app_entitlements；Redis 缓存，变更即失效 |
| S4-07 | 倍率接入 S3 | `vip/service/VipMultiplierResolver` | 应用发放乘倍率；签到用 `dailyCheckinBonus` 独立流水（键 `checkin:{uid}:{date}:vip`）；`meta` 记原值 / 倍率 / 实发；卡密 / 调整不乘 |
| S4-08 | Token claims | `auth/oidc/OAuth2TokenCustomizer` | `vip_level`、`vip_expires_at`（scope vip）、`app_roles`（仅当前 app，status=ACTIVE 且 `expires_at` 为空或未过期）、`entitlements`（按 scope）；过期不出现 |
| S4-09 | outbox 事件 | `event/OutboxWriter` | `vip.changed` / `vip.expired` 与业务同事务；无密钥；复用 S2-11 relay；消费按 event_id 幂等 |
| S4-10 | 管理台 / 用户端 | Vue 页面、`AdminVipController` / `MeVipController` | 套餐 / 订阅 / 授予 / 延长 / 取消；Shine 会员与权益页；敏感操作最近认证 / TOTP + 审计 |

**接口清单**

- 用户：`GET /api/v1/me/vip`、`GET /api/v1/me/entitlements`
- 管理：`GET/POST /api/v1/admin/vip/plans`、`PATCH /api/v1/admin/vip/plans/{id}`、`GET/POST /api/v1/admin/vip/subscriptions`、`PATCH /api/v1/admin/vip/subscriptions/{id}`
- 内部：`GET /internal/v1/vip/{userId}`（`internal.vip.read` + consent）
- OIDC token / userinfo claims；供 S5 / S7 调用 `grant` / `extend` / `cancel` Service；事件 `vip.changed`、`vip.expired`。

**测试**

- 单元：权益合并、倍率舍入、延长起算。
- 集成：并发授予仅一条 ACTIVE；双实例到期只处理一次且只删 VIP 行；outbox 同事务；取消 / 全额退款撤销权益。
- 安全：伪造权益无效；过期后新 token 无 VIP；跨 app 角色隔离；越权 403。
- E2E：授予 → 倍率入账 → 到期失权。

**验收门槛**

落实 §12.1 S4「唯一 ACTIVE；到期撤销权益；权益伪造测试通过」：

- 迁移通过，生成列唯一索引在并发授予下只留一条 ACTIVE。
- 到期撤销 `source=VIP` 而 MANUAL / DEFAULT 不变。
- 过期后新签发 token、权益 / 内部 API 无 VIP；存量 token 按 ≤ 15 分钟 TTL 自然失效。
- 客户端提交权益 / 倍率被忽略或 400。
- 倍率 `meta` 可复核且重放不双计；outbox 无敏感字段。
- §10.11 相关项及切片完成定义（测试 / 安全 / 可部署 / 文档）通过。

**风险 / 决策点**

- 开放问题 1 档位 / 权益值未定：建议默认 3 档（微光 / 闪光 / 闪耀）、`price_cents=0`、30 / 90 / 365 天、倍率 1.0 / 1.2 / 1.5、签到加成 0 / 5 / 10；**尚未经业务确认**，见 §9 #1，S4 开工前定。
- 开放问题 3：默认 `floor(原值 × 倍率)`、倍率 ≥ 1.0、倍率仅应用发放、签到固定加成；见 §9 #3，S3 开工前确认；S4-07 只实现配置读取，不硬编码数值。
- 开放问题 9：默认管理员「建议启用、不强制」，敏感操作要求最近 15 分钟再认证或 TOTP；若业务确认强制，则 S4-10 前改为未绑定 TOTP 不允许敏感操作。S4-10 前定。
- 套餐改动是否快照未定：默认实时读、改动审计；若快照需回改 V9。
- 升级折算未定：S4 只做不折算的「结束旧建新」；S5 不收升级款。

### S5 — 支付

- **依赖**：S4。**前置硬门槛**：开放问题 2 默认规则确认 + 商户资质 / 渠道密钥到位；未满足不得开工。
- **范围**：订单、微信 / 支付宝渠道、回调、退款、对账；不含卡密。不阻塞 S1–S4 / S6 / S7；未配渠道隐藏购买。
- **数据迁移**：`V10__payment.sql`（编号已预留）。建 `payment_orders`、`payment_refunds`、`payment_callbacks`；唯一 `(order_no)`、`(channel, channel_trade_no)`（NULL 为预期，勿改非空）、`(refund_no)`、`(channel_refund_no)`；索引 `(user_id, created_at)`、`(status, created_at)`、`(order_id)`；状态值按 §8.5 / §7.3。

**主要任务**

| ID | 任务 | 关键文件 / 类 | 完成定义 |
| --- | --- | --- | --- |
| S5-01 | 迁移与骨架 | `V10__payment.sql`、实体、Mapper | 按 §8.5 建约束；金额用 long 分；DTO record，禁 Map |
| S5-02 | PaymentProvider 抽象 | `vip/payment/PaymentProvider`、微信 / 支付宝实现 | 创建 / 查单 / 关单 / 退款 / 查退款 / 验签；强类型 record；密钥不落库 / 日志；未配渠道禁用 |
| S5-03 | 订单状态机 | `vip/service/PaymentOrderService` | `CREATED→PAID/CLOSED`、`CLOSED→PAID`、`PAID→REFUNDING`、`REFUNDING→PARTIALLY_REFUNDED/REFUNDED/PAID`、`PARTIALLY_REFUNDED→REFUNDING`；条件更新拒绝非法转移 |
| S5-04 | 创建订单 / 支付参数 | `VipOrderService`、`POST /api/v1/vip/orders` | 服务端定价；校验套餐 / 价格 / 渠道；同套餐可下单、有 ACTIVE 且异套餐 409；限流 + `Idempotency-Key`（写 V1 `idempotency_keys`，同键不同参 409） |
| S5-05 | 回调 | `vip/payment/PaymentNotifyController` | 先验签；支付 / 退款分流；`(channel, trade_no)` 幂等；金额 / 币种不符不入账 + 告警；全量脱敏落 `payment_callbacks`；事务内 PAID + 订阅 + 成员 + 审计 + outbox；到账复核：无 ACTIVE 新建、同套餐顺延、异套餐冲突全额退款 + 告警 |
| S5-06 | 关单任务 | `vip/job/OrderCloseJob` | Redis 锁 + `SKIP LOCKED`；只关 CREATED 且超窗口（窗口小于渠道预支付有效期）；关单后到账按 §7.3 重开或退款 |
| S5-07 | 退款 | `vip/service/RefundService`、管理 API | 异步退款单；锁订单复核累计（处理中 + 成功）≤ 订单额；回调重判；全额退款同事务取消订阅、删 VIP 行；部分退款默认不取消 |
| S5-08 | 对账 | `vip/job/PaymentReconcileJob` | 拉账单核对支付 / 退款；差异告警 + 审计，人工修复；丢回调主动查 |
| S5-09 | FakePaymentProvider | `vip/payment/FakePaymentProvider` | 仅 local / e2e；模拟成功 / 失败 / 重复 / 金额不符；prod 禁用 |
| S5-10 | 管理台 / 用户端 | Vue 页面 | 订单筛选、退款金额 / 原因 / 同时取消订阅；用户订单 / 支付状态；退款需最近认证 |

**接口清单**

- 用户：`POST /api/v1/vip/orders`、`GET /api/v1/vip/orders`
- 回调：`POST /api/v1/payments/notify/{channel}`（验签、免 CSRF / 会话、限流）
- 管理：`GET /api/v1/admin/vip/orders`、`POST /api/v1/admin/vip/orders/{orderId}/refunds`、`GET /api/v1/admin/vip/refunds`
- 依赖 S4 `VipSubscriptionService`；事件 `payment.paid`、`vip.changed`；退款事件 `payment.refunded` 是否新增待开放问题 8。

**测试**

- 同 `Idempotency-Key` 创建订单只产生一单；同键不同参 409。
- 回调重放仅入账一次；金额 / 币种不一致不入账。
- 关单后到账重开 / 退款；关单 / 回调竞态。
- 并发部分退款累计不超退；全额退款取消订阅、撤 VIP 成员。
- 验签失败拒绝；退款丢回调对账补齐；非法状态转移 409。
- FakeProvider E2E。

**验收门槛**

落实 §12.1 S5「可被外部阻塞：需要商户资质 + §7.3 支付默认规则确认；不阻塞 S1–S4 / S7 上线」及 §10.11：

- 状态机含 `CLOSED→PAID`、`REFUNDING`、`PARTIALLY_REFUNDED`。
- 回调验签、订单 / 渠道单号幂等；金额不一致不入账。
- 超时关单；支付 / 退款对账运行；并发部分退款不超退；全额退款取消订阅。
- 资质与规则确认后方可合并；未上线不影响 S4。

**风险 / 决策点**

- §7.3 默认规则——同套餐顺延、异套餐拒单、到账冲突全额退款、金额不符告警 + 人工、全额退款取消订阅、部分退款默认不取消、手动取消不自动退款——**均尚未经业务确认**，S5 开工前书面拍板。
- 升级折算仍未定，S5 不收升级款。
- 商户资质 / 备案 / 证书 / 公网 HTTPS 为外部长周期项，缺失则 S5 阻塞、其余照常。
- 渠道 SDK 与证书轮换、账单时区 / 截止、退款是否双人复核待定；`auto_renew` 仅预留不实现。

### S6 — 入站登录 + Webhook + 接入物料

- **依赖**：S1（OIDC / 账号）、S2（成员）；可与 S3 / S4 / S5 并行。
- **范围**：GitHub / 通用 OIDC 入站、微信适配器按资质、身份绑定 / 解绑、Webhook、停靠徽章与验证页、接入文档、E2E。
- **数据迁移**：`V11__user_identities_webhooks.sql`（编号已预留；`user_identities`、`app_webhooks`、`webhook_deliveries`）。

**主要任务**

| ID | 任务 | 关键文件 / 类 | 完成定义 |
| --- | --- | --- | --- |
| S6-01 | 入站基座：`AuthProvider` 抽象、Provider 注册表、数据库 `ClientRegistrationRepository`，按 enabled / 资质装配；Provider 配置与 secret 密文存 `settings` | `auth/provider/AuthProvider`、`ProviderRegistry`、`DbClientRegistrationRepository`、`InboundLoginController` | 新增 / 禁用 Provider 不改核心代码；Controller 不直接调 Mapper；DTO 全 record |
| S6-02 | GitHub 与通用 OIDC：授权码换 token、拉取 userinfo、claim 映射；`provider_user_id` 取稳定 id；secret AES-GCM、管理台打码、变更审计；OIDC 校验 nonce / iss / aud | `GitHubAuthProvider`、`OidcAuthProvider`、`ProviderConfigService` | 测试 IdP 与 GitHub mock 登录成功；同邮箱不同 id 不合并 |
| S6-03 | 登录 / 绑定编排：`intent=link` 需已登录 + CSRF；state 一次性、绑定会话与 intent，校验后即删；未绑定身份按注册模式建号或要求邀请码 / 登录后绑定；不按邮箱自动合并 | `InboundLoginService`、`StateStore` | 重放、跨会话、篡改 intent 全部拒绝；`THIRD_PARTY_AUTO` 可建号；已绑定身份登录前校验 `users.status=ACTIVE`，DISABLED / DELETED 直接拒绝并审计 |
| S6-04 | 微信适配器：`WeChatOpen` / `WeChatMp` / `WeChatMini` 服务端用 code 换 openid / unionid，unionid 优先，不信任前端传入；按 `WECHAT_*` 配置条件装配 | `wechat/WeChatOpenProvider` 等 | 无资质不注册 Bean；secret / code 不进日志与响应 |
| S6-05 | 身份管理：列表 / 解绑 API；解绑需 CSRF 与最近认证；若为最后一个登录方式且无密码则拒绝；删除 token 密文并尝试远程撤销，写审计 | `UserIdentityService`、`IdentityController` | 最后一种登录方式不可解绑；解绑后旧身份不能登录；禁用 / 删除用户不可绑定或解绑，统一 403 |
| S6-06 | Webhook 模型与投递：订阅事件、secret 加密；outbox relay 触发，HMAC-SHA256(timestamp.body) + delivery id；指数退避、死信与告警 | `WebhookService`、`WebhookDispatcher`、`HmacSigner` | 示例验签通过；重复投递可按 delivery / event 去重；死信可查 |
| S6-07 | Webhook SSRF：仅 HTTPS + 域名；解析后拒私网 / 环回 / 链路本地 / ULA；连接固定首次解析 IP 并保留 Host / SNI；禁自动重定向或逐跳复检；超时与响应体上限 | `SsrfGuard`、`SafeHttpClient` | 私网、IP 直写、HTTP、重定向、DNS rebinding 用例全部拒绝 |
| S6-08 | 停靠徽章：按 dockNo 输出 light / dark SVG，`image/svg+xml` + 长 `max-age` + `nosniff`；非法 / 未知 404，不落 SPA 回退；编号不可变可长缓存 | `DockBadgeController`、`BadgeRenderer`、静态资源规则 | Content-Type / 缓存头断言；`/badges` 不被 SPA 吞掉 |
| S6-09 | 验证页与 API：公开 SPA `/docks/{dockNo}` + `GET /api/v1/docks/{dockNo}`；仅 ACTIVE 返回详情，其余统一「编号无效或已离港」；按 IP 限流 | `DockController`、`DockService`、限流配置 | 非 ACTIVE 不泄露差异；限流生效 |
| S6-10 | 管理台与物料：徽章预览 / 主题切换 / 一键复制、Webhook 管理页、Provider 配置；接入文档与 demo；Playwright E2E | `admin` 前端页、`docs/integration/*`、`demo-client/` | 文档片段可直接运行；E2E 覆盖登录 / 绑定 / 解绑 / 徽章 / Webhook |

**接口清单**

- 入站：`GET /api/v1/auth/providers`、`GET /api/v1/auth/{provider}/start?intent=link`、`GET /api/v1/auth/{provider}/callback`
- 身份：`GET /api/v1/me/identities`、`DELETE /api/v1/me/identities/{id}`
- Webhook：`GET/POST /api/v1/admin/apps/{appId}/webhooks`、`PATCH/DELETE /api/v1/admin/apps/{appId}/webhooks/{id}`
- 停靠：`GET /api/v1/docks/{dockNo}`；`GET /badges/{dockNo}/docked-light.svg`、`docked-dark.svg`；SPA `/docks/{dockNo}`
- Provider 配置沿用 `/api/v1/admin/settings`；若拆独立端点，随管理台一并定稿。

**测试**

- SSRF：HTTP、IP 直写、私网 / 环回 / 链路本地、30x 跳私网、DNS rebinding、超时 / 大响应。
- state 重放：重复 / 过期 / 跨会话 state、intent 篡改、未登录 link。
- 账号接管：同邮箱不合并、未验证邮箱、伪造 openid / unionid、解绑最后登录方式、已禁用 Provider。
- 徽章缓存：Content-Type、`max-age`、404、SPA 回退、禁用应用验证页。
- Webhook：签名、重试、死信、禁用后停投。

**验收门槛**

- §12.1：入站登录不按邮箱自动合并；Webhook SSRF 测试通过；微信按资质另行接入。
- §10.11：Webhook 强制 HTTPS + 域名、私网拒绝；state 一次性；日志无 secret / code。
- `/badges` 长缓存且独立于 SPA；验证页按 IP 限流。
- 文档与 demo 可跑通 GitHub / 通用 OIDC 登录及 Webhook 验签。

**风险 / 决策点**

- 开放问题 6：首批 Provider 与微信渠道；默认 GitHub + 通用 OIDC 先上，微信按资质条件启用。
- 开放问题 8：首批 Webhook 事件按 §5.5 六个事件；`payment.paid` 随 S5 启用；若要裁剪，在 S6 开工前确认。
- 开放问题 10：自助删除是否开放；影响 `user.deleted` 投递、身份 / token 清理与审计保留。
- 开放问题 11：用量上报与保留期；决定是否纳入 Webhook 事件与统计。
- 实现决定：Provider 配置存 `settings`；徽章展示开关只影响徽章与预览，不关闭验证页（公开查询仍可用）。

### S7 — 卡密

- **依赖**：S3、S4；可与 S5 / S6 并行。
- **范围**：批次、生成、兑换积分 / 激活 VIP、作废、过期、审计。
- **数据迁移**：`V12__cards.sql`（编号已预留；`card_batches`、`cards`）。

**主要任务**

| ID | 任务 | 关键文件 / 类 | 完成定义 |
| --- | --- | --- | --- |
| S7-01 | 表与模型：按 §8.6 建 `card_batches` / `cards`（`code_hash` 唯一、批次 / 状态 / 兑换人索引）；实体仅 Service / Mapper 可见；DTO 全 record，禁止 Map，Controller 不调 Mapper | `card/model`、`CardBatchMapper`、`CardMapper` | 迁移可重放；ArchUnit 分层通过 |
| S7-02 | 编码与哈希：UUID v4 小写 hex；规范化（去连字符、小写）后 SHA-256，只存 hash + 前缀；明文不入库、不入日志 | `CardCodec`、`CardCodeHasher` | 同码不同写法映射同一 hash；日志扫描无明文 |
| S7-03 | 批量生成：数量 1–1000（配置上限）、面额 / 套餐 / 时长白名单；VIP 套餐存在且启用；批次 + 卡同事务；`Idempotency-Key`（写 V1 `idempotency_keys`）防重复批次；二次认证 + 审计 | `CardBatchService`、`AdminCardController` | 重试只产生一批；同键不同参 409；非法档位拒绝 |
| S7-04 | 明文交付：生成响应一次性返回明文 / CSV（`Content-Disposition`、`Cache-Control: no-store`），不落库、不缓存；重放只返回批次信息，不再发明文 | `CardBatchService`、CSV 输出 | 第二次请求无明文；DB / 日志无明文 |
| S7-05 | 原子兑换：登录 + CSRF + 用户 / IP 限流；规范化 → 哈希查 → `SELECT ... FOR UPDATE` → 校验 ACTIVE 且未过期 → 置 REDEEMED；同用户重试返原结果，他人 409，无效 / 作废 / 过期统一 `card_invalid` | `CardRedeemService`、`CardRedeemController` | 并发仅一次成功；错误不泄露卡密状态 |
| S7-06 | 积分卡：调用 `PointsService.awardFromCard`（EARN / CARD、`ref_type=CARD`、`ref_id=card.id`、幂等键 `card:{id}`），不叠加倍率，meta 记批次 / 前缀；卡密模块不写积分表 | `PointsService.awardFromCard`、`CardRedeemService` | VIP 用户兑换到账等于面额；无积分表写入 |
| S7-07 | VIP 卡：调用 `VipSubscriptionService.grantFromCard`（`source=CARD`）：无 ACTIVE 创建、同套餐顺延、异套餐 409；`source=VIP` 成员与 `vip.changed` 由 vip 侧同步；卡密模块不写订阅 / 成员表 | `VipSubscriptionService.grantFromCard`、`CardRedeemService` | 三分支通过；`redeem_ref` 指向订阅 |
| S7-08 | 作废与过期：单张 / 整批仅作废 ACTIVE；过期任务 Redis 锁 + 分批 `SKIP LOCKED` 置 EXPIRED；兑换时惰性校验；已兑换不可撤销 | `CardAdminService`、`CardExpireJob` | 过期 / 作废兑换返回 `card_invalid`；任务可重入 |
| S7-09 | 管理台：批次列表 / 详情统计（生成 / 已兑换 / 未使用 / 作废 / 过期）、卡密筛选、作废确认；明文不可再查看 | `CardBatchQueryService`、admin 前端 | 统计与 DB 一致；无明文回显 |
| S7-10 | 审计与测试：生成 / 作废 / 兑换成功失败审计（actor、批次、前缀，不含明文）；枚举限流；并发 / 重复 / 倍率 / VIP 冲突 / CSV 集成测试 | `CardAudit`、测试套件 | 全部用例通过，§10.11 卡密项达标 |

**接口清单**

- 管理：`POST/GET /api/v1/admin/cards/batches`；`GET /api/v1/admin/cards/batches/{id}`；`POST /api/v1/admin/cards/batches/{id}/disable`；`GET /api/v1/admin/cards?batchId&status&type&redeemedBy`；`PATCH /api/v1/admin/cards/{id}`
- 生成响应：`POST /api/v1/admin/cards/batches` 支持 `Accept: text/csv` 一次性下载
- 用户：`POST /api/v1/cards/redeem`、`GET /api/v1/me/cards`
- 内部依赖：仅 `PointsService`、`VipSubscriptionService`，禁止直写账户 / 订阅 / 成员表

**测试**

- 并发：同一卡 20 并发仅 1 成功；余额 / 订阅只变一次。
- 重复：同用户重放幂等返回原结果；他人 409；无重复入账。
- 枚举：错误卡密按用户 + IP 限流，失败审计，响应不区分不存在 / 作废 / 过期。
- 明文：DB、日志、审计 detail、重放响应均无明文。
- 倍率：VIP 用户兑换积分卡不加倍，meta 正确。
- VIP：无订阅创建、同套餐顺延、异套餐 409；`source=CARD`；成员同步。
- 批次幂等：同 `Idempotency-Key` 只生成一批。

**验收门槛**

- §12.1：并发兑换仅一次成功；重复兑换幂等 / 拒绝；作废 / 过期不可用；积分卡不叠加倍率；VIP 卡发放 `source=CARD`。
- §10.11：UUID v4 高熵、仅存哈希、明文只返回一次；原子一次性；限流与失败审计；日志无明文。
- 边界：卡密模块无 `point_accounts` / `point_transactions` / `user_vip_subscriptions` / `app_memberships` 写操作（ArchUnit）。
- 管理台批次统计准确，作废 / 过期可追溯。

**风险 / 决策点**

- 开放问题 12：积分卡面额与 VIP 档位；默认固定白名单（`settings` / `CARD_*`），暂不支持自定义面额。
- 开放问题 13：绑定用户 / 多次使用 / 二次导出 / 过期延长；默认均否，坚持一次性、不导出、不延长。
- 开放问题 13：VIP 卡是否锁定权益快照；默认不锁定，按兑换时套餐权益；套餐停用保留行仍可兑。
- 实现决定：生成响应丢失后无法重发明文，只能作废批次重生成，写入运维文档。
- 实现决定：卡状态与 points / vip 入账同事务，任一失败整体回滚；未来拆服务需改为补偿流程。

## 8. 跨切片工程事项

### 8.1 测试

| 层次 | 范围 | 工具 | 何时跑 |
| --- | --- | --- | --- |
| 单元 | 密码 / 用户名规则、幂等键、积分计算、VIP 权益、URL 白名单、claims 映射 | JUnit Jupiter 6 + AssertJ | 每次提交 |
| 集成 | 登录 / 会话 / CSRF / CORS / OIDC 全流程、内部 API 鉴权、积分并发、订单状态机 | Spring Boot Test + Testcontainers 2.x（MySQL；Redis 用 `GenericContainer`） | 每个切片 CI |
| E2E | 登录、授权、积分、VIP、卡密、管理台 | Playwright | S1 起每个切片 |
| 安全 | §10.11 逐项；开放重定向、XSS、越权、code 重放、并发扣减、卡密枚举 | 集成 + 手工验收记录 | 每个切片合并前 |
| 部署 | Podman 构建、启动、健康、备份恢复 | Podman + 脚本 | S1 / 发布前 |

### 8.2 CI

- 后端 job：`./mvnw -f server-java/pom.xml verify`（Testcontainers）。
- 前端 job：Node 22.12+ / corepack pnpm；`pnpm --dir web install --frozen-lockfile`、`pnpm --dir web test`、`pnpm --dir web build`。
- E2E job：起 compose 后跑 Playwright；S1 起可用，允许 nightly 先跑。
- 镜像 job：构建 + Trivy 扫描；高危阻断发布。
- 依赖更新与安全公告：每月一次，记录在 `docs/ops/`。

### 8.3 安全验收映射

| 切片 | 必须通过的 §10.11 条目 |
| --- | --- |
| S1 | 会话 Cookie、前端无 token、CSRF、CORS、CSP/HSTS、登录限流、OIDC PKCE/state/nonce/redirect/code TTL、secret 一次性、日志脱敏、容器安全 |
| S2 | 跨应用 token 拒绝、内部 API scope/audience、`app_id` 强制、`internal.user.directory` 默认不授予、consent 校验 |
| S3 | 积分幂等、退款不超退、余额非负、签到并发、越权扣减、幂等键应用内隔离 |
| S4 | 唯一 ACTIVE、到期撤销 VIP 权益、权益来自签名 claims / API |
| S5 | 回调验签、订单 / 渠道单号幂等、关单与到账竞态、并发部分退款、对账 |
| S6 | Webhook SSRF、入站 state、不按邮箱合并、徽章缓存与验证页 |
| S7 | 卡密高熵 / 只存哈希 / 明文一次、并发兑换、枚举限流、积分卡不加倍率 |

### 8.4 文档

- `README.md`：项目定位、快速启动、切片进度。
- `docs/integration/oidc-quickstart.md`：第三方半天接入路径 + demo-client。
- `docs/integration/internal-api.md`：S2 起维护。
- `docs/ops/runbook.md`：部署、备份、恢复、升级、回滚、证书续期。
- `docs/adr/`：版本、consent、限流降级、支付状态机等关键决定。
- 每个切片合并时更新 `docs/ops/sN-acceptance.md`。

### 8.5 运维与发布

- 每个切片产出可部署镜像；tag `v0.<slice>.<patch>`。
- 升级：备份 → 新镜像 → `podman compose up -d` → Flyway 迁移 → 健康检查 → 冒烟。
- 回滚：切回上一镜像 tag；迁移必须向前兼容；必要时从备份恢复。
- 备份：`mysqldump --single-transaction`，加密后异地保存，季度恢复演练。

### 8.6 迁移纪律

- 只追加迁移；已合并的迁移不修改。
- **按版本号顺序合并，不按切片完成时间。** Flyway 保持默认 `outOfOrder=false`；S6 的 V11 或 S7 的 V12 不得先于 V5–V10 合入共享库。
- 每个 worktree 使用临时数据库；提交前用全新 MySQL 8.4 容器跑 `flyway migrate` + `validate` + 关键集成测试；CI 每次从空库迁移。
- 需要乱序应用时必须先写 ADR，并说明长期 dev / staging / prod 的升级与重置流程；不能靠手工改 `flyway_schema_history`。
- 大表操作先评估锁表时间；不得在业务高峰执行破坏性 DDL。
- 不写显式 `COMMIT`；事务由 Spring / Flyway 管理。

## 9. 开放问题与决策截止

| # | 问题 | 计划采用的默认值 | 最迟决策点 |
| --- | --- | --- | --- |
| 1 | VIP 套餐档位 / 售价 / 权益 | 先建 3 档结构（微光 / 闪光 / 闪耀）；S4 建议默认 30 / 90 / 365 天、倍率 1.0 / 1.2 / 1.5、签到加成 0 / 5 / 10，售价由管理端录入，不硬编码 | S4 开工前 |
| 2 | VIP 升级 / 退款规则 | 采用 §7.3 默认规则；升级折算未定，先由管理员处理 | **S5 开工前（硬门槛）** |
| 3 | 积分奖励 / 上限 / 倍率具体值 | 全部走 `settings` / `apps.settings` + 环境变量，默认值待运营确认 | S3 开工前 |
| 4 | 注册模式 | `INVITE_ONLY`；CLOSED 的管理员创建在 S2-12；OPEN 后置 | S1 按默认实现，CLOSED 在 S2 开工前确认 |
| 5 | 邮件 | 本次不做；`email` 只读、不由用户写入 | 交付后评估 |
| 6 | 入站第三方登录 | 先 GitHub + 通用 OIDC；微信按资质另行接入 | S6 开工前 |
| 7 | Scopes / claims | 按 §4.4 固定集合；自定义 scope 后续再加 | S1 已按默认实现 |
| 8 | Webhook 事件范围 | 首批 6 个事件（§5.5） | S6 开工前 |
| 9 | MFA | 管理员建议启用、不强制；普通用户可选 | S1 M2（可顺延 S2 前） |
| 10 | 账号删除 | 用户可请求，管理员执行；不开放自助删除；软删除 + 匿名化 + 撤销会话 / OIDC 在 S2-12；design §9.3 缺 `POST/DELETE /admin/users`，需同步勘误 | S2 开工前 |
| 11 | 用量统计 | 可选上报；保留 90 天；聚合在 `app_usage_daily` | S2 开工前 |
| 12 | 卡密面额 / 档位 | 管理端白名单配置，不开放任意面额 | S7 开工前 |
| 13 | 卡密规则 | 一次性、不绑定用户、明文不二次导出、过期不延长 | S7 开工前 |

## 10. 风险与应对

| 风险 | 影响 | 应对 |
| --- | --- | --- |
| Boot 4.1 / Security 7.1 / SAS 兼容性；4.1.0–4.1.2 / 7.1.0–7.1.2 CVE | 阻塞全部后端或安全漏洞 | 钉死 Boot 4.1.3+、Security 7.1.3、SAS 7.1.3；S1-M1-03 先做版本 spike；不兼容时停下写 ADR |
| SAS 无 refresh token 重用检测；公开客户端默认无 refresh | 安全缺口 / 设计偏差 | BFF 优先；公开 SPA 必须支持时自研 token family；S1-M1-03 验证，写入 S1-M2-04 验收 |
| Spring Session `SESSION_ID CHAR(36)` 与 256 位 ID 冲突；Jackson 3 序列化 | 会话截断 / 重启后 refresh 失败 | V2 自建 `VARCHAR(64)` + `initialize-schema=never`；自定义 principal 配 `SecurityJacksonModules`；S1 集成测试 |
| Consent 与 SPA 集成复杂 | S1 延期 | 采用服务端渲染 consent，SPA 只处理登录；ADR 记录 |
| Consent 关联链 / `principal_name` 不稳定 | 授权误拒或用户名变更后断裂 | 固定 join 链 `registered_client_id → registered_client.id → client_id → app_clients`；`principal_name = user UUID`；S2 集成测试 |
| 账号删除 / CLOSED / OPEN 设计缺口 | 隐私要求无人实现或模式无法落地 | S2-12 补管理员创建 / 软删除 / 匿名化；design §9.3 缺 `POST/DELETE /admin/users`，批准时同步勘误 |
| Flyway 乱序 | 并行切片互相阻塞 migrate | §8.6：按版本号顺序合并，worktree 临时库，CI 空库 `migrate + validate` |
| MySQL 生成列 / 部分唯一索引行为差异 | 迁移或并发错误 | S1/S3/S4 用 Testcontainers 真实 MySQL 验证，不靠 H2 |
| Redis 故障 | 登录限流失效 | 降级到 `rate_limit_counters`；集成测试停 Redis |
| 支付资质 / 规则未定 | S5 阻塞 | S5 独立，先做 FakeProvider 与状态机测试；不阻塞主链 |
| 并行 agent 冲突 | 合并成本高 | 迁移编号预留、共享文件白名单、最多 3 个实现 agent、契约先行 |
| 前后端契约漂移 | 联调返工 | 契约文件 + 类型同名 + 契约测试；改契约先改类型 |
| Vite 8 / Rolldown 插件兼容性 | 前端构建失败 | S1-M1-12 先跑最小构建；锁版本；不行回 Vite 7（需 ADR） |
| 开放问题拖到实现中 | 范围蔓延 | §9 截止表；默认值可上线，业务值必须显式确认 |

## 11. 批准后的第一批执行

**第 0 批（串行，不可并行）**

0. 确认 §4.1 D1–D8 勘误并写 `docs/adr/0001-runtime-versions.md`；未确认不进入实现。
1. S1-M1-01 仓库骨架与规范。
2. S1-M1-02 后端骨架 + S1-M1-03 版本 spike（同一 agent，先验证再写业务）。
3. 冻结 S1 API 契约（登录 / 注册 / me / 会话 / 管理端 / csrf）。

**第 1 批 A0（串行，先合并）**

- S1-M1-04/05/06（V1–V3、User / Invite 模型与 Mapper、分层与 ArchUnit）。
- 合并后才允许 B / C 从该提交切出；否则 B 会因缺表 / 缺 Mapper 无法编译。

**第 1 批 B/C（并行，最多 3 个实现 agent）**

- 后端 B：S1-M1-07/08/09/10/11（安全、账号、会话、限流、审计）。
- 前端 C：S1-M1-12/13/14/15（骨架、登录、账户、管理台 shell）。
- 部署/CI：S1-M1-16/17，由主线程在 A0 后做。
- **门：S1-M1-18 验收通过后**才进入 M2。

**第 2 批**

- 串行：S1-M2-01→05（应用、client、SAS、claims）。
- 并行：M2-06/07/08/09（登录接入 / consent / 撤销 / logout）与 M2-10/14/15（管理台页面、邀请码、基础 API）。
- 最后：M2-11 demo 客户端 + M2-12 MFA + M2-13 E2E / 安全验收。

**首次提交**

- 提交 `design.md`、本计划、`.gitignore`、`.editorconfig`、`.gitattributes` 与 S1-M1-01 骨架；远程 `origin` 已指向 `https://github.com/cn3shy/ShyID.git`。
- 是否立即推送等你确认；批准后默认提交并推送 `main`。

## 12. 审批

批准本计划后，从 §11 第 0 批开始执行。若以下任一需要调整，请在批准前指出：

- [ ] §4.1 的 D1–D8 设计勘误（SAS 坐标 / JUnit 6 / 公开客户端 refresh / Session ID 列宽等）。
- [ ] S1 新增的管理端邀请码（S1-M2-14）与 dashboard / settings / audit（S1-M2-15）。
- [ ] S2-12 账号生命周期，以及 design §9.3 缺 `POST/DELETE /admin/users` 的勘误。
- [ ] S1 的 M1/M2 任务拆分与验收清单。
- [ ] S2–S7 的切片顺序（S6 / S7 / S5 的先后）。
- [ ] 前端视觉方向（§5）。
- [ ] §9 开放问题的默认值。

---

## 13. 审阅记录

- 2026-12-09 首轮审查：5 个 blocker、14 个 major、1 个 minor；已全部处理。
- 2026-12-09 复核：剩余 6 个 major（账号生命周期、入站禁用、积分卡契约、MFA 关闭、幂等 scope、`allow_unauthorized` 入口）已落到 S2-12 / S6-03 / S3-06 / S1-M2-12 / §6.2 / S2-10。
- 版本调研：D1–D8 勘误见 §4.1；批准后同步 `design.md` 与 `docs/adr/0001-runtime-versions.md`。
- 尚未执行：任何产品代码、项目骨架、依赖安装；当前只有 `design.md`、本计划与 `.gitignore`。 
