import express from 'express'
import session from 'express-session'
import * as client from 'openid-client'

const issuer = process.env.SHYID_ISSUER ?? 'http://localhost:8088'
const baseUrl = process.env.DEMO_BASE_URL ?? 'http://localhost:3000'
const clientId = process.env.SHYID_CLIENT_ID ?? 'shyid-demo'
const clientSecret = process.env.SHYID_CLIENT_SECRET ?? 'demo-secret'
const redirectUri = new URL('/callback', baseUrl).href
const scope = 'openid profile email'
const sessionSecret = process.env.DEMO_SESSION_SECRET ?? 'local-demo-only-change-me'

const config = await client.discovery(
  new URL(issuer),
  clientId,
  clientSecret,
  client.ClientSecretBasic(clientSecret),
  { execute: [client.allowInsecureRequests] },
)

const app = express()
app.set('trust proxy', 1)
app.use(session({
  name: 'shyid-demo-session',
  secret: sessionSecret,
  resave: false,
  saveUninitialized: false,
  cookie: { httpOnly: true, sameSite: 'lax', secure: baseUrl.startsWith('https://') },
}))

function escapeHtml(value) {
  return String(value)
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
}

function page(body) {
  return `<!doctype html>
<html lang="zh-CN">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>ShyID Demo Client</title>
  <style>
    :root { --mist:#fbe9ee; --surface:#fff8fa; --ink:#2c1b24; --rose:#9b3b5f; --beacon:#d9557e; --silt:#6d5a62; --line:#edd3dc; }
    * { box-sizing:border-box; }
    body { margin:0; min-height:100vh; display:grid; place-items:center; padding:32px 16px; background:var(--mist); color:var(--ink); font-family:"Noto Sans SC","PingFang SC","Microsoft YaHei",system-ui,sans-serif; line-height:1.75; }
    main { width:min(620px,100%); padding:40px; background:var(--surface); border:1px solid var(--line); }
    .brand { display:flex; align-items:center; gap:8px; font-weight:600; }
    .brand::after { content:""; width:6px; height:6px; border-radius:999px; background:var(--beacon); }
    h1 { margin:20px 0 8px; font-size:28px; line-height:1.4; }
    p { color:var(--silt); }
    a { color:var(--rose); }
    .btn { display:inline-flex; min-height:44px; align-items:center; padding:10px 20px; margin-top:12px; border-radius:3px; background:var(--rose); color:#fff7fa; text-decoration:none; }
    pre { padding:16px; overflow:auto; background:var(--mist); border-left:2px solid var(--beacon); font-size:12px; }
    .hairline { height:1px; background:var(--line); margin:24px 0; }
  </style>
</head>
<body><main>${body}</main></body>
</html>`
}

app.get('/', (req, res) => {
  if (req.session.profile) {
    res.send(page(`
      <div class="brand">ShyID Demo</div>
      <h1>已使用 ShyID 登录</h1>
      <p>这个页面只展示 BFF 服务端拿到的 claims；token 没有下发到浏览器。</p>
      <div class="hairline"></div>
      <pre>${escapeHtml(JSON.stringify(req.session.profile, null, 2))}</pre>
      <p><a href="/logout">退出</a></p>
    `))
    return
  }
  res.send(page(`
    <div class="brand">ShyID Demo</div>
    <h1>第三方 OIDC 测试客户端</h1>
    <p>这是一个 BFF 示例：浏览器只持有会话 Cookie，access / refresh token 留在服务端。</p>
    <a class="btn" href="/login">使用 ShyID 登录</a>
  `))
})

app.get('/login', async (req, res) => {
  const codeVerifier = client.randomPKCECodeVerifier()
  const codeChallenge = await client.calculatePKCECodeChallenge(codeVerifier)
  const state = client.randomState()
  req.session.oidc = { codeVerifier, state }
  const authorizationUrl = client.buildAuthorizationUrl(config, {
    redirect_uri: redirectUri,
    scope,
    code_challenge: codeChallenge,
    code_challenge_method: 'S256',
    state,
  })
  res.redirect(authorizationUrl.href)
})

app.get('/callback', async (req, res, next) => {
  try {
    const params = req.session.oidc
    if (!params) {
      res.status(400).send(page('<h1>登录状态已过期</h1><p><a href="/login">重新登录</a></p>'))
      return
    }
    const currentUrl = new URL(req.originalUrl, baseUrl)
    const tokens = await client.authorizationCodeGrant(config, currentUrl, {
      pkceCodeVerifier: params.codeVerifier,
      expectedState: params.state,
    })
    const claims = tokens.claims()
    const userinfo = claims?.sub
      ? await client.fetchUserInfo(config, tokens.access_token, claims.sub)
      : null
    req.session.profile = {
      claims: claims ?? null,
      userinfo: userinfo ?? null,
    }
    delete req.session.oidc
    res.redirect('/')
  } catch (error) {
    next(error)
  }
})

app.get('/logout', (req, res) => {
  req.session.destroy(() => res.redirect('/'))
})

app.use((error, _req, res, _next) => {
  console.error(error)
  res.status(500).send(page(`<h1>登录失败</h1><p>${escapeHtml(error.message)}</p><p><a href="/login">重试</a></p>`))
})

app.listen(3000, () => {
  console.log(`ShyID demo client: ${baseUrl}`)
  console.log(`issuer=${issuer} client_id=${clientId}`)
})
