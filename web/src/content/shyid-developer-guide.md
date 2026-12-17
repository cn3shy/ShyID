# ShyID 接入指南（纯小白版）

> 适用对象：第一次接触 OIDC，想让自己开发的系统使用 ShyID 登录的开发者。  
> 在线版地址：<https://id.3shy.cn>  
> 文档核验日期：2026-12-17

这份指南会带你完成一条完整链路：

1. 在 ShyID 创建业务应用与 OAuth 客户端；
2. 在自己的系统里发起 ShyID 登录；
3. 接收回调、换取 Token、获取用户资料；
4. 保存自己的登录会话、刷新 Token、退出登录；
5. 上线前检查安全项，并能看懂常见报错。

---

## 1. 先记住这 6 句话

1. **你的系统不是去调用 ShyID 的账号密码登录接口。** 你的系统应作为 OIDC 客户端，让浏览器跳转到 ShyID 登录。
2. **不要自己保存或接触用户的 ShyID 密码。** 密码只在 ShyID 页面输入。
3. **Web 系统推荐做“后端换 Token”的 BFF 模式，桌面/本机客户端使用 `PUBLIC + PKCE`。** 浏览器只拿你自己的 HttpOnly 会话 Cookie；本机客户端不保存任何 Secret。
4. **`sub` 才是 ShyID 用户的稳定唯一 ID。** 昵称、用户名、邮箱都可能变化，不能拿它们做关联主键。
5. **`role` 不等于你系统的业务管理员。** 它只是 ShyID 提供的身份上下文；重要权限仍应由你的业务系统自己判断。
6. **所有外部系统都能接入的标准方式是 OIDC Authorization Code 流程。** 推荐加 PKCE，并使用成熟的 OIDC 客户端库，不要手写 JWT 验签和加密。

---

## 2. 一张图看懂登录过程

```text
用户浏览器                你的系统（业务服务端 BFF）             ShyID（id.3shy.cn）
    |                              |                                   |
    | 1. 点击“使用 ShyID 登录”      |                                   |
    |----------------------------->|                                   |
    |                              | 2. 生成 state、nonce、PKCE        |
    | 3. 302 跳转到 ShyID 授权地址   |                                   |
    |<-----------------------------|                                   |
    |                                                                  |
    | 4. 在 ShyID 登录；首次使用时确认授权                                |
    |----------------------------------------------------------------->|
    | 5. ShyID 携带 code + state 回跳到你的 /callback                    |
    |<-----------------------------------------------------------------|
    | 6. 浏览器把 code 交给你的后端                                       |
    |----------------------------->|                                   |
    |                              | 7. 后端拿 code + client_secret     |
    |                              |    换取 Token                      |
    |                              |---------------------------------->|
    |                              | 8. access_token / id_token /       |
    |                              |    refresh_token                   |
    |                              |<----------------------------------|
    |                              | 9. 校验 ID Token、读取用户资料       |
    |                              |    建立“你自己的登录会话”            |
    | 10. 后续只带你自己的会话 Cookie 访问业务接口                          |
    |----------------------------->|                                   |
```

一句话总结：**ShyID 负责证明“这个人是谁”，你的系统负责“这个人在你的系统里能做什么”。**

上图是 Web BFF 的典型结构。桌面或本机客户端请直接看第 8 节：浏览器只负责登录，Token 由本机进程通过回环回调接收。

---

## 3. 在线版地址与 OIDC 端点

在线版公开入口：

- ShyID 首页：<https://id.3shy.cn>
- 开发者控制台：<https://id.3shy.cn/developer/apps>
- 开发者接入指南：<https://id.3shy.cn/developer/guide>
- 管理员控制台：<https://id.3shy.cn/admin/apps>
- 健康检查：<https://id.3shy.cn/healthz>

Issuer（签发者标识）：

```text
https://id.3shy.cn
```

在线 Discovery 当前可访问：

<https://id.3shy.cn/.well-known/openid-configuration>

| 用途 | 端点 |
| --- | --- |
| Discovery 元数据 | `https://id.3shy.cn/.well-known/openid-configuration` |
| 浏览器授权入口 | `https://id.3shy.cn/oauth2/authorize` |
| 换取 Token | `https://id.3shy.cn/oauth2/token` |
| 获取公钥 JWKS | `https://id.3shy.cn/oauth2/jwks` |
| 获取用户资料 UserInfo | `https://id.3shy.cn/userinfo` |
| 撤销 Token | `https://id.3shy.cn/oauth2/revoke` |
| OIDC 登出端点 | `https://id.3shy.cn/connect/logout` |

实际代码里建议只配置 **Issuer**，授权、Token、JWKS、UserInfo 等地址通过 Discovery 自动读取，不要到处复制粘贴。

---

## 4. 开始前准备

### 4.1 账号权限

- 还没有 ShyID 账号：先向管理员或 `OWNER` 获取邀请码，再到 <https://id.3shy.cn/register> 注册；当前注册流程需要邀请码。
- 普通用户角色是 `USER`，不能进入开发者控制台，也不能搜索 ShyID 用户目录。
- 要让自己的账号进入开发者控制台，需要管理员把角色调整为 `DEVELOPER`。
- 如果暂时没有开发者权限，也可以请 `OWNER` 或 `ADMIN` 在管理后台代建应用和客户端。
- 管理员可以在“管理 → 应用”中变更应用归属；应用工作台把 OAuth 客户端、应用成员和待审批申请放在同一个应用下维护。
- 应用成员只决定“哪些 ShyID 用户可以登录这个应用”，不是业务系统自己的角色系统。成员授权制下，未获授权的用户需要主动申请，由应用归属开发者或管理员审批；开发者不能搜索全量 ShyID 用户。

### 4.2 回调地址

先根据客户端类型准备回调地址。

`WEB（BFF）` 的回调地址需要精确且固定，例如：

- 本地联调：`http://localhost:3000/callback`
- 正式环境：`https://your-app.example.com/callback`

`WEB` 客户端注意：

- 协议、域名、端口、路径、结尾斜杠都要与配置**完全一致**；
- 正式环境必须使用 HTTPS；
- 当前版本的客户端创建后，控制台**不能修改回调地址**。填错时通常只能新建客户端。

`PUBLIC` 桌面/本机客户端推荐登记：

```text
http://127.0.0.1/callback
```

本机客户端启动监听后，可以在授权请求里使用系统分配的随机端口，例如：

```text
http://127.0.0.1:43123/callback
```

ShyID 对回环 IP 地址按 RFC 8252 忽略端口差异，但主机和路径仍需匹配。建议使用 `127.0.0.1`，不要用 `localhost` 代替，因为 `localhost` 不享受随机端口规则。

`PUBLIC` 客户端创建时只允许 HTTPS 回调，或 `127.0.0.0/8`、`[::1]`、`localhost` 的 HTTP 回环回调。不要登记外网 HTTP 地址、URL 用户信息或 `#fragment`。

### 4.3 客户端类型怎么选

当前 ShyID 支持两种 OAuth 客户端：

| 类型 | 持有 Secret | Token 换在哪里 | 当前限制 | 适合场景 |
| --- | --- | --- | --- | --- |
| `WEB（BFF）` | 有 `client_secret` | 你的服务端 | 必须把 Secret 放服务端 | **新手首选、正式系统首选** |
| `PUBLIC（公开客户端）` | 无 Secret | 本机客户端进程或同源服务 | 必须 PKCE；支持 Refresh Token 轮换 | **桌面应用、本机工具、CLI 首选** |

**推荐选择：**

- 有服务端、要接入浏览器用户：选 `WEB（BFF）`。
- 桌面程序、本机工具或需要读取本机密钥库的客户端：选 `PUBLIC（公开客户端）`。
- 纯浏览器 SPA 直接跨域调用 ShyID Token 端点仍不推荐，因为当前 ShyID 的跨域白名单主要面向自己的 `/api/**`；纯 SPA 最好配一个小型 BFF。

---

## 5. 在 ShyID 控制台完成配置

下面以在线版 `https://id.3shy.cn` 为例。

### 步骤 1：登录控制台

打开 <https://id.3shy.cn> 并登录。

### 步骤 2：进入应用管理

- 有 `DEVELOPER` 角色：进入 <https://id.3shy.cn/developer/apps>
- 有 `OWNER` / `ADMIN` 角色：进入 <https://id.3shy.cn/admin/apps>

### 步骤 3：创建业务应用

点击“添加业务应用”或“新建应用”，填写：

- 应用 ID：例如 `my-first-app`，只能使用小写字母、数字和 `-`，长度 3～32；
- 应用名称：给用户看的名称；
- 应用描述：用户同意授权时能看到；
- 首页地址、Logo：可选，填写正式 HTTPS 地址；
- ShyID 登录权限：
  - **所有 ShyID**：所有状态正常的 ShyID 用户都能登录，默认选中；
  - **不允许（成员授权制）**：只有 `ACTIVE` 应用成员才能登录。

### 步骤 4：创建 OAuth 客户端

在该应用下创建客户端：

| 配置项 | 新手建议 |
| --- | --- |
| 客户端名称 | `我的系统 - 本地开发` 或 `我的系统 - 生产` |
| 类型 | Web 业务系统选 `WEB（BFF）`；桌面/本机客户端选 `PUBLIC（公开客户端）` |
| 回调地址 | Web 本地填 `http://localhost:3000/callback`，生产填 HTTPS 地址；本机客户端填 `http://127.0.0.1/callback` |
| 权限 Scope | `openid`、`profile:nickname`、`profile:avatar`；确实需要邮箱时再加 `email` |

Web 系统一次建议至少建两个客户端：

- `本地开发`：回调地址是 `http://localhost:3000/callback`
- `生产环境`：回调地址是 `https://your-app.example.com/callback`

本机客户端如果只登录正式版 ShyID，可以只建一个 `PUBLIC` 客户端，回调登记 `http://127.0.0.1/callback`，每次启动由客户端申请随机端口。

### 步骤 5：保存客户端凭据

创建成功后页面会显示：

- `client_id`
- `client_secret`（只有 `WEB` 客户端有）

`WEB` 的 `client_secret` **通常只显示一次**。请马上放进密码管理器或服务端环境变量，不要截图发群、不要提交 Git、不要写进前端代码。

`PUBLIC` 不会生成 `client_secret`。桌面安装包、手机 App 或 CLI 中也没有任何可以安全保存的客户端密钥；安全依赖 PKCE、`state` 和严格回调校验。

如果 `WEB` 的 Secret 丢失，当前没有“重新查看或轮换 Secret”的普通操作方式，通常需要新建客户端。

### 步骤 6：确认“哪些 ShyID 用户可以登录”

ShyID 有两类登录范围：

- **所有 ShyID**：所有状态正常的 ShyID 用户都能登录；
- **不允许（成员授权制）**：只有被加入该应用且状态为 `ACTIVE` 的成员才能登录。

开发者可以在“我的应用 → 添加业务应用 / 编辑应用”中直接切换登录范围：

- 新建应用默认是“所有 ShyID”；
- 切换为“成员授权制”后，还需要让用户成为 `ACTIVE` 成员；
- 管理员仍然可以在“管理 → 应用”中维护相同设置；
- 即使应用是“所有 ShyID”，被显式设为 `DISABLED` 的应用成员仍会被禁止登录。

成员授权制采用“用户主动申请、开发者审批”：

1. 非成员尝试登录时，ShyID 显示“当前账号未获此应用授权”，不会继续到授权确认页；
2. 用户可填写可选说明并提交加入申请，此时才会把自己的用户名、显示名、头像和申请说明展示给应用归属开发者及管理员；
3. 开发者在“我的应用 → 待审批”中批准或拒绝。开发者只能看到主动申请自己应用的用户，不能搜索全量 ShyID 用户；
4. 批准后，用户返回原应用重新发起登录，并仍需在 ShyID 授权页确认具体 Scope；
5. 被应用显式禁止的成员不能通过申请绕过封禁，需要由应用管理者先重新启用。

管理员可以在统一应用工作台的“应用成员”中手工添加用户、启停成员或移除成员，也可以处理同一批待审批申请。管理员可把应用归属变更为状态正常的 `DEVELOPER`、`ADMIN` 或 `OWNER`；变更归属不会改变现有客户端、成员和授权关系，待审批申请会保留并交给新归属人处理。

---

## 6. Scope 与用户字段

当前 ShyID 使用细粒度 Scope，**没有旧的聚合 `profile` Scope**。

| Scope | 是否必需 | 能拿到什么 | 说明 |
| --- | --- | --- | --- |
| `openid` | 必需 | Token：`sub`、`app_id`、`identity_scope`、`role`；UserInfo：`sub`、`identity_scope`、`role` | 基础登录身份 |
| `profile:nickname` | 可选 | `preferred_username`、`name` | 用户名与展示名 |
| `profile:avatar` | 可选 | `picture` | 用户设置了头像时返回 |
| `email` | 可选 | `email`、`email_verified` | 只在确有业务需要时申请 |

不要申请旧教程里的 `offline_access`：它不在当前 Scope 目录中，`WEB` 和 `PUBLIC` 客户端都不需要靠它才能刷新 Token。

### 字段怎么用

| 字段 | 主要出现位置 | 示例 | 正确用途 |
| --- | --- | --- | --- |
| `sub` | ID Token、Access Token、UserInfo | `u_xxx` | **你系统里的 ShyID 用户关联主键** |
| `preferred_username` | ID Token、Access Token、UserInfo | `alice` | 页面显示；不要当主键 |
| `name` | ID Token、Access Token、UserInfo | `Alice` | 展示名；允许用户后续修改 |
| `picture` | ID Token、Access Token、UserInfo | `https://...` | 头像地址；可能为空 |
| `email` | ID Token、Access Token、UserInfo | `alice@example.com` | 联系信息；未经 ShyID 验证时注意 `email_verified` |
| `email_verified` | ID Token、Access Token、UserInfo | `true` / `false` | 判断邮箱验证状态 |
| `app_id` | **当前只在 Token 中，不在 UserInfo 中** | `my-first-app` | 判断 Token 属于哪个 ShyID 应用 |
| `identity_scope` | Token、UserInfo | 当前通常为应用 ID | 作为上下文或审计字段，不要写死实现细节 |
| `role` | Token、UserInfo | `Admin` / `User` | ShyID 提供的身份上下文，**不要直接当业务权限** |

关于 `role`：

- ShyID 的 `OWNER` / `ADMIN` 会映射成 `Admin`；
- 归属当前应用的 `DEVELOPER` 可在同意页选择本次以 `Admin` 或 `User` 登录；
- 其他用户返回 `User`；
- 这是平台和开发场景的登录上下文，不代表你系统的订单管理员、审核员等业务角色。

建议在本地建立用户关联表：

```sql
CREATE TABLE app_user (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  shyid_sub VARCHAR(128) NOT NULL UNIQUE,
  display_name VARCHAR(128),
  avatar_url VARCHAR(1024),
  local_role VARCHAR(32) NOT NULL DEFAULT 'USER',
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
```

首次登录时按 `sub` 查不到就创建本地用户；以后按同一个 `sub` 关联。**不要首次登录时仅凭邮箱自动合并已有账号**，否则可能出现账号冒领或误合并。

---

## 7. 可复制模板：Node.js + Express BFF

这一节给出一个最小但可运行的本地模板。它演示：

- OIDC Discovery；
- Authorization Code + PKCE（S256）；
- `state`、`nonce` 校验；
- 服务端用 `client_secret_basic` 换取 Token；
- 获取并校验收到的用户资料；
- 用 HttpOnly Cookie 保存自己的会话；
- Refresh Token 到期刷新；
- 撤销 Token 并退出本地会话。

> 运行要求：推荐 Node.js 22 或 24 LTS；最低 Node.js 20.6+（示例使用了 `node --env-file`）。示例依赖：Express 5、express-session、openid-client 6。

### 7.1 创建项目

```powershell
mkdir shyid-bff-demo
cd shyid-bff-demo
npm init -y
npm install express@^5.3.0 express-session@^1.19.0 openid-client@^6.9.1
```

在项目根目录创建 `.gitignore`，先防止密钥被提交：

```gitignore
node_modules/
.env
npm-debug.log*
```

### 7.2 `package.json`

确保包含 `"type": "module"`，并添加启动脚本：

```json
{
  "name": "shyid-bff-demo",
  "private": true,
  "type": "module",
  "scripts": {
    "start": "node --env-file=.env server.js"
  },
  "dependencies": {
    "express": "^5.3.0",
    "express-session": "^1.19.0",
    "openid-client": "^6.9.1"
  }
}
```

### 7.3 `.env.example`

复制为 `.env` 后填写真实值。`.env` 不要提交 Git。

```dotenv
PORT=3000
APP_BASE_URL=http://localhost:3000
NODE_ENV=development
# 只有确认前面存在可信的 HTTPS 反向代理时才设为 1
TRUST_PROXY=0

# 请用等价于 openssl rand -hex 32 的高强度随机值替换
# Windows 也可运行：node -e "console.log(require('node:crypto').randomBytes(32).toString('hex'))"
SESSION_SECRET=replace-with-a-long-random-session-secret

SHYID_ISSUER=https://id.3shy.cn
OIDC_CLIENT_ID=replace-with-client-id
OIDC_CLIENT_SECRET=replace-with-client-secret
OIDC_SCOPES=openid profile:nickname profile:avatar

# 只有本地 HTTP 调试 ShyID 时才设为 true；生产必须为 false
OIDC_ALLOW_INSECURE=false
```

### 7.4 `server.js`

```js
import { randomBytes, timingSafeEqual } from 'node:crypto'
import express from 'express'
import session from 'express-session'
import * as client from 'openid-client'

const required = ['APP_BASE_URL', 'SESSION_SECRET', 'SHYID_ISSUER', 'OIDC_CLIENT_ID', 'OIDC_CLIENT_SECRET']
for (const key of required) {
  if (!process.env[key]) {
    throw new Error(`缺少环境变量：${key}`)
  }
}
for (const key of ['SESSION_SECRET', 'OIDC_CLIENT_ID', 'OIDC_CLIENT_SECRET']) {
  if (process.env[key].startsWith('replace-with-')) {
    throw new Error(`${key} 仍是示例占位值，请替换成真实值`)
  }
}
if (Buffer.byteLength(process.env.SESSION_SECRET, 'utf8') < 32) {
  throw new Error('SESSION_SECRET 至少需要 32 字节随机值')
}

const isProduction = process.env.NODE_ENV === 'production'
const appBaseUrl = process.env.APP_BASE_URL.replace(/\/+$/, '')
const redirectUri = `${appBaseUrl}/callback`
const scopes = process.env.OIDC_SCOPES || 'openid profile:nickname profile:avatar'
const allowInsecure = process.env.OIDC_ALLOW_INSECURE === 'true'
if (isProduction && allowInsecure) {
  throw new Error('生产环境禁止设置 OIDC_ALLOW_INSECURE=true')
}

// ShyID 的 WEB 客户端注册的是 client_secret_basic，因此这里显式指定 Basic。
const oidc = await client.discovery(
  new URL(process.env.SHYID_ISSUER),
  process.env.OIDC_CLIENT_ID,
  process.env.OIDC_CLIENT_SECRET,
  client.ClientSecretBasic(process.env.OIDC_CLIENT_SECRET),
  allowInsecure ? { execute: [client.allowInsecureRequests] } : {},
)

const app = express()
if (process.env.TRUST_PROXY === '1') {
  app.set('trust proxy', 1)
}
app.use(express.urlencoded({ extended: false }))
app.use(
  session({
    name: 'shyid_demo_session',
    secret: process.env.SESSION_SECRET,
    resave: false,
    saveUninitialized: false,
    cookie: {
      httpOnly: true,
      sameSite: 'lax',
      secure: isProduction,
      maxAge: 7 * 24 * 60 * 60 * 1000,
    },
  }),
)

function saveSession(req) {
  return new Promise((resolve, reject) => {
    req.session.save((error) => (error ? reject(error) : resolve()))
  })
}

function regenerateSession(req) {
  return new Promise((resolve, reject) => {
    req.session.regenerate((error) => (error ? reject(error) : resolve()))
  })
}

function destroySession(req) {
  return new Promise((resolve, reject) => {
    req.session.destroy((error) => (error ? reject(error) : resolve()))
  })
}

function csrfToken(req) {
  if (!req.session.csrfToken) {
    req.session.csrfToken = randomBytes(32).toString('base64url')
  }
  return req.session.csrfToken
}

function validCsrf(req) {
  const left = Buffer.from(req.body.csrf || '')
  const right = Buffer.from(req.session.csrfToken || '')
  return left.length === right.length && left.length > 0 && timingSafeEqual(left, right)
}

function escapeHtml(value) {
  return String(value).replace(/[&<>"']/g, (char) => {
    return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[char]
  })
}

const refreshInFlight = new Map()

async function ensureFreshAccessToken(req) {
  const tokens = req.session.tokens
  if (!tokens || Date.now() < tokens.expiresAt - 60_000) {
    return
  }

  const sessionKey = req.sessionID
  let refreshTask = refreshInFlight.get(sessionKey)
  if (!refreshTask) {
    if (!tokens.refreshToken) {
      throw new Error('Access Token 已过期，且没有 Refresh Token')
    }
    refreshTask = (async () => {
      const refreshed = await client.refreshTokenGrant(oidc, tokens.refreshToken)
      const refreshedClaims = refreshed.claims()
      if (refreshedClaims?.sub && refreshedClaims.sub !== req.session.user?.sub) {
        throw new Error('刷新后的用户 sub 与当前会话不一致')
      }
      return {
        accessToken: refreshed.access_token,
        // Refresh Token 会轮换：每次都必须保存响应中的新值。
        refreshToken: refreshed.refresh_token || tokens.refreshToken,
        expiresAt: Date.now() + (refreshed.expiresIn() ?? 900) * 1000,
      }
    })()
    refreshInFlight.set(sessionKey, refreshTask)
  }

  try {
    // 同一进程内，同一 Session 的并发请求复用同一个刷新任务。
    req.session.tokens = await refreshTask
    await saveSession(req)
  } finally {
    if (refreshInFlight.get(sessionKey) === refreshTask) {
      refreshInFlight.delete(sessionKey)
    }
  }
}

app.get('/', (req, res) => {
  if (!req.session.user) {
    return res.type('html').send(`
      <!doctype html>
      <meta charset="utf-8">
      <title>ShyID BFF Demo</title>
      <h1>ShyID BFF Demo</h1>
      <p><a href="/login">使用 ShyID 登录</a></p>
    `)
  }

  const csrf = csrfToken(req)
  res.type('html').send(`
    <!doctype html>
    <meta charset="utf-8">
    <title>ShyID BFF Demo</title>
    <h1>已登录</h1>
    <p>当前用户：${escapeHtml(req.session.user.name || req.session.user.username || req.session.user.sub)}</p>
    <pre>${escapeHtml(JSON.stringify(req.session.user, null, 2))}</pre>
    <p><a href="/api/me">查看 /api/me</a></p>
    <form method="post" action="/logout">
      <input type="hidden" name="csrf" value="${escapeHtml(csrf)}">
      <button type="submit">退出登录</button>
    </form>
  `)
})

app.get('/login', async (req, res) => {
  const state = client.randomState()
  const nonce = client.randomNonce()
  const codeVerifier = client.randomPKCECodeVerifier()
  const codeChallenge = await client.calculatePKCECodeChallenge(codeVerifier)

  req.session.oidcFlow = { state, nonce, codeVerifier, createdAt: Date.now() }
  await saveSession(req)

  const authorizationUrl = client.buildAuthorizationUrl(oidc, {
    redirect_uri: redirectUri,
    scope: scopes,
    state,
    nonce,
    code_challenge: codeChallenge,
    code_challenge_method: 'S256',
  })

  res.redirect(authorizationUrl.href)
})

app.get('/callback', async (req, res, next) => {
  const pending = req.session.oidcFlow
  delete req.session.oidcFlow

  if (!pending || Date.now() - pending.createdAt > 10 * 60 * 1000) {
    return res.status(400).send('登录请求已过期，或当前浏览器会话中找不到 state，请重新点击登录。')
  }

  try {
    const currentUrl = new URL(req.originalUrl, `${appBaseUrl}/`)
    const tokens = await client.authorizationCodeGrant(oidc, currentUrl, {
      pkceCodeVerifier: pending.codeVerifier,
      expectedState: pending.state,
      expectedNonce: pending.nonce,
      idTokenExpected: true,
    })

    const idClaims = tokens.claims()
    if (!idClaims?.sub) {
      throw new Error('响应中缺少有效的 ID Token / sub')
    }

    // 调用 UserInfo，并校验其中的 sub 与 ID Token 一致。
    const profile = await client.fetchUserInfo(oidc, tokens.access_token, idClaims.sub)

    // 登录成功后更换 Session ID，降低会话固定攻击风险。
    await regenerateSession(req)
    req.session.user = {
      sub: profile.sub,
      username: profile.preferred_username ?? null,
      name: profile.name ?? null,
      avatar: profile.picture ?? null,
      email: profile.email ?? null,
      emailVerified: profile.email_verified ?? null,
      appId: idClaims.app_id ?? null,
      role: profile.role ?? null,
      identityScope: profile.identity_scope ?? null,
    }
    req.session.tokens = {
      accessToken: tokens.access_token,
      refreshToken: tokens.refresh_token ?? null,
      expiresAt: Date.now() + (tokens.expiresIn() ?? 900) * 1000,
    }
    await saveSession(req)

    res.redirect('/')
  } catch (error) {
    next(error)
  }
})

app.get('/api/me', async (req, res) => {
  if (!req.session.user) {
    return res.status(401).json({ error: 'unauthorized' })
  }

  try {
    await ensureFreshAccessToken(req)
    res.json({ user: req.session.user })
  } catch (error) {
    console.error('刷新登录态失败：', error.message)
    await destroySession(req)
    res.status(401).json({ error: 'session_expired' })
  }
})

app.post('/logout', async (req, res) => {
  if (!validCsrf(req)) {
    return res.status(403).send('CSRF 校验失败')
  }

  const tokens = req.session.tokens
  const revocations = []
  if (tokens?.refreshToken) {
    revocations.push(
      client.tokenRevocation(oidc, tokens.refreshToken, {
        token_type_hint: 'refresh_token',
      }),
    )
  }
  if (tokens?.accessToken) {
    revocations.push(
      client.tokenRevocation(oidc, tokens.accessToken, {
        token_type_hint: 'access_token',
      }),
    )
  }

  const results = await Promise.allSettled(revocations)
  for (const result of results) {
    if (result.status === 'rejected') {
      // 即使远程撤销失败，也必须清理本地会话。
      console.error('撤销 Token 失败：', result.reason?.message || result.reason)
    }
  }

  await destroySession(req)
  res.clearCookie('shyid_demo_session', {
    httpOnly: true,
    sameSite: 'lax',
    secure: isProduction,
    path: '/',
  })
  res.redirect('/')
})

app.use((error, req, res, next) => {
  console.error('OIDC 登录处理失败：', error)
  if (res.headersSent) {
    return next(error)
  }
  res.status(500).type('text').send(isProduction ? '登录处理失败，请稍后重试。' : error.message)
})

app.listen(Number(process.env.PORT || 3000), () => {
  console.log(`Demo: ${appBaseUrl}`)
  console.log(`Callback: ${redirectUri}`)
  console.log(`Issuer: ${process.env.SHYID_ISSUER}`)
})
```

### 7.5 启动并验证

1. 在 ShyID 创建一个 `WEB（BFF）` 客户端，回调填 `http://localhost:3000/callback`。
2. 把 `client_id`、`client_secret` 写入 `.env`。
3. 启动：

```powershell
npm start
```

4. 浏览器打开 <http://localhost:3000>。
5. 点击“使用 ShyID 登录”，会先跳转到 `https://id.3shy.cn`。
6. 登录并确认授权后，浏览器回到 `http://localhost:3000/callback`。
7. `server.js` 在服务端换 Token、获取用户资料，然后跳回首页。
8. 首页显示当前用户，`/api/me` 返回同一个用户对象；页面看不到 Token。
9. 点击“退出登录”，你的本地会话被删除，Refresh Token 会尽量被撤销。

### 7.6 这段示例做了什么保护

- 使用成熟库做 Discovery、签名、Issuer、Audience、过期时间等标准校验；
- 每轮登录都生成新的 `state`、`nonce`、PKCE `code_verifier`；
- 待完成的登录请求最多保留 10 分钟，并强制要求 ID Token；
- `state`、`nonce` 和 `code_verifier` 存在服务端会话里，不放在可被篡改的 URL 中；
- 回调时显式检查 `expectedState`、`expectedNonce`、PKCE；
- `fetchUserInfo` 检查 UserInfo 的 `sub` 与 ID Token 一致；
- 登录成功后重建 Session ID；
- 浏览器只拿 HttpOnly、SameSite=Lax 的会话 Cookie；
- 退出使用 POST + CSRF 校验，尽量撤销 Access/Refresh Token，并清除本地 Cookie；
- 单进程内对同一 Session 的并发刷新做合并，保存新的 Refresh Token，不继续使用旧值。

### 7.7 正式上线前还必须改的地方

示例为了本地学习使用 `express-session` 默认的 MemoryStore，**生产环境不能这样用**：

- 服务一重启会话就丢失，多实例部署也无法共享；
- 请换成 Redis、数据库等持久化 Session Store；
- 对存有 Token 的会话数据设置合理的 TTL、访问权限和备份策略；
- 如果你用 Nginx/SLB 反向代理，确认前面只能经过可信代理后才设置 `TRUST_PROXY=1`；
- 不要记录完整 Cookie、Authorization Header、`client_secret`、Access Token、Refresh Token 或 ID Token；
- 示例的 `refreshInFlight` 只能合并**单个 Node.js 进程内**的刷新。生产多实例部署必须用共享 Token Store，并在同一用户会话维度加分布式锁或数据库原子状态；当前 ShyID 会检测 Refresh Token 重放，真正的并发重复刷新可能让整条 Token 家族失效；
- 业务接口还要根据你的系统情况加登录限流、审计、权限校验和通用 CSRF 防护。

---

## 8. PUBLIC 本机客户端通用接入（桌面程序 / 本机工具）

本节说明如何让桌面程序、本机工具或带图形界面的 CLI 使用 ShyID 登录。内容与编程语言、操作系统和 OIDC 库无关，只描述客户端必须实现的协议行为和用户体验。

### 8.1 适用范围与职责边界

当前推荐的本机登录方式是 **Authorization Code + PKCE + 系统浏览器 + 回环回调**。

| 角色 | 负责内容 |
| --- | --- |
| 用户浏览器 | 展示 ShyID 登录页、TOTP 验证、同意页；保存 ShyID 自己的浏览器会话 Cookie |
| 本机客户端 | 申请回环端口、打开系统浏览器、生成 `state` / `nonce` / PKCE、接收授权码、换取和保管 Token、调用 `/userinfo` |
| ShyID | 验证用户身份、确认“所有 ShyID”或成员授权制规则、记录同意、签发 Token、提供 UserInfo 和撤销接口 |

必须遵守以下边界：

- 客户端不得收集或保存用户的 ShyID 密码，也不得直接调用自己的“密码登录接口”。
- 使用系统默认浏览器，不使用内嵌 WebView；内嵌页面容易让用户把可疑界面误认为 ShyID。
- `PUBLIC` 客户端没有 `client_secret`。写进桌面安装包、CLI 或前端代码的密钥都不算秘密。
- 当前方案要求本机可以监听回环地址并打开系统浏览器。纯无浏览器的远程终端、SSH 环境暂未启用 Device Authorization Grant，不能套用本节流程。
- 当前只开放 HTTPS 回调或 `127.0.0.0/8`、`[::1]`、`localhost` 的 HTTP 回环回调，尚未开放 `myapp://callback` 这类自定义协议。
- 本机客户端只使用授权码流程，不使用隐式流程、密码模式或 `client_credentials`。

### 8.2 在控制台创建 PUBLIC 客户端

| 配置项 | 填写内容 |
| --- | --- |
| 类型 | `PUBLIC（公开客户端）` |
| 客户端名称 | 例如 `我的桌面程序 - 正式版` |
| 回调地址 | `http://127.0.0.1/callback` |
| Scope | `openid profile:nickname profile:avatar`，需要邮箱时再加 `email` |

创建后只记录 `client_id`，不要寻找 Secret，因为 `PUBLIC` 不会签发 Secret。

如果在升级前已经创建过旧版 `PUBLIC` 客户端，它可能没有 Refresh Token 授权；请新建一个 `PUBLIC` 客户端再接入本流程。

客户端最终使用哪个用户、能访问哪个应用，仍由 ShyID 的用户状态、应用“所有 ShyID / 成员授权制”设置和应用成员状态决定。客户端不能在本地绕过这些限制。

### 8.3 回环回调地址与监听规则

推荐流程是客户端先在本机启动临时 HTTP 监听器，再把实际端口写入 `redirect_uri`。

控制台登记：

```text
http://127.0.0.1/callback
```

客户端运行时授权请求使用：

```text
http://127.0.0.1:43123/callback
```

其中 `43123` 由操作系统分配，每次启动可以不同。ShyID 对回环 IP 地址忽略端口差异，但要求协议、主机和路径与登记值匹配。

具体要求：

1. 监听地址只绑定 `127.0.0.1`（或 IPv6 的 `[::1]`），不要绑定 `0.0.0.0` 或局域网网卡。
2. 优先让系统分配随机可用端口；不要写死端口，也不要静默改用已被占用的端口。
3. 使用 `127.0.0.1` 获取随机端口能力，不要用 `localhost` 代替；`localhost` 只适合固定端口联调。
4. 只接受 `/callback` 路径的 GET 请求，其他路径返回 404。
5. 一个登录事务只能接受一次有效回调；收到第一个回调后立即锁定，忽略后续回调。
6. 为登录设置总超时，建议 5～10 分钟；超时后关闭监听器并清理临时登录数据。
7. 授权请求、Token 请求和最终关闭的监听器必须使用同一个实际 `redirect_uri`，包括同一个端口和路径。
8. 回调页面只展示“登录成功/失败、可关闭页面”，不要把授权码、Token 或错误堆栈渲染到页面中。

### 8.4 准备一次性登录数据

每次用户点击登录都必须重新生成以下随机值，不能跨登录复用：

| 参数 | 生成要求 | 用途 |
| --- | --- | --- |
| `state` | 至少 128 位随机数，推荐 256 位；使用 Base64URL 编码 | 关联浏览器回调与本次本机登录，防止登录 CSRF / 串号 |
| `nonce` | 至少 128 位随机数；使用 Base64URL 编码 | 绑定 ID Token，防止 Token 重放 |
| `code_verifier` | 43～128 个 RFC 7636 合法字符，推荐 64 随机字节转 Base64URL | PKCE 原始随机值，只在 Token 请求中发送 |
| `code_challenge` | `BASE64URL(SHA-256(ASCII(code_verifier)))`，去掉末尾 `=` | 发送给授权端点，证明客户端持有原始 `code_verifier` |

本次登录在内存中保存：

- `state`
- `nonce`
- `code_verifier`
- 实际 `redirect_uri`
- 创建时间
- 本次登录状态（等待中、已完成、已失败）

这些数据不应写入普通配置文件、日志或崩溃报告。若客户端支持同时登录多个账号，必须为每次登录建立独立事务并按 `state` 精确关联。

### 8.5 读取 Discovery 元数据

客户端启动登录前，先读取：

```http
GET https://id.3shy.cn/.well-known/openid-configuration
```

检查以下内容：

1. 响应中的 `issuer` 与配置的 Issuer `https://id.3shy.cn` 完全一致；
2. `authorization_endpoint`、`token_endpoint`、`jwks_uri`、`userinfo_endpoint`、`revocation_endpoint` 存在且使用 HTTPS；
3. 从元数据读取端点，不要把在线版的完整 URL 硬编码进客户端；
4. 生产环境禁止关闭证书校验或允许明文 HTTP。只允许在明确配置的本地开发环境中临时放宽。

Discovery 应该在首次登录时获取并按 HTTP 缓存规则缓存。遇到未知 `kid` 或验签失败时重新获取 JWKS；不要永久缓存公钥，也不要关闭签名校验。

### 8.6 发起授权请求

打开系统默认浏览器访问 `authorization_endpoint`。核心查询参数如下：

| 参数 | 是否必需 | 值或说明 |
| --- | --- | --- |
| `response_type` | 必需 | `code` |
| `client_id` | 必需 | 控制台创建的 PUBLIC 客户端 ID |
| `redirect_uri` | 必需 | 本次实际回环地址，例如 `http://127.0.0.1:43123/callback` |
| `scope` | 必需 | 例如 `openid profile:nickname profile:avatar` |
| `state` | 必需 | 本次登录生成的随机值 |
| `nonce` | OIDC 登录必需 | 本次登录生成的随机值 |
| `code_challenge` | 必需 | PKCE S256 challenge |
| `code_challenge_method` | 必需 | 必须是 `S256`，不要使用 `plain` |

示意 URL：

```text
https://id.3shy.cn/oauth2/authorize
  ?response_type=code
  &client_id=shyid-xxxxxxxxxxxx
  &redirect_uri=http%3A%2F%2F127.0.0.1%3A43123%2Fcallback
  &scope=openid%20profile%3Anickname%20profile%3Aavatar
  &state=...
  &nonce=...
  &code_challenge=...
  &code_challenge_method=S256
```

实际实现中不要手工拼接未编码 URL，使用 HTTP URL 构造器生成。

用户已经在浏览器中登录 ShyID 时，可以直接进入同意页，无需再次输入密码；未登录或会话过期时先完成 ShyID 登录和 TOTP。首次授权的用户会看到同意页，之后是否再次展示取决于 ShyID 保存的授权同意记录。

### 8.7 接收回调并校验 state

回调可能是成功：

```text
http://127.0.0.1:43123/callback?code=一次性授权码&state=原state
```

也可能是用户拒绝或服务端拒绝：

```text
http://127.0.0.1:43123/callback?error=access_denied&error_description=...&state=原state
```

处理顺序必须是：

1. 确认请求路径、登录事务和超时时间有效；
2. 检查 `state` 与本次事务完全相同，推荐使用常量时间比较；
3. 如果存在 `error`，向用户展示可理解的失败信息，不换取 Token；
4. 如果缺少 `code`、缺少 `state` 或 `state` 不匹配，终止登录，绝不尝试换 Token；
5. 将本次事务标记为已消费，避免同一回调重放；
6. 在内存中取得授权码，立即进入 Token 交换；
7. Token 交换和用户信息校验成功后再向浏览器显示“登录成功”；
8. 无论成功失败都要删除临时 `code_verifier`，并关闭本次登录事务和回环监听器。

授权码默认只有 60 秒有效期且只能成功使用一次。客户端不要对授权码交换做自动并发重试。

### 8.8 使用授权码换取 Token

持有授权码的客户端进程向 `token_endpoint` 发送：

```http
POST /oauth2/token HTTP/1.1
Host: id.3shy.cn
Content-Type: application/x-www-form-urlencoded

grant_type=authorization_code
&code=一次性授权码
&redirect_uri=http%3A%2F%2F127.0.0.1%3A43123%2Fcallback
&client_id=shyid-xxxxxxxxxxxx
&code_verifier=本次登录原始verifier
```

`PUBLIC` 客户端注意：

- 不发送 `client_secret`；
- 不设置 HTTP Basic Authorization，也不发送 `client_secret_post` 参数；
- 客户端认证方法使用 `none`，但请求体中仍要携带 `client_id`；
- 不得省略 `code_verifier`，也不能发送错误的 `redirect_uri`；
- 访问 Discovery、Token、UserInfo 和撤销接口时仍使用正常 TLS；如果系统代理会接管回环请求，应让 `127.0.0.1` 绕过代理。

成功响应示例：

```json
{
  "access_token": "eyJ...",
  "token_type": "Bearer",
  "expires_in": 900,
  "scope": "openid profile:nickname profile:avatar",
  "refresh_token": "<redacted-refresh-token>",
  "id_token": "eyJ..."
}
```

默认有效期：

- 授权码：60 秒，一次性；
- Access Token：15 分钟；
- Refresh Token：30 天，每次刷新都会轮换；
- Token 响应和用户资料响应不得存入调试日志。

常见 Token 错误：

- `invalid_client`：用了 Secret 认证方式，或 `client_id` 错误；
- `invalid_grant`：授权码过期、已使用、`redirect_uri` 不一致或 PKCE 校验失败；
- `invalid_request`：缺少必需参数或参数格式错误。

### 8.9 严格校验 ID Token

ID Token 是客户端确认“谁完成了本次登录”的依据。必须使用成熟 OIDC 库校验，不能只做 Base64URL 解码。

至少完成以下校验：

1. 从 Discovery 的 `jwks_uri` 获取公钥，根据 ID Token 头部的 `kid` 选择密钥，验证 JWS 签名；
2. 只接受 ShyID 实际使用的非对称签名算法（当前为 RSA / RS256），拒绝 `none` 和 HMAC 算法；
3. `iss` 必须与 Discovery 的 Issuer 完全一致；
4. `aud` 必须包含当前 `client_id`；
5. `exp` 必须晚于当前时间，`iat` 必须是合理时间，允许的时钟偏差建议不超过 60 秒；
6. `nonce` 必须与本次登录保存的 `nonce` 完全一致；
7. `sub` 必须存在且非空；
8. 如果存在多个 audience，按库规范校验 `azp`。

校验失败时不得把用户标记为已登录，也不能留下半成品 Token。ID Token 用于客户端识别用户，不应直接当作业务 API 的 Bearer Token；调用 API 使用 Access Token，调用 `/userinfo` 使用 Access Token。

### 8.10 调用 UserInfo 并关联本地账号

验证 ID Token 后，携带 Access Token 请求 UserInfo：

```http
GET /userinfo HTTP/1.1
Host: id.3shy.cn
Authorization: Bearer <access_token>
Accept: application/json
```

响应字段取决于客户端获批并申请的 Scope：

| Scope | UserInfo 可能返回 |
| --- | --- |
| `openid` | `sub`、`identity_scope`、`role` |
| `profile:nickname` | `preferred_username`、`name` |
| `profile:avatar` | `picture` |
| `email` | `email`、`email_verified` |

处理规则：

1. 检查 UserInfo 的 `sub` 与已校验 ID Token 的 `sub` 完全一致；不一致时拒绝登录；
2. `preferred_username`、`name`、`picture`、`email` 都可能为空或日后变化，界面必须允许空值；
3. 使用 `sub` 查找或创建本地账号，不要自动按邮箱合并已有账号；
4. `issuer + sub` 才能跨多个身份提供方唯一标识用户；当前只有 ShyID 时，本地保存 `sub` 仍应带有 Issuer 语义；
5. `role` 是 ShyID 提供的登录上下文，不是业务系统的管理员、订单审核员等业务权限；
6. 被禁用用户、移出成员授权名单或应用停用后，ShyID 会在授权、刷新或 UserInfo 阶段拒绝继续使用。

### 8.11 保存登录态与 Token

建议把“本地账号资料”和“凭据”分开保存：

- 本地账号资料：`issuer`、`sub`、显示名、头像、邮箱、最近登录时间；
- 客户端实例状态：上次选择的 `sub`；
- Access Token：优先只放内存，不建议落盘；
- Refresh Token：必须放入操作系统凭据库，例如 Windows Credential Manager、macOS Keychain 或 Linux Secret Service；
- ID Token：如果只用于登录，校验完成后可以丢弃；如需读取展示字段，校验后保存所需 Claim，不要长期信任过期 Claim。

禁止把 Refresh Token 明文保存到 JSON 配置、SQLite、浏览器 LocalStorage、注册表普通字符串、命令行参数、日志或崩溃转储中。日志只记录事件和错误码，不记录 Token、授权码、完整回调 URL、密码和 TOTP。

### 8.12 刷新 Token 与并发控制

Access Token 临近过期时，由持有 Refresh Token 的客户端进程执行刷新：

```http
POST /oauth2/token HTTP/1.1
Host: id.3shy.cn
Content-Type: application/x-www-form-urlencoded

grant_type=refresh_token
&refresh_token=<当前Refresh Token>
&client_id=shyid-xxxxxxxxxxxx
```

处理要求：

1. ShyID 会轮换 Refresh Token，响应会返回新的 `refresh_token`；必须用新值覆盖旧值；
2. 同一账号、同一客户端实例的并发请求必须合并为一次刷新，或在进程间使用互斥锁；
3. 不要用同一个旧 Refresh Token 发起并行刷新；重放检测可能吊销整个 Token 家族，导致其他正常会话也失效；
4. 刷新后重新校验新 ID Token / UserInfo 的 `sub` 与当前账号一致；
5. 刷新不能扩大原有 Scope；客户端不得假装获得了未授权字段；
6. 返回 `invalid_grant` 时说明 Refresh Token 已失效或被撤销，应清除凭据并要求重新登录；
7. 遇到临时网络故障时可保留 Refresh Token 并提示重试，不要在普通超时或断网时立即当作账号过期；
8. 多窗口、多进程共享凭据时必须进行锁协调，避免两个进程同时消费同一个 Refresh Token。

### 8.13 退出登录与撤销 Token

用户主动退出本机账号时，先撤销 Refresh Token：

```http
POST /oauth2/revoke HTTP/1.1
Host: id.3shy.cn
Content-Type: application/x-www-form-urlencoded

token=<refresh_token>
&token_type_hint=refresh_token
&client_id=shyid-xxxxxxxxxxxx
```

然后执行：

1. 如仍持有有效 Access Token，可再调用一次撤销接口并传 `token_type_hint=access_token`；
2. 从系统凭据库删除 Refresh Token；
3. 清除客户端内存中的 Access Token、ID Token Claim 和当前账号状态；
4. 返回登录页或关闭登录窗口；
5. 即使撤销接口暂时失败，也应先清除本地登录态；可在下次联网或安全审计中记录待重试，不能继续把旧 Token 当作有效凭据。

需要区分两种退出：

- **退出当前桌面/本机客户端**：撤销该客户端的 Token，清除本地凭据；ShyID 浏览器里的登录会话仍可能存在。
- **退出 ShyID 浏览器账号**：浏览器会话与客户端 Token 属于不同会话边界。仅关闭桌面程序不会自动让浏览器退出 ShyID；反过来，清除浏览器 Cookie 也不会自动撤销已经签发的 Refresh Token。

如果需要完整的浏览器单点登出，使用 ShyID 的 `/connect/logout`。当前外部客户端没有配置登出后自动回跳的 `post_logout_redirect_uris`，客户端和指南不要依赖自动跳回本地地址。

用户在 ShyID 的“已授权应用”中撤销授权、管理员停用/移除应用成员，或管理员修改客户端 Scope 时，ShyID 会同步撤销对应 Refresh Token 家族。

### 8.14 OIDC 客户端库配置核对表

选择标准 OIDC 库时，确认它支持以下能力；只支持固定商业身份平台、或要求密钥才能配置客户端认证的库，不适合直接接入 `PUBLIC`：

| 配置 | 要求 |
| --- | --- |
| Issuer / Discovery | 支持自定义 Issuer，并自动读取元数据和 JWKS |
| Client ID | 从控制台配置读取，不打包 Secret |
| Client Authentication | `none` / Public Client |
| Grant Types | `authorization_code`、`refresh_token` |
| Response Type | `code` |
| PKCE | 支持并强制 `S256` |
| Redirect URI | 支持本机随机端口回环地址，并用于换 Token |
| Browser | 能打开系统默认浏览器，不强制内嵌 WebView |
| ID Token | 自动校验签名、`iss`、`aud`、`exp`、`nonce` 并暴露 Claim |
| UserInfo | 支持 Access Token 调用，并校验 `sub` |
| Refresh Token | 支持轮换并返回新 Refresh Token |
| Token Storage | 允许应用只保存 Refresh Token 并接入系统凭据库 |

不要为了“方便”关闭库的 TLS、签名、Issuer、Audience、过期时间或 `nonce` 校验。若所用库不支持 OIDC，至少应使用经过审计的 JOSE/OAuth 组件完成相同校验，而不是手写 JWT 验签。

### 8.15 本机客户端上线前检查

- [ ] 客户端类型是 `PUBLIC`，控制台登记 `http://127.0.0.1/callback`；
- [ ] 每次登录重新生成 `state`、`nonce`、`code_verifier`，使用 S256；
- [ ] 回环服务只监听 `127.0.0.1`，成功后立即关闭且只接受一个有效回调；
- [ ] 授权请求、Token 请求和监听器使用同一个实际 `redirect_uri`；
- [ ] Token 请求不携带 Secret 或 Basic Authorization；
- [ ] ID Token 通过 JWKS 验签并校验 Issuer、Audience、有效期和 `nonce`；
- [ ] UserInfo 的 `sub` 与 ID Token 一致，本地账号只按 `issuer + sub` 关联；
- [ ] Access Token 不长期落盘，Refresh Token 存在系统凭据库；
- [ ] 并发刷新已合并，Refresh Token 轮换后立即保存新值；
- [ ] 退出时撤销 Token、清除本地凭据，且不依赖浏览器登出自动回跳；
- [ ] 日志、崩溃报告和遥测不包含密码、TOTP、授权码、Token 或完整回调 URL；
- [ ] 已测试用户拒绝授权、取消登录、超时、回环端口冲突、网络断开、授权码重复使用和 Refresh Token 被服务端撤销。

---

## 9. 不看代码时，至少理解这几步的 HTTP 参数

如果你用的不是 Node.js，下面这些字段可以帮助你对照任何语言的 OIDC 库。

### 9.1 授权跳转

浏览器访问：

```text
https://id.3shy.cn/oauth2/authorize
```

核心查询参数：

| 参数 | 示例 | 说明 |
| --- | --- | --- |
| `response_type` | `code` | 授权码模式 |
| `client_id` | `shyid-xxxxxxxxxxxx` | 控制台创建客户端得到 |
| `redirect_uri` | `http://localhost:3000/callback` | WEB 必须完全一致；PUBLIC 回环 IP 允许随机端口 |
| `scope` | `openid profile:nickname profile:avatar` | 空格分隔 |
| `state` | 随机串 | 防 CSRF/串号，回调必须原样校验 |
| `nonce` | 随机串 | ID Token 防重放，必须校验 |
| `code_challenge` | 随机值的 SHA-256 Base64URL | PKCE |
| `code_challenge_method` | `S256` | 使用 SHA-256，不要用 `plain` |

授权服务器完成登录与同意后，回调：

```text
http://localhost:3000/callback?code=一次性授权码&state=原随机串
```

用户拒绝授权时，可能返回：

```text
http://localhost:3000/callback?error=access_denied&error_description=...&state=原随机串
```

### 9.2 换取 Token

保存授权码的一方（Web BFF 服务端或本机客户端进程）向 `https://id.3shy.cn/oauth2/token` 发送表单请求：

- `grant_type=authorization_code`
- `code=回调收到的授权码`
- `redirect_uri=与授权请求完全相同的地址`
- `code_verifier=发起登录时保存的 PKCE 原始随机串`

当前 ShyID 的 `WEB` 客户端使用 `client_secret_basic`：`client_id` 和 `client_secret` 放在 HTTP Basic Authorization 头里。许多库默认使用 `client_secret_post`，此时会认证失败；BFF 示例已显式设置 `ClientSecretBasic`。

`PUBLIC` 客户端没有 Secret，使用 `ClientAuthenticationMethod.NONE`，但 Token 请求仍然必须携带 `client_id` 和授权码阶段的 `code_verifier`。使用标准 OIDC 库时，设置 `client.None()` 即可。

成功响应通常包含：

- `access_token`
- `expires_in`（当前默认 15 分钟）
- `refresh_token`（`WEB` 和 `PUBLIC` 都有；当前默认 30 天且每次轮换）
- `id_token`
- `token_type`

授权码当前默认 60 秒内有效，而且只能成功换一次。不要把“换 Token”做成浏览器并行重试接口。

### 9.3 刷新 Token

快过期时，由持有 Refresh Token 的一方（Web 服务端或本机客户端进程）向 Token 端点发送：

- `grant_type=refresh_token`
- `refresh_token=当前保存的 Refresh Token`
- `client_id=你的 client_id`（`PUBLIC` 客户端没有 Secret）

当前 ShyID 会轮换 Refresh Token：

- 响应会给出新 Refresh Token；
- 必须用新值覆盖旧值；
- 再次拿旧 Refresh Token 使用可能触发重放检测，导致整条 Token 家族被吊销；
- 刷新失败时清理本地会话，让用户重新登录。

### 9.4 获取用户资料

调用方带着 `Authorization: Bearer <access_token>` 调用 `https://id.3shy.cn/userinfo`。Web BFF 在服务端调用，桌面/本机客户端直接在本机进程调用。

成熟 OIDC 库通常会自动完成：

1. 读取 Discovery 中的 `jwks_uri`；
2. 用 JWKS 验证 ID Token 签名；
3. 校验 `iss`、`aud`、`exp`、`nonce`；
4. 校验 UserInfo 的 `sub` 与 ID Token 一致。

**不要跳过这些校验，也不要直接相信 Base64 解码出来的 JWT 内容。**

---

## 10. 退出登录与单点登录边界

新手最容易误解的一点是：“调用一个 ShyID 登出地址，是不是所有系统都一起退出了？”

当前版本请这样理解：

1. **先退出你自己的系统**：销毁本地 Session，删除保存的 Token；
2. 退出前调用 `/oauth2/revoke` 撤销 Refresh Token；桌面/本机客户端也必须这样做，不能只删除本地文件；
3. 清掉浏览器里你自己的会话 Cookie；
4. ShyID 的 `/connect/logout` 端点虽然存在，但当前没有为外部客户端配置“登出后自动回跳”的 `post_logout_redirect_uris`；
5. 不要依赖“退出你的系统会自动退出所有 ShyID 应用”；
6. 如果你的系统有敏感操作，用户重新登录时仍要经过正常的 ShyID 授权或会话检查。

用户在 ShyID 的“已授权应用”中撤销授权、管理员停用成员或客户端修改 Scope 时，ShyID 也会撤销对应的 Refresh Token 家族。接入方应先保证自己系统的本地退出和 Token 撤销可靠；未来如果 ShyID 为客户端补充了标准的 RP-Initiated Logout 配置，再接入自动回跳。

---

## 11. 常见报错排查表

| 现象/错误码 | 常见原因 | 解决方法 |
| --- | --- | --- |
| `redirect_uri_mismatch` 或回调地址错误页 | WEB 的协议、域名、端口、路径、结尾 `/` 与登记值不同；PUBLIC 使用了非回环主机或不匹配的回环路径 | WEB 逐字符比对；PUBLIC 使用 `127.0.0.1` 并确保路径一致；当前回调地址通常不能修改，需新建客户端 |
| `invalid_client` | `client_id`/`client_secret` 错误；把 `WEB` 客户端当 PUBLIC；认证方式不对 | WEB 确认 Secret 完整并显式使用 `client_secret_basic`；PUBLIC 不发送 Secret，并使用 `token_endpoint_auth_method=none`（openid-client 用 `None()`） |
| `invalid_grant` | 授权码超过 60 秒、已使用、`redirect_uri` 不一致、PKCE 校验失败、Refresh Token 已被轮换 | 重新发起登录；刷新时保存响应里的新 Refresh Token |
| `invalid_scope` | 申请了 `profile` 这个旧 Scope，或客户端未勾选该 Scope | 改用 `profile:nickname`、`profile:avatar`，并在控制台配置 |
| 登录后报 `identity_not_in_scope` | 应用采用成员授权制且当前 ShyID 不是 `ACTIVE` 成员，或成员被 `DISABLED` | 非成员可在拒绝页主动申请加入并等待开发者审批；显式 `DISABLED` 的成员需要应用管理者重新启用 |
| `state` 校验失败 | 换了浏览器/域名；Session Store 不共享；同时开多个登录标签页导致临时值被覆盖 | 保持回调域名一致；使用共享 Session Store；一次只走一个登录流程 |
| 回调一直提示“找不到 state” | Cookie 未发送、`Secure` Cookie 配在 HTTP、代理协议头不对、Session 在重启后丢失 | 本地 HTTP 关闭 `secure`；正式环境正确传 `X-Forwarded-Proto`；改用持久 Session Store |
| 授权回来后没有 `email` / 头像 / 昵称 | 客户端没申请对应 Scope，或用户资料本身为空 | 检查 `openid` 之外的细粒度 Scope；页面允许字段为空 |
| UserInfo 返回 `401` | Access Token 过期、格式放错、Token 不是当前客户端签发 | 通过 `Authorization: Bearer` 发送；先用 Refresh Token 刷新 |
| Token 端点浏览器报 CORS 错误 | 在外部 SPA 浏览器中直接跨域换 Token | 改成服务端 BFF；不要给 ShyID 任意放开跨域 |
| ShyID 重启后旧 ID Token / Access Token 验签失败 | 服务端没有配置持久化签名密钥，每次启动都会生成临时 RSA 密钥 | 生产配置 `SHYID_JWT_PRIVATE_KEY_PATH`；客户端使用标准库按 `kid` 刷新 JWKS；验签失败时刷新 Token 或重新登录 |
| Discovery 的 `scopes_supported` 只显示 `openid` | 元数据里没有完整展开可选 Scope | 实际可选 Scope 以控制台目录和客户端配置为准，代码中显式请求配置好的 Scope |
| 页面偶尔 15 分钟后请求失败 | Access Token 过期，但没处理 Refresh Token | Web 在服务端刷新 Token，PUBLIC 在本机进程刷新；处理并发刷新，失败则清理会话 |

---

## 12. 本地启动 ShyID 源码（一般接入者可以跳过）

如果你只是开发自己的业务系统并使用在线版 ShyID，**不需要启动 ShyID 源码**。

只有在维护或二次开发 ShyID 时才需要本地运行。核心依赖：

- JDK 21
- MySQL 8.4
- Redis 7
- Maven
- Node.js / pnpm（构建前端）

先构建后端（如果还要直接运行构建后的前端静态文件，再执行 `web build`）：

```bash
mvn -B -ntp -f server-java/pom.xml -DskipTests package
corepack pnpm --dir web install
corepack pnpm --dir web build
```

再准备环境变量并启动后端。首次部署需要长期保存两类密钥：

1. 运行一次 `openssl rand -base64 32`，把结果保存为 `SHYID_ENCRYPTION_KEY`；
2. 生成至少 2048 位的 PKCS#8 RSA 私钥，保存为 `SHYID_JWT_PRIVATE_KEY_PATH` 指向的文件。

```bash
openssl rand -base64 32
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-private.pem

mysql -u root -p < init.sql
mysql -u root -p shyid < migration.sql

# 存量升级时，再按版本执行尚未应用的迁移：
mysql -u root -p shyid < migrations/v7-app-join-requests.sql
mysql -u root -p shyid < migrations/v8-audit-search-indexes.sql

export DB_HOST=127.0.0.1 DB_PORT=3306 DB_NAME=shyid DB_USER=shyid DB_PASSWORD=...
export REDIS_HOST=127.0.0.1 REDIS_PORT=6379 REDIS_PASSWORD=...
export SHYID_BASE_URL=http://localhost:8088
export SHYID_ISSUER=http://localhost:8088
export SHYID_WEB_BASE_URL=http://localhost:5173
export SHYID_CORS_ALLOWED_ORIGINS=http://localhost:5173
export SHYID_COOKIE_SECURE=false
export SHYID_ENCRYPTION_KEY="粘贴刚刚生成并保存的完整 Base64 值"
export SHYID_JWT_PRIVATE_KEY_PATH="$PWD/jwt-private.pem"
export SHYID_JWT_KEY_ID=shyid-local
java -jar server-java/target/shyid-server-0.1.0-SNAPSHOT.jar
```

本地调试前端时，另开一个终端运行：

```bash
corepack pnpm --dir web dev
```

如果未配置 `SHYID_OWNER_PASSWORD`，首次启动会生成临时 Owner 密码并打印在后端日志中，首次登录后必须修改。`SHYID_ENCRYPTION_KEY` 必须是稳定的 32 字节 Base64 值，不要照填占位符。

`SHYID_JWT_PRIVATE_KEY_PATH` 和 `SHYID_JWT_PRIVATE_KEY` 二选一；推荐挂载 PEM 文件。两者都不配置时，后端会打印警告并使用临时 RSA 密钥，只适合临时开发，因为每次重启都会让旧 Token 无法验签。

`SHYID_JWT_KEY_ID` 用于给持久化密钥起一个稳定名字；可以留空，留空时后端会使用公钥指纹。

本地接入地址通常是：

| 对象 | 地址 |
| --- | --- |
| ShyID 后端 / Issuer | `http://localhost:8088` |
| ShyID 前端 | `http://localhost:5173` |
| 你的业务 BFF | `http://localhost:3000` |
| 你的回调地址 | `http://localhost:3000/callback` |
| 本机 PUBLIC 回调 | 登记 `http://127.0.0.1/callback`，运行时端口可随机 |

本地 HTTP 调试时，在业务系统 `.env` 设置：

```dotenv
SHYID_ISSUER=http://localhost:8088
APP_BASE_URL=http://localhost:3000
OIDC_ALLOW_INSECURE=true
```

安全提醒：

- `OIDC_ALLOW_INSECURE=true` 只能用于本地开发；
- `migration.sql` 是旧库迁移脚本，可能删除旧模块表，已有数据必须先备份并按迁移说明执行；
- 不要把 `.env`、数据库密码、`SHYID_ENCRYPTION_KEY`、JWT 私钥提交到仓库；
- 本地应用 `demo` 下的客户端 `shyid-demo` 和 Secret `demo-secret` 只用于源码自测，不要照抄到业务系统。

---

## 13. 上线检查清单

### ShyID 控制台

- [ ] 本地、生产分别创建了客户端；
- [ ] WEB 的生产回调地址使用 HTTPS，且与代码完全一致；
- [ ] 桌面/本机客户端使用 `PUBLIC（公开客户端）`，登记 `http://127.0.0.1/callback`；
- [ ] 只勾选业务确实需要的 Scope；
- [ ] 已确认应用是“所有 ShyID”还是“成员授权制”；
- [ ] 成员授权制下，成员状态正确，待审批申请由应用归属开发者或管理员及时处理；
- [ ] WEB Secret 只保存在服务端密钥系统，没有进入前端或 Git；PUBLIC 客户端没有 Secret。

### 你的系统

- [ ] WEB 的 `client_secret` 只存在于服务端环境变量或密钥管理服务；
- [ ] 使用标准 OIDC 库完成 Discovery、PKCE、状态校验、ID Token 校验；
- [ ] 按 `sub` 建立本地用户关联；
- [ ] Web 前端拿不到 Access Token/Refresh Token，只有 HttpOnly 会话 Cookie；
- [ ] PUBLIC 本机客户端使用系统浏览器和 `127.0.0.1` 回环回调，不使用内嵌 WebView 收集密码；
- [ ] PUBLIC 的 Refresh Token 存入系统密钥库，不写进普通配置文件；
- [ ] Web 登录成功后更换 Session ID，生产 Session Store 可持久化并支持多实例；
- [ ] Refresh Token 轮换后覆盖旧值，并处理并发刷新；
- [ ] Token 刷新失败或用户被禁用时清理本地会话；
- [ ] 退出时销毁本地会话并撤销 Token；
- [ ] 日志会脱敏，不打印 Secret、Token、Cookie；
- [ ] 业务权限在本地系统中独立判断，不直接信任 `role`；
- [ ] 对外接口有登录限流、错误处理和审计；
- [ ] Nginx/代理正确透传 `Host` 和 `X-Forwarded-Proto`；
- [ ] 使用标准 OIDC 库处理 JWKS 缓存与密钥轮换。

### 最少测试场景

- [ ] 新用户第一次登录并创建本地账号；
- [ ] 老用户再次登录仍关联到同一个 `sub`；
- [ ] 用户在 ShyID 取消授权；
- [ ] `state` 被篡改时拒绝登录；
- [ ] PUBLIC 客户端未携带 PKCE 时被拒绝，随机回环端口可以正常回调；
- [ ] 授权码重复使用时失败；
- [ ] Token 过期后能刷新，且旧 Refresh Token 不再使用；
- [ ] 用户撤销应用授权后，原 Refresh Token 不能继续刷新；
- [ ] 被禁用成员无法登录；
- [ ] 退出后访问受保护接口返回未登录；
- [ ] 同一用户在新设备登录不会破坏另一台设备的正常会话；
- [ ] ShyID 公钥变化后能通过刷新 JWKS或重新登录恢复。

---

## 14. 参考资料

- 在线版 OIDC Discovery：<https://id.3shy.cn/.well-known/openid-configuration>
- `openid-client`：<https://github.com/panva/openid-client>
- OAuth 2.0 for Native Apps（RFC 8252）：<https://www.rfc-editor.org/rfc/rfc8252>
- OpenID Connect Core 1.0：<https://openid.net/specs/openid-connect-core-1_0.html>
- OAuth 2.0 安全最佳实践：<https://www.rfc-editor.org/rfc/rfc9700>
- PKCE：<https://www.rfc-editor.org/rfc/rfc7636>

如果你只能记住一句话：**让专业 OIDC 库处理协议细节，让服务端保管密钥与 Token，让你的系统只认 `sub` 和自己签发的会话。**
