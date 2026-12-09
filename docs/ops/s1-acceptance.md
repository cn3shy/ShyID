# S1 验收记录

> 基线：`docs/plans/2026-12-09-shyid-implementation-plan.md` §6
> 最后更新：2026-12-09

## 环境

| 项 | 值 |
| --- | --- |
| JDK | 21.0.9（`C:\DEV\jdk\jdk21`） |
| Maven | 3.9.16（IntelliJ 内置；仓库内 `mvnw` 已生成） |
| MySQL | 8.4.13 便携实例（`C:\DEV\mysql`，端口 3306，`shyid` 库） |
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
- [ ] S1-M1-07 安全基线（Cookie / CSRF / headers / 绝对超时 / 256 位 session id）
- [ ] S1-M1-08 本地账号与邀请码
- [ ] S1-M1-09 会话管理
- [ ] S1-M1-10 Redis 限流与锁定
- [ ] S1-M1-11 审计与 requestId
- [ ] S1-M1-12 前端骨架
- [ ] S1-M1-13 登录 / 注册 / 强制改密
- [ ] S1-M1-14 账户最小页
- [ ] S1-M1-15 管理台 shell
- [ ] S1-M1-16 Compose 与镜像
- [ ] S1-M1-17 M1 测试与 CI
- [ ] S1-M1-18 M1 验收

## 已验证命令

```powershell
$env:JAVA_HOME = 'C:\DEV\jdk\jdk21'
$env:Path = 'C:\DEV\jdk\jdk21\bin;' + $env:Path
.\server-java\mvnw.cmd -f server-java\pom.xml test
```

结果：`Tests run: 4, Failures: 0, Errors: 0, Skipped: 0`。

## 备注

- 本机使用便携 MySQL，不安装 Windows 服务；启动命令与数据目录见 `README.md` 后续补充。
- `/oauth2/introspect`、`/oauth2/revoke` 已由 SAS 暴露，具体行为在 M2 验收。
- SAS 7.1.3 没有开箱 refresh token 重用检测的结论仍待 M2 实测；V3 已预留 `oauth2_refresh_token_history`。
