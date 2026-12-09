# 便携式 MySQL 8 + Redis 环境管理

本目录是一个**不安装 Windows 服务、不写注册表、不改 PATH** 的便携式 MySQL 8 / Redis 管理器。
它直接使用 `scripts/env/` 下的绿色版二进制，所有数据、日志、配置、PID 都放在
`scripts/env/.runtime/`，删除该目录即可完全清除。

适用于任意项目：复制整个 `scripts/` 目录，修改 `env.config.json` 即可复用。

## 目录结构

```text
scripts/
├── env-service.ps1         # 单文件入口（纯 ASCII，UTF-8 无 BOM）
├── env.config.json         # 本项目配置
├── env/                    # MySQL / Redis 绿色版二进制
│   ├── mysql-8.4.11/
│   ├── redis-8.12.0/
│   └── .runtime/           # 首次运行后生成，可整体删除
└── README.md
```

## 快速开始

在项目根目录的 PowerShell 中直接执行：

```powershell
.\scripts\env-service.ps1
```

**不传参数时默认执行 `init`**：初始化 MySQL 数据目录、启动 MySQL/Redis、创建数据库，
并执行 `env.config.json` 中配置的 SQL 初始化脚本。

如果执行策略限制脚本运行，使用（不会修改系统执行策略）：

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\env-service.ps1
```

执行其它动作：

```powershell
# 查看状态
.\scripts\env-service.ps1 status

# 启动（不执行 SQL）
.\scripts\env-service.ps1 start

# 停止
.\scripts\env-service.ps1 stop

# 只执行 SQL 初始化脚本
.\scripts\env-service.ps1 sql

# 强制重跑所有 SQL
.\scripts\env-service.ps1 sql -ReapplySql

# 清空运行时数据（保留二进制）
.\scripts\env-service.ps1 clean -Force
```

在 cmd 中使用：

```cmd
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\env-service.ps1 status
```

## 默认连接

| 组件 | 地址 | 账号/密码 |
|---|---|---|
| MySQL | `127.0.0.1:3306` | `root` / 以 `scripts/env.config.json` 为准 |
| Redis | `127.0.0.1:6379` | 以 `scripts/env.config.json` 为准 |
| 数据库 | `shyid` | 自动创建 |

JDBC：

```text
jdbc:mysql://127.0.0.1:3306/shyid?connectionTimeZone=UTC&characterEncoding=utf8
```

## 配置文件

`scripts/env.config.json`：

```json
{
  "projectRoot": "..",
  "envHome": "scripts/env",
  "runtimeDir": "scripts/env/.runtime",
  "mysql": {
    "port": 3306,
    "rootPassword": "你的MySQL密码",
    "database": "shyid",
    "appUser": "shyid",
    "appPassword": "你的应用账号密码",
    "appUserHost": "",
    "charset": "utf8mb4",
    "collation": "utf8mb4_0900_ai_ci",
    "initSql": ["init.sql"],
    "initSqlDir": "",
    "runSqlOnInit": true,
    "reapplySqlOnInit": false
  },
  "redis": {
    "port": 6379,
    "password": "你的Redis密码"
  }
}
```

当前配置使用 `initSql: ["init.sql"]`，它会执行项目根目录的
`D:\Project\ShyID\init.sql`。如果 SQL 放在 `db/init` 下，请改成
`"initSql": ["db/init/xxx.sql"]`，或使用 `"initSqlDir": "db/init"`。

路径规则：

- `projectRoot`：项目根目录。本配置在 `scripts/` 下，所以用 `..` 指回项目根目录。
- `envHome`：MySQL/Redis 二进制目录，相对 `projectRoot` 解析；当前为 `scripts/env`。
- `runtimeDir`：数据/日志/PID/SQL 记录目录，默认 `scripts/env/.runtime`。
- `mysql.initSqlDir` / `mysql.initSql`：SQL 初始化脚本，相对 `projectRoot` 解析。

## 预置密码

优先级：**命令行参数 > 环境变量 > 配置文件**。

配置文件：

```json
{
  "mysql": {
    "rootPassword": "你的MySQL密码",
    "appUser": "asset_app",
    "appPassword": "你的应用账号密码"
  },
  "redis": {
    "password": "你的Redis密码"
  }
}
```

环境变量（适合不把密码写进文件）：

```text
ENV_MANAGER_MYSQL_ROOT_PASSWORD
ENV_MANAGER_REDIS_PASSWORD
ENV_MANAGER_MYSQL_APP_PASSWORD
```

命令行参数：

```powershell
.\scripts\env-service.ps1 init -MySqlRootPassword "..." -RedisPassword "..."
```

如果配置了 `mysql.appUser`，`init` 会自动创建/更新该账号，并授权到 `database`。
`appUserHost` 留空时同时创建 `localhost` 和 `127.0.0.1` 两个主机账号。

## SQL 初始化

`init` 会在 MySQL 启动、数据库/应用账号创建完成后执行 SQL。

方式一：使用 `initSqlDir` 指定目录，工具按文件名排序执行其中的 `*.sql`：

```text
db/init/001_schema.sql
db/init/002_data.sql
```

```json
"initSql": [],
"initSqlDir": "db/init"
```

方式二：使用 `initSql` 显式指定文件、通配符或目录：

```json
"initSql": [
  "db/init/001_schema.sql",
  "db/migrations/*.sql"
]
```

当前 `scripts/env.config.json` 使用 `initSql: ["init.sql"]`，因此 `init` 会执行
项目根目录的 `D:\Project\ShyID\init.sql`。请先创建该文件，或改成上面的方式。

规则：

- SQL 文件必须是 **UTF-8 无 BOM**。
- 已成功执行且内容未变化的文件会记录在 `scripts/env/.runtime/sql-applied.json`，
  后续 `init` 自动跳过。
- 修改了 SQL 文件内容会自动重跑；也可以 `-ReapplySql` 强制重跑。
- SQL 执行失败会停止并打印日志路径：`scripts/env/.runtime/logs/sql/`。
- 建议使用幂等写法：`CREATE TABLE IF NOT EXISTS`、`INSERT IGNORE` 等。

## 多项目复用

复制整个 `scripts/` 目录到另一个项目，然后修改 `scripts/env.config.json`：

- `projectRoot`：指向新项目根目录。
- `envHome`：指向 MySQL/Redis 二进制目录。
- `runtimeDir`：建议每个项目独立，避免数据混用。
- `initSql` / `initSqlDir`：指向新项目的 SQL 初始化文件或目录。

多个项目共用一份二进制时，可以只复制脚本和配置，把 `envHome` 指向共享的
`env` 目录，并给每个项目设置不同的 `runtimeDir`。

## 无残留说明

- 不注册 Windows 服务。
- 不写注册表自启动。
- 不修改系统/用户 PATH。
- MySQL/Redis 只监听 `127.0.0.1`。
- 所有运行时文件在 `runtimeDir`；`clean` 会停止进程并删除该目录。
- 完全清除：先 `clean -Force`，再删除整个 `scripts/env/` 目录。

执行 `status` 会检查 Windows 服务、注册表自启动和 PATH 是否有残留。

## 兼容性

- Windows PowerShell 5.1 与 PowerShell 7 均可。
- 只有一个入口文件 `env-service.ps1`，内容为纯 ASCII、UTF-8 无 BOM；
  因此 CLI 提示为英文。
- 本目录生成的所有文本文件均使用 **UTF-8 无 BOM**。

## 常见问题

**端口被占用？**

修改 `env.config.json` 的 `mysql.port` / `redis.port`，或临时传入：

```powershell
.\scripts\env-service.ps1 init -MySqlPort 3307 -RedisPort 6380
```

**忘记 MySQL root 密码？**

密码与已初始化的数据目录绑定。可以执行 `clean -Force` 后重新 `init`，或在配置中
使用旧密码并通过 `-MySqlRootPassword` 传入。

**想换数据目录？**

修改 `runtimeDir`，或传入 `-RuntimeDir D:\some\path`。

**执行策略限制？**

直接执行被策略拦截时，使用：

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\env-service.ps1 ...
```

该方式只对本次进程生效，不会修改系统执行策略。
