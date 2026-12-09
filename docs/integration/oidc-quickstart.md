# ShyID OIDC 接入指南（S1）

目标：第三方系统在半天内跑通「使用 ShyID 登录」。ShyID 是标准 OIDC Provider；推荐浏览器客户端使用 BFF。

## 1. 在 ShyID 创建应用与客户端

1. 用 OWNER / ADMIN 登录 ShyID 管理台。
2. 「Shy港（应用）」→ 创建应用，记下 `app_id` 和 `dock_no`。
3. 「客户端」→ 选择应用 → 创建客户端：
   - **WEB（BFF，推荐）**：机密客户端，回调地址如 `https://app.example.com/callback`。
   - **PUBLIC（SPA / 移动端）**：强制 PKCE；默认不签发 refresh token。
   - **SERVICE**：client credentials，只访问内部 API。
4. WEB / PUBLIC 客户端默认强制 consent；用户首次登录会看到「停靠许可」页。
5. client secret 只在创建响应里出现一次；立刻保存到服务端密钥管理。

## 2. 发现与端点

```bash
curl http://localhost:8088/.well-known/openid-configuration
```

关键端点：

| 端点 | 用途 |
| --- | --- |
| `/oauth2/authorize` | 授权码 + PKCE |
| `/oauth2/token` | 换 token / refresh |
| `/oauth2/jwks` | 公钥 |
| `/userinfo` | 用户 claims |
| `/oauth2/introspect` | token 内省 |
| `/oauth2/revoke` | 撤销 token |
| `/connect/logout` | RP-Initiated Logout |

## 3. 授权码 + PKCE（摘要）

1. 生成 `state`、`code_verifier`、`code_challenge=S256(code_verifier)`。
2. 跳转：
   ```
   GET /oauth2/authorize
     ?response_type=code
     &client_id=<client_id>
     &redirect_uri=<精确回调地址>
     &scope=openid profile
     &state=<state>
     &code_challenge=<challenge>
     &code_challenge_method=S256
   ```
3. 用户在 ShyID 登录并「允许停靠」，回调携带 `code` + `state`。
4. 服务端用 `code` + `code_verifier` 换 token；校验 ID Token 的签名、issuer、audience、exp、nonce。
5. 读取 `sub`（不可变 UUID）、`app_id`、`preferred_username`、`name`、`app_roles`、`vip_level` 等。
6. 不要用未验证邮箱做账号合并；ShyID 不按邮箱自动合并。

Token 约束：

- access token 是短期 JWT，含 `app_id`；签出后不能即时吊销（≤15 分钟）。
- 需要即时权限判断时调用 `/userinfo` 或内部 API，不依赖 access token。
- 用户禁用 / 删除 / 撤销授权会删除 `oauth2_authorization`；refresh token 立即失效。
- refresh token 轮换 + 重放检测：旧 refresh 重放会撤销整条 family，新 refresh 也失效。

## 4. 运行 demo BFF

```bash
cd demo-client
pnpm install
SHYID_ISSUER=http://localhost:8088 \
DEMO_BASE_URL=http://localhost:3000 \
SHYID_CLIENT_ID=shyid-demo \
SHYID_CLIENT_SECRET=demo-secret \
pnpm start
```

打开 `http://localhost:3000`，点击「使用 ShyID 登录」。demo 使用本地 dev client：

- client_id：`shyid-demo`
- redirect_uri：`http://localhost:3000/callback`
- 机密客户端 + `client_secret_basic` + PKCE
- 浏览器只持有 `shyid-demo-session` Cookie；token 留在 BFF 服务端

## 5. 内部 API（S2 起）

应用服务端用 client credentials 获取 token，scope 例如 `internal.points.award`；`app_id` 从 token claim 取，路径 / body 不允许伪造其他应用 ID。详见实施计划的 S2 / S3。

## 6. 安全验收

- 回调地址精确匹配；state 一次性；nonce 绑定 ID Token。
- 公开客户端必须 PKCE；机密客户端建议 PKCE。
- 浏览器不接触 token（BFF）；SPA 若直接持 token，必须接受 short-lived access token 与安全存储。
- 用户撤销授权后 refresh token 立即失效；access token 最多再存活一个 TTL。
- 第三方 app secret 只存服务端；不进前端 bundle、不写日志。
- 生产必须 HTTPS；`SHYID_COOKIE_SECURE=true`，Cookie 名 `__Secure-SHYID_SESSION`。
