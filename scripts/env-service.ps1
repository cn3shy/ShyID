<#
.SYNOPSIS
  Portable MySQL 8 / Redis environment manager for any project.

.DESCRIPTION
  Uses the green MySQL and Redis binaries under env/ directly. It does NOT
  install Windows services, write to the registry, or modify PATH. All data,
  logs, configuration, PIDs, and SQL markers live under a configurable
  runtime directory, so deleting it removes every runtime artifact.

  The manager is config-driven (env.config.json) and can run project SQL
  initialization scripts during init.

  This file is intentionally pure ASCII and must stay UTF-8 without BOM so it
  works in both Windows PowerShell 5.1 and PowerShell 7+.

.PARAMETER Action
  Defaults to init when omitted.
  init      Initialize and start MySQL/Redis, then run SQL initialization.
  start     Start MySQL/Redis without running SQL.
  stop      Stop both services.
  restart   Stop, then start both services.
  status    Show service state, SQL progress, and portability checks.
  clean     Stop and delete the runtime directory (requires -Force or confirmation).
  logs      Show recent logs.
  sql       Run SQL initialization only (starts MySQL if needed).
  help      Show help.

.PARAMETER ConfigFile
  Path to env.config.json. If omitted, the script searches the current
  directory, the script directory, and its parent directories.

.PARAMETER ProjectRoot
  Project root used to resolve relative paths in the config. Defaults to the
  config file directory, or the current directory when no config is used.

.PARAMETER EnvHome
  Directory containing MySQL/Redis version folders. Defaults to
  <ProjectRoot>/env. Can point to a shared env directory.

.PARAMETER RuntimeDir
  Data/log/config/PID directory. Defaults to <EnvHome>/.runtime. When several
  projects share one env, give each project its own RuntimeDir.

.PARAMETER MySqlHome / RedisHome
  Explicit MySQL/Redis version directories. By default the newest version
  under EnvHome is selected.

.PARAMETER MySqlPort / RedisPort
  Ports. Defaults come from the config, then 3306/6379.

.PARAMETER MySqlRootPassword / RedisPassword
  Passwords. Priority: command line > environment variable > config file.
  MySQL env var: ENV_MANAGER_MYSQL_ROOT_PASSWORD
  Redis env var: ENV_MANAGER_REDIS_PASSWORD

.PARAMETER Database
  Default database name. Priority: command line > config > app_db.

.PARAMETER MySqlAppUser / MySqlAppPassword
  Optional application account. When configured, init creates/updates it and
  grants access to Database. Env var: ENV_MANAGER_MYSQL_APP_PASSWORD

.PARAMETER SkipSql
  Skip SQL initialization during init.

.PARAMETER ReapplySql
  Run all SQL scripts again, ignoring the applied-file marker.

.PARAMETER Force
  Force-stop processes if graceful shutdown fails; skip clean confirmation.

.EXAMPLE
  .\scripts\env-service.ps1

.EXAMPLE
  .\scripts\env-service.ps1 status

.EXAMPLE
  .\scripts\env-service.ps1 init -MySqlPort 3307 -RedisPort 6380

.EXAMPLE
  .\scripts\env-service.ps1 sql -ReapplySql

.EXAMPLE
  .\scripts\env-service.ps1 clean -Force
#>
[CmdletBinding()]
param(
    [ValidateSet('init', 'start', 'stop', 'restart', 'status', 'clean', 'logs', 'sql', 'help')]
    [string]$Action = 'init',

    [string]$ConfigFile = '',
    [string]$ProjectRoot = '',
    [string]$EnvHome = '',
    [string]$RuntimeDir = '',
    [string]$MySqlHome = '',
    [string]$RedisHome = '',

    [int]$MySqlPort = 0,
    [int]$RedisPort = 0,

    [string]$MySqlRootPassword = '',
    [string]$RedisPassword = '',
    [string]$Database = '',
    [string]$MySqlAppUser = '',
    [string]$MySqlAppPassword = '',

    [switch]$SkipSql,
    [switch]$ReapplySql,
    [switch]$Force
)

$ErrorActionPreference = 'Stop'

$ScriptRoot = if ($PSScriptRoot) { $PSScriptRoot } else { (Get-Location).Path }

# ---------------------------------------------------------------------------
# Output helpers
# ---------------------------------------------------------------------------
function Write-Step([string]$Message) { Write-Host "==> $Message" -ForegroundColor Cyan }
function Write-Ok([string]$Message)   { Write-Host "  [OK] $Message" -ForegroundColor Green }
function Write-Warn([string]$Message) { Write-Host "  [WARN] $Message" -ForegroundColor Yellow }
function Write-Err([string]$Message)  { Write-Host "  [ERR] $Message" -ForegroundColor Red }
function Fail([string]$Message)       { throw $Message }

# Catch terminating errors raised before the main try/catch (config, paths).
trap {
    Write-Host ""
    Write-Err $_.Exception.Message
    exit 1
}

function Get-IsBound([string]$Name) {
    return $PSBoundParameters.ContainsKey($Name)
}

function Write-TextNoBom([string]$Path, [string]$Text) {
    $encoding = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($Path, $Text, $encoding)
}

# ---------------------------------------------------------------------------
# Paths and configuration
# ---------------------------------------------------------------------------
function Resolve-AbsolutePath {
    param([string]$Path, [string]$Base)
    if ([string]::IsNullOrWhiteSpace($Path)) { return $Base }
    $basePath = if ([string]::IsNullOrWhiteSpace($Base)) { (Get-Location).Path } else { $Base }
    if ([System.IO.Path]::IsPathRooted($Path)) {
        $combined = $Path
    } else {
        $combined = Join-Path $basePath $Path
    }
    if ($combined -match '[*?]') { return $combined }
    return [System.IO.Path]::GetFullPath($combined)
}

function Find-ConfigPath {
    param([string]$Explicit)
    if ($Explicit) {
        $p = Resolve-AbsolutePath $Explicit (Get-Location).Path
        if (-not (Test-Path -LiteralPath $p)) { Fail "Config file not found: $p" }
        return [System.IO.Path]::GetFullPath($p)
    }

    $candidates = New-Object System.Collections.Generic.List[string]
    $candidates.Add((Join-Path (Get-Location).Path 'env.config.json'))
    $candidates.Add((Join-Path $ScriptRoot 'env.config.json'))
    $p1 = Split-Path -Parent $ScriptRoot
    if ($p1) { $candidates.Add((Join-Path $p1 'env.config.json')) }
    if ($p1) {
        $p2 = Split-Path -Parent $p1
        if ($p2) { $candidates.Add((Join-Path $p2 'env.config.json')) }
    }

    foreach ($c in $candidates) {
        if (Test-Path -LiteralPath $c) { return [System.IO.Path]::GetFullPath($c) }
    }
    return $null
}

$ConfigPath = Find-ConfigPath $ConfigFile
$Config = $null
$ConfigDir = if ($ConfigPath) { Split-Path -Parent $ConfigPath } else { (Get-Location).Path }

if ($ConfigPath) {
    try {
        $Config = Get-Content -LiteralPath $ConfigPath -Raw -Encoding UTF8 | ConvertFrom-Json
    } catch {
        Fail "Failed to parse config file: $ConfigPath`n$($_.Exception.Message)"
    }
}

function Get-CfgValue {
    param([string]$Section, [string]$Name, $Default = $null)
    if ($null -eq $Config) { return $Default }

    $container = $Config
    if ($Section) {
        $sectionProp = $container.PSObject.Properties[$Section]
        if ($null -eq $sectionProp) { return $Default }
        $container = $sectionProp.Value
    }

    $prop = $container.PSObject.Properties[$Name]
    if ($null -eq $prop) { return $Default }
    $value = $prop.Value
    if ($null -eq $value) { return $Default }
    return $value
}

if (Get-IsBound 'ProjectRoot') {
    $ProjectRoot = Resolve-AbsolutePath $ProjectRoot (Get-Location).Path
} else {
    $cfgProjectRoot = [string](Get-CfgValue '' 'projectRoot' '')
    if ($cfgProjectRoot) {
        $ProjectRoot = Resolve-AbsolutePath $cfgProjectRoot $ConfigDir
    } else {
        $ProjectRoot = $ConfigDir
    }
}
if (-not (Test-Path -LiteralPath $ProjectRoot)) { Fail "Project root does not exist: $ProjectRoot" }

if (Get-IsBound 'EnvHome') {
    $EnvHome = Resolve-AbsolutePath $EnvHome $ProjectRoot
} else {
    $cfgEnvHome = [string](Get-CfgValue '' 'envHome' '')
    if ($cfgEnvHome) {
        $EnvHome = Resolve-AbsolutePath $cfgEnvHome $ProjectRoot
    } else {
        $EnvHome = Join-Path $ProjectRoot 'env'
    }
}
if (-not (Test-Path -LiteralPath $EnvHome)) { Fail "env directory does not exist: $EnvHome" }

if (Get-IsBound 'RuntimeDir') {
    $RuntimeDir = Resolve-AbsolutePath $RuntimeDir $ProjectRoot
} else {
    $cfgRuntimeDir = [string](Get-CfgValue '' 'runtimeDir' '')
    if ($cfgRuntimeDir) {
        $RuntimeDir = Resolve-AbsolutePath $cfgRuntimeDir $ProjectRoot
    } else {
        $RuntimeDir = Join-Path $EnvHome '.runtime'
    }
}

# ---------------------------------------------------------------------------
# Versioned binary folders
# ---------------------------------------------------------------------------
function Get-VersionKey([string]$Name) {
    $m = [regex]::Match($Name, '\d+(?:\.\d+)+')
    if ($m.Success) { return [version]$m.Value }
    return [version]'0.0'
}

function Find-BinaryHome {
    param([string]$Root, [string]$RelativeExe)
    if (-not (Test-Path -LiteralPath $Root)) { return $null }
    $candidates = @(
        Get-ChildItem -LiteralPath $Root -Directory -ErrorAction SilentlyContinue |
            Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName $RelativeExe) }
    )
    if ($candidates.Count -eq 0) { return $null }
    return $candidates |
        Sort-Object { Get-VersionKey $_.Name } -Descending |
        Select-Object -First 1
}

if (Get-IsBound 'MySqlHome') {
    $MySqlHome = Resolve-AbsolutePath $MySqlHome $ProjectRoot
    if (-not (Test-Path -LiteralPath (Join-Path $MySqlHome 'bin\mysqld.exe'))) {
        Fail "MySqlHome does not contain bin\mysqld.exe: $MySqlHome"
    }
} else {
    $cfgMySqlHome = [string](Get-CfgValue 'mysql' 'home' '')
    if ($cfgMySqlHome) {
        $MySqlHome = Resolve-AbsolutePath $cfgMySqlHome $ProjectRoot
        if (-not (Test-Path -LiteralPath (Join-Path $MySqlHome 'bin\mysqld.exe'))) {
            Fail "mysql.home does not contain bin\mysqld.exe: $MySqlHome"
        }
    } else {
        $mysqlHomeObj = Find-BinaryHome -Root $EnvHome -RelativeExe 'bin\mysqld.exe'
        if (-not $mysqlHomeObj) { Fail "No mysql-*/bin/mysqld.exe found under env: $EnvHome" }
        $MySqlHome = $mysqlHomeObj.FullName
    }
}

if (Get-IsBound 'RedisHome') {
    $RedisHome = Resolve-AbsolutePath $RedisHome $ProjectRoot
    if (-not (Test-Path -LiteralPath (Join-Path $RedisHome 'redis-server.exe')) -and
        -not (Test-Path -LiteralPath (Join-Path $RedisHome 'bin\redis-server.exe'))) {
        Fail "RedisHome does not contain redis-server.exe: $RedisHome"
    }
} else {
    $cfgRedisHome = [string](Get-CfgValue 'redis' 'home' '')
    if ($cfgRedisHome) {
        $RedisHome = Resolve-AbsolutePath $cfgRedisHome $ProjectRoot
        if (-not (Test-Path -LiteralPath (Join-Path $RedisHome 'redis-server.exe')) -and
            -not (Test-Path -LiteralPath (Join-Path $RedisHome 'bin\redis-server.exe'))) {
            Fail "redis.home does not contain redis-server.exe: $RedisHome"
        }
    } else {
        $redisHomeObj = Find-BinaryHome -Root $EnvHome -RelativeExe 'redis-server.exe'
        if (-not $redisHomeObj) { $redisHomeObj = Find-BinaryHome -Root $EnvHome -RelativeExe 'bin\redis-server.exe' }
        if (-not $redisHomeObj) { Fail "No redis-*/redis-server.exe found under env: $EnvHome" }
        $RedisHome = $redisHomeObj.FullName
    }
}

$mysqld     = Join-Path $MySqlHome 'bin\mysqld.exe'
$mysql      = Join-Path $MySqlHome 'bin\mysql.exe'
$mysqladmin = Join-Path $MySqlHome 'bin\mysqladmin.exe'
foreach ($bin in @($mysqld, $mysql, $mysqladmin)) {
    if (-not (Test-Path -LiteralPath $bin)) { Fail "Missing MySQL executable: $bin" }
}

$redisServer = Join-Path $RedisHome 'redis-server.exe'
if (-not (Test-Path -LiteralPath $redisServer)) { $redisServer = Join-Path $RedisHome 'bin\redis-server.exe' }
$redisCli = Join-Path $RedisHome 'redis-cli.exe'
if (-not (Test-Path -LiteralPath $redisCli)) { $redisCli = Join-Path $RedisHome 'bin\redis-cli.exe' }
foreach ($bin in @($redisServer, $redisCli)) {
    if (-not (Test-Path -LiteralPath $bin)) { Fail "Missing Redis executable: $bin" }
}

# ---------------------------------------------------------------------------
# Runtime layout
# ---------------------------------------------------------------------------
$MySqlRuntime  = Join-Path $RuntimeDir 'mysql'
$RedisRuntime  = Join-Path $RuntimeDir 'redis'
$RunDir        = Join-Path $RuntimeDir 'run'
$LogDir        = Join-Path $RuntimeDir 'logs'
$SqlLogDir     = Join-Path $LogDir 'sql'
$TmpDir        = Join-Path $RuntimeDir 'tmp'
$StatePath     = Join-Path $RuntimeDir 'state.json'
$SqlMarkerPath = Join-Path $RuntimeDir 'sql-applied.json'
$MySqlIniPath  = Join-Path $MySqlRuntime 'my.ini'
$RedisConfPath = Join-Path $RedisRuntime 'redis.conf'

# ---------------------------------------------------------------------------
# Ports, database, passwords, SQL settings
# ---------------------------------------------------------------------------
function Assert-Port([int]$Port, [string]$Label) {
    if ($Port -lt 1 -or $Port -gt 65535) { Fail "$Label port is invalid: $Port" }
}

function Assert-Identifier([string]$Value, [string]$Label) {
    if ($Value -notmatch '^[A-Za-z0-9_]+$') {
        Fail "$Label may contain only letters, digits, and underscores: $Value"
    }
}

if (Get-IsBound 'MySqlPort') {
    $MySqlPort = [int]$MySqlPort
} else {
    $MySqlPort = [int](Get-CfgValue 'mysql' 'port' 3306)
}
if (Get-IsBound 'RedisPort') {
    $RedisPort = [int]$RedisPort
} else {
    $RedisPort = [int](Get-CfgValue 'redis' 'port' 6379)
}
Assert-Port $MySqlPort 'MySQL'
Assert-Port $RedisPort 'Redis'

if (Get-IsBound 'Database') {
    $Database = $Database
} else {
    $Database = [string](Get-CfgValue 'mysql' 'database' 'app_db')
}
if ([string]::IsNullOrWhiteSpace($Database)) { $Database = 'app_db' }
Assert-Identifier $Database 'Database'

$MySqlCharset = [string](Get-CfgValue 'mysql' 'charset' 'utf8mb4')
$MySqlCollation = [string](Get-CfgValue 'mysql' 'collation' 'utf8mb4_0900_ai_ci')
if ($MySqlCharset -notmatch '^[A-Za-z0-9_]+$') { Fail "mysql.charset is invalid: $MySqlCharset" }
if ($MySqlCollation -notmatch '^[A-Za-z0-9_]+$') { Fail "mysql.collation is invalid: $MySqlCollation" }

function Get-EnvOrDefault {
    param([string]$EnvName, $ConfigValue, [string]$Default = '')
    $envValue = [Environment]::GetEnvironmentVariable($EnvName, 'Process')
    if ($null -ne $envValue) { return $envValue }
    if ($null -ne $ConfigValue) { return [string]$ConfigValue }
    return $Default
}

if (-not (Get-IsBound 'MySqlRootPassword')) {
    $MySqlRootPassword = Get-EnvOrDefault 'ENV_MANAGER_MYSQL_ROOT_PASSWORD' (Get-CfgValue 'mysql' 'rootPassword' '') ''
}
if (-not (Get-IsBound 'RedisPassword')) {
    $RedisPassword = Get-EnvOrDefault 'ENV_MANAGER_REDIS_PASSWORD' (Get-CfgValue 'redis' 'password' '') ''
}

if (Get-IsBound 'MySqlAppUser') {
    $MySqlAppUser = $MySqlAppUser
} else {
    $MySqlAppUser = [string](Get-CfgValue 'mysql' 'appUser' '')
}
if (Get-IsBound 'MySqlAppPassword') {
    $MySqlAppPassword = $MySqlAppPassword
} else {
    $MySqlAppPassword = Get-EnvOrDefault 'ENV_MANAGER_MYSQL_APP_PASSWORD' (Get-CfgValue 'mysql' 'appPassword' '') ''
}
$MySqlAppUserHost = [string](Get-CfgValue 'mysql' 'appUserHost' '')

if ($MySqlAppUser) {
    Assert-Identifier $MySqlAppUser 'mysql.appUser'
    if ([string]::IsNullOrEmpty($MySqlAppPassword)) {
        Fail "mysql.appUser is set but mysql.appPassword is empty."
    }
    if ($MySqlAppUserHost -and $MySqlAppUserHost -notmatch '^[A-Za-z0-9_.%:-]+$') {
        Fail "mysql.appUserHost is invalid: $MySqlAppUserHost"
    }
}

$RunSqlOnInit = [bool](Get-CfgValue 'mysql' 'runSqlOnInit' $true)
$ReapplySqlOnInit = [bool](Get-CfgValue 'mysql' 'reapplySqlOnInit' $false)
$InitSqlItems = @(Get-CfgValue 'mysql' 'initSql' @()) | Where-Object { $_ -and "$_".Trim() }
$InitSqlDir = [string](Get-CfgValue 'mysql' 'initSqlDir' '')
$InitSqlDir = $InitSqlDir.Trim()

# ---------------------------------------------------------------------------
# Previous run state
# ---------------------------------------------------------------------------
$state = $null
if (Test-Path -LiteralPath $StatePath) {
    try { $state = Get-Content -LiteralPath $StatePath -Raw -Encoding UTF8 | ConvertFrom-Json } catch { $state = $null }
}

$statePortActions = @('stop', 'status', 'restart', 'clean', 'logs')
if ($statePortActions -contains $Action -and $state) {
    if (-not (Get-IsBound 'MySqlPort') -and $state.PSObject.Properties.Name -contains 'mysqlPort') {
        $MySqlPort = [int]$state.mysqlPort
    }
    if (-not (Get-IsBound 'RedisPort') -and $state.PSObject.Properties.Name -contains 'redisPort') {
        $RedisPort = [int]$state.redisPort
    }
    if (-not (Get-IsBound 'Database') -and $state.PSObject.Properties.Name -contains 'database') {
        $Database = [string]$state.database
    }
}
Assert-Port $MySqlPort 'MySQL'
Assert-Port $RedisPort 'Redis'
Assert-Identifier $Database 'Database'

# ---------------------------------------------------------------------------
# Common helpers
# ---------------------------------------------------------------------------
function Ensure-RuntimeLayout {
    $dirs = @(
        $RuntimeDir, $MySqlRuntime, $RedisRuntime, $RunDir, $LogDir, $SqlLogDir, $TmpDir,
        (Join-Path $MySqlRuntime 'data'),
        (Join-Path $MySqlRuntime 'files'),
        (Join-Path $RedisRuntime 'data')
    )
    foreach ($d in $dirs) {
        New-Item -ItemType Directory -Force -Path $d | Out-Null
    }
}

function Save-State {
    $payload = [ordered]@{
        mysqlPort  = $MySqlPort
        redisPort  = $RedisPort
        database   = $Database
        envHome    = $EnvHome
        runtimeDir = $RuntimeDir
        configFile = $ConfigPath
        mysqlHome  = $MySqlHome
        redisHome  = $RedisHome
        updatedAt  = (Get-Date).ToString('yyyy-MM-ddTHH:mm:ssK')
    }
    Write-TextNoBom $StatePath ($payload | ConvertTo-Json)
}

function ConvertTo-ForwardSlash([string]$Path) {
    return ($Path -replace '\\', '/')
}

function ConvertTo-CygwinPath([string]$Path) {
    $p = $Path -replace '\\', '/'
    if ($p -match '^([A-Za-z]):/(.*)$') {
        return "/cygdrive/$($matches[1].ToLower())/$($matches[2])"
    }
    return $p
}

function Quote-ProcessArg([string]$Arg) {
    if ($Arg -match '[\s"]') {
        return '"' + ($Arg -replace '"', '\"') + '"'
    }
    return $Arg
}

function Test-TcpPort {
    param([int]$Port, [int]$TimeoutMs = 400)
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $task = $client.ConnectAsync('127.0.0.1', $Port)
        if (-not $task.Wait($TimeoutMs)) { return $false }
        return $client.Connected
    } catch {
        return $false
    } finally {
        $client.Dispose()
    }
}

function Wait-ForPort {
    param([int]$Port, [int]$Seconds = 30)
    $deadline = (Get-Date).AddSeconds($Seconds)
    while ((Get-Date) -lt $deadline) {
        if (Test-TcpPort -Port $Port -TimeoutMs 500) { return $true }
        Start-Sleep -Milliseconds 300
    }
    return $false
}

function Get-PortOwner {
    param([int]$Port)
    $conn = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue |
        Select-Object -First 1
    if (-not $conn) { return $null }
    $ownerPid = [int]$conn.OwningProcess
    $proc = Get-Process -Id $ownerPid -ErrorAction SilentlyContinue
    $path = $null
    try { $path = $proc.Path } catch { $path = $null }
    return [pscustomobject]@{
        ProcessId = $ownerPid
        Name      = if ($proc) { $proc.ProcessName } else { '(unknown)' }
        Path      = $path
    }
}

function Test-OwnedByEnv($Owner) {
    return ($Owner -and $Owner.Path -and
        $Owner.Path.StartsWith($EnvHome, [System.StringComparison]::OrdinalIgnoreCase))
}

function Test-ProcessOwnedByEnv([int]$ProcessId) {
    $proc = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
    if (-not $proc) { return $false }
    $path = $null
    try { $path = $proc.Path } catch { $path = $null }
    return ($path -and $path.StartsWith($EnvHome, [System.StringComparison]::OrdinalIgnoreCase))
}

function Test-UnderAnyRoot([string]$Path, [string[]]$Roots) {
    foreach ($root in $Roots) {
        if ($root -and $Path.StartsWith($root, [System.StringComparison]::OrdinalIgnoreCase)) { return $true }
    }
    return $false
}

function Get-PidFromFile([string]$Name) {
    $file = Join-Path $RunDir "$Name.pid"
    if (-not (Test-Path -LiteralPath $file)) { return $null }
    $text = (Get-Content -LiteralPath $file -Raw -ErrorAction SilentlyContinue)
    if ($null -eq $text) { return $null }
    $text = $text.Trim()
    if ($text -match '^\d+$') {
        $proc = Get-Process -Id ([int]$text) -ErrorAction SilentlyContinue
        if ($proc) { return [int]$text }
    }
    return $null
}

function Set-PidFile([string]$Name, [int]$ProcessId) {
    Set-Content -LiteralPath (Join-Path $RunDir "$Name.pid") -Value $ProcessId -Encoding ascii
}

function Remove-PidFile([string]$Name) {
    Remove-Item -LiteralPath (Join-Path $RunDir "$Name.pid") -Force -ErrorAction SilentlyContinue
}

function Get-LogTail {
    param([string]$Path, [int]$Lines = 40)
    if (Test-Path -LiteralPath $Path) {
        $content = Get-Content -LiteralPath $Path -Tail $Lines -ErrorAction SilentlyContinue
        if ($content) { return ($content -join "`n") }
    }
    return '(no log)'
}

# ---------------------------------------------------------------------------
# MySQL
# ---------------------------------------------------------------------------
function Write-MySqlConfig {
    $base  = ConvertTo-ForwardSlash $MySqlHome
    $data  = ConvertTo-ForwardSlash (Join-Path $MySqlRuntime 'data')
    $log   = ConvertTo-ForwardSlash (Join-Path $LogDir 'mysql-error.log')
    $pidf  = ConvertTo-ForwardSlash (Join-Path $RunDir 'mysqld.pid')
    $tmp   = ConvertTo-ForwardSlash $TmpDir
    $files = ConvertTo-ForwardSlash (Join-Path $MySqlRuntime 'files')

    $ini = @"
# Generated by env-service.ps1 -- do not edit, it is rewritten on start.
[mysqld]
basedir="$base"
datadir="$data"
port=$MySqlPort
bind-address=127.0.0.1
mysqlx=OFF
character-set-server=$MySqlCharset
collation-server=$MySqlCollation
default-time-zone='+08:00'
log-error="$log"
pid-file="$pidf"
tmpdir="$tmp"
secure-file-priv="$files"
skip-log-bin
event-scheduler=OFF
max_connections=200
max_allowed_packet=64M
innodb_buffer_pool_size=256M
innodb_flush_log_at_trx_commit=2
log_timestamps=SYSTEM
"@
    Write-TextNoBom $MySqlIniPath $ini
}

function Ensure-MySqlInitialized {
    $dataDir   = Join-Path $MySqlRuntime 'data'
    $systemDir = Join-Path $dataDir 'mysql'
    if (Test-Path -LiteralPath $systemDir) { return }

    $items = @(Get-ChildItem -LiteralPath $dataDir -Force -ErrorAction SilentlyContinue)
    if ($items.Count -gt 0) {
        Fail "MySQL data directory is not empty but is not initialized: $dataDir`nRun clean -Force and try again."
    }

    Write-MySqlConfig
    Write-Step "Initializing MySQL data directory (about 10-30 seconds)..."
    $out = Join-Path $LogDir 'mysql-init-stdout.log'
    $err = Join-Path $LogDir 'mysql-init-stderr.log'
    $defaultsArg = Quote-ProcessArg "--defaults-file=$MySqlIniPath"

    $p = Start-Process -FilePath $mysqld `
        -ArgumentList @($defaultsArg, '--initialize-insecure', '--console') `
        -WorkingDirectory $MySqlHome `
        -WindowStyle Hidden `
        -RedirectStandardOutput $out `
        -RedirectStandardError $err `
        -Wait -PassThru

    if ($p.ExitCode -ne 0) {
        Fail "MySQL initialization failed (exit $($p.ExitCode)).`n$(Get-LogTail $err)`n$(Get-LogTail (Join-Path $LogDir 'mysql-error.log'))"
    }
    if (-not (Test-Path -LiteralPath $systemDir)) {
        Fail "MySQL system tables were not created: $systemDir"
    }
    Write-Ok "MySQL data directory initialized"
}

function Invoke-MySqlClient {
    param([string]$Password, [string]$Sql)
    $args = @(
        '--no-defaults', '--protocol=TCP', '--connect-timeout=5',
        '-h', '127.0.0.1', '-P', "$MySqlPort", '-u', 'root'
    )
    if ($Password) { $args += "--password=$Password" }
    if ($Sql) { $args += @('-e', $Sql) }

    $oldHist = $env:MYSQL_HISTFILE
    $oldEap = $ErrorActionPreference
    $env:MYSQL_HISTFILE = 'NUL'
    # PowerShell 5.1 treats native stderr as terminating when EAP=Stop and 2>&1
    # is used. Temporarily continue so MySQL warnings do not abort the script.
    $ErrorActionPreference = 'Continue'
    try {
        $output = & $mysql @args 2>&1
        $exitCode = $LASTEXITCODE
        return [pscustomobject]@{ ExitCode = $exitCode; Output = ($output -join "`n") }
    } finally {
        $ErrorActionPreference = $oldEap
        if ($null -eq $oldHist) {
            Remove-Item Env:MYSQL_HISTFILE -ErrorAction SilentlyContinue
        } else {
            $env:MYSQL_HISTFILE = $oldHist
        }
    }
}

function Invoke-MySqlAdmin {
    param([string]$Password, [string]$Command)
    $args = @(
        '--no-defaults', '--protocol=TCP', '--connect-timeout=5',
        '-h', '127.0.0.1', '-P', "$MySqlPort", '-u', 'root'
    )
    if ($Password) { $args += "--password=$Password" }
    $args += $Command

    $oldHist = $env:MYSQL_HISTFILE
    $oldEap = $ErrorActionPreference
    $env:MYSQL_HISTFILE = 'NUL'
    $ErrorActionPreference = 'Continue'
    try {
        $output = & $mysqladmin @args 2>&1
        $exitCode = $LASTEXITCODE
        return [pscustomobject]@{ ExitCode = $exitCode; Output = ($output -join "`n") }
    } finally {
        $ErrorActionPreference = $oldEap
        if ($null -eq $oldHist) {
            Remove-Item Env:MYSQL_HISTFILE -ErrorAction SilentlyContinue
        } else {
            $env:MYSQL_HISTFILE = $oldHist
        }
    }
}

function Test-MySqlLogin([string]$Password) {
    $r = Invoke-MySqlClient -Password $Password -Sql 'SELECT 1;'
    return ($r.ExitCode -eq 0)
}

function Wait-MySqlLogin([int]$Seconds = 20) {
    $deadline = (Get-Date).AddSeconds($Seconds)
    while ((Get-Date) -lt $deadline) {
        if (Test-MySqlLogin $MySqlRootPassword) { return $true }
        if (Test-MySqlLogin '') { return $true }
        Start-Sleep -Milliseconds 500
    }
    return $false
}

function Escape-SqlString([string]$Value) {
    return $Value.Replace('\', '\\').Replace("'", "''")
}

function Initialize-Database {
    $effectivePassword = $null

    if (Test-MySqlLogin $MySqlRootPassword) {
        $effectivePassword = $MySqlRootPassword
    } elseif (Test-MySqlLogin '') {
        if ($MySqlRootPassword) {
            $escaped = Escape-SqlString $MySqlRootPassword
            $alterSql = "ALTER USER 'root'@'localhost' IDENTIFIED BY '$escaped';"
            $r = Invoke-MySqlClient -Password '' -Sql $alterSql
            if ($r.ExitCode -ne 0) {
                Fail "Failed to set MySQL root password: $($r.Output)"
            }
            if (-not (Test-MySqlLogin $MySqlRootPassword)) {
                Fail "MySQL root password was set but login verification failed."
            }
            $effectivePassword = $MySqlRootPassword
        } else {
            $effectivePassword = ''
        }
    } else {
        Fail "Cannot log in to MySQL as root. Pass the existing password with -MySqlRootPassword or ENV_MANAGER_MYSQL_ROOT_PASSWORD, or run clean -Force."
    }

    $dbLiteral = $Database.Replace('`', '``')
    $sql = 'CREATE DATABASE IF NOT EXISTS `{0}` DEFAULT CHARACTER SET {1} COLLATE {2};' -f $dbLiteral, $MySqlCharset, $MySqlCollation

    if ($MySqlAppUser) {
        $userSql = Escape-SqlString $MySqlAppUser
        $passSql = Escape-SqlString $MySqlAppPassword
        $hosts = if ($MySqlAppUserHost) { @($MySqlAppUserHost) } else { @('localhost', '127.0.0.1') }
        foreach ($hostName in $hosts) {
            $hostSql = Escape-SqlString $hostName
            $sql += " CREATE USER IF NOT EXISTS '$userSql'@'$hostSql' IDENTIFIED BY '$passSql';"
            $sql += " ALTER USER '$userSql'@'$hostSql' IDENTIFIED BY '$passSql';"
            $sql += " GRANT ALL PRIVILEGES ON ``$dbLiteral``.* TO '$userSql'@'$hostSql';"
        }
        $sql += ' FLUSH PRIVILEGES;'
    }

    $r = Invoke-MySqlClient -Password $effectivePassword -Sql $sql
    if ($r.ExitCode -ne 0) {
        Fail "Failed to initialize database/account: $($r.Output)"
    }
    Write-Ok "Database is ready: $Database"
    if ($MySqlAppUser) { Write-Ok "Application account is ready: $MySqlAppUser" }
}

function Start-MySqlServer {
    $recorded = Get-PidFromFile 'mysql'
    if ($recorded) {
        if (Test-ProcessOwnedByEnv $recorded) {
            if ($state -and $state.PSObject.Properties.Name -contains 'mysqlPort' -and [int]$state.mysqlPort -ne $MySqlPort) {
                Fail "MySQL is already running on port $($state.mysqlPort); run stop before switching to $MySqlPort."
            }
            Write-Ok "MySQL is already running (PID $recorded)"
            Initialize-Database
            return
        }
        Remove-PidFile 'mysql'
    }

    $owner = Get-PortOwner -Port $MySqlPort
    if ($owner) {
        if (Test-OwnedByEnv $owner) {
            Set-PidFile 'mysql' $owner.ProcessId
            Write-Ok "Detected env MySQL already running (PID $($owner.ProcessId))"
            Initialize-Database
            return
        }
        Fail "Port $MySqlPort is in use by $($owner.Name) (PID $($owner.ProcessId)). Use -MySqlPort to choose another port."
    }

    Ensure-MySqlInitialized
    Write-MySqlConfig

    Write-Step "Starting MySQL on port $MySqlPort ..."
    $stdout = Join-Path $LogDir 'mysqld-stdout.log'
    $stderr = Join-Path $LogDir 'mysqld-stderr.log'
    $defaultsArg = Quote-ProcessArg "--defaults-file=$MySqlIniPath"

    $proc = Start-Process -FilePath $mysqld `
        -ArgumentList $defaultsArg `
        -WorkingDirectory $MySqlHome `
        -WindowStyle Hidden `
        -RedirectStandardOutput $stdout `
        -RedirectStandardError $stderr `
        -PassThru
    Set-PidFile 'mysql' $proc.Id

    if (-not (Wait-ForPort -Port $MySqlPort -Seconds 45)) {
        $tail = Get-LogTail (Join-Path $LogDir 'mysql-error.log')
        $tail2 = Get-LogTail $stderr
        Fail "MySQL start timed out.`n$tail`n$tail2"
    }

    if (-not (Wait-MySqlLogin -Seconds 20)) {
        Fail "MySQL is listening on port $MySqlPort but root login failed. Check the password configuration or log: $(Join-Path $LogDir 'mysql-error.log')"
    }

    Initialize-Database

    $listening = Get-PortOwner -Port $MySqlPort
    if ($listening -and (Test-OwnedByEnv $listening)) {
        Set-PidFile 'mysql' $listening.ProcessId
        Write-Ok "MySQL started: 127.0.0.1:$MySqlPort (PID $($listening.ProcessId))"
    } else {
        Write-Ok "MySQL started: 127.0.0.1:$MySqlPort"
    }
}

function Stop-MySqlServer {
    $recorded = Get-PidFromFile 'mysql'
    $owner = Get-PortOwner -Port $MySqlPort

    if (-not $recorded -and -not $owner) {
        Remove-PidFile 'mysql'
        Write-Ok "MySQL is not running"
        return
    }

    if ($recorded -and -not (Test-ProcessOwnedByEnv $recorded)) {
        Remove-PidFile 'mysql'
        $recorded = $null
    }
    if (-not $recorded -and $owner -and -not (Test-OwnedByEnv $owner)) {
        Fail "The process on port $MySqlPort is not env MySQL ($($owner.Name), PID $($owner.ProcessId)); refusing to stop it."
    }

    Write-Step "Stopping MySQL ..."
    $r = Invoke-MySqlAdmin -Password $MySqlRootPassword -Command 'shutdown'
    if ($r.ExitCode -ne 0) {
        Write-Warn "mysqladmin shutdown failed: $($r.Output.Trim())"
        if (-not $Force) {
            Fail "Could not stop MySQL gracefully. Check the password or add -Force."
        }
        $target = if ($owner) { $owner.ProcessId } elseif ($recorded) { $recorded } else { $null }
        if ($target) { Stop-Process -Id $target -Force -ErrorAction SilentlyContinue }
    }

    $deadline = (Get-Date).AddSeconds(20)
    while ((Get-Date) -lt $deadline) {
        if (-not (Test-TcpPort -Port $MySqlPort -TimeoutMs 300)) { break }
        Start-Sleep -Milliseconds 300
    }
    Remove-PidFile 'mysql'
    if (Test-TcpPort -Port $MySqlPort -TimeoutMs 300) {
        Fail "MySQL port $MySqlPort is still listening after stop."
    }
    Write-Ok "MySQL stopped"
}

# ---------------------------------------------------------------------------
# Redis
# ---------------------------------------------------------------------------
function Write-RedisConfig {
    $data = ConvertTo-ForwardSlash (Join-Path $RedisRuntime 'data')
    $log  = ConvertTo-ForwardSlash (Join-Path $LogDir 'redis.log')
    $pidf = ConvertTo-ForwardSlash (Join-Path $RunDir 'redis.pid')

    $passwordLine = ''
    if ($RedisPassword) {
        $escapedPwd = $RedisPassword.Replace('\', '\\').Replace('"', '\"')
        $passwordLine = "requirepass `"$escapedPwd`""
    }

    $conf = @"
# Generated by env-service.ps1 -- do not edit, it is rewritten on start.
bind 127.0.0.1
protected-mode yes
port $RedisPort
daemonize no
supervised no
pidfile "$pidf"
loglevel notice
logfile "$log"
databases 16
always-show-logo no
save ""
appendonly no
dir "$data"
dbfilename dump.rdb
$passwordLine
"@
    Write-TextNoBom $RedisConfPath $conf
}

function Get-RedisEffectivePassword {
    if ($RedisPassword) { return $RedisPassword }
    if (Test-Path -LiteralPath $RedisConfPath) {
        $line = Get-Content -LiteralPath $RedisConfPath -ErrorAction SilentlyContinue |
            Where-Object { $_ -match '^\s*requirepass\s+' } |
            Select-Object -First 1
        if ($line) {
            $value = ($line -replace '^\s*requirepass\s+', '').Trim()
            if ($value.Length -ge 2 -and $value.StartsWith('"') -and $value.EndsWith('"')) {
                $value = $value.Substring(1, $value.Length - 2)
            }
            return $value
        }
    }
    return ''
}

function Invoke-RedisCli {
    param([string[]]$Arguments, [string]$Password)
    $args = @('-h', '127.0.0.1', '-p', "$RedisPort")
    if ($Password) { $args += @('-a', $Password, '--no-auth-warning') }
    $args += $Arguments

    $oldHist = $env:REDISCLI_HISTFILE
    $oldRc   = $env:REDISCLI_RCFILE
    $oldEap  = $ErrorActionPreference
    $env:REDISCLI_HISTFILE = 'NUL'
    $env:REDISCLI_RCFILE = 'NUL'
    $ErrorActionPreference = 'Continue'
    try {
        $output = & $redisCli @args 2>&1
        $exitCode = $LASTEXITCODE
        return [pscustomobject]@{ ExitCode = $exitCode; Output = ($output -join "`n") }
    } finally {
        $ErrorActionPreference = $oldEap
        if ($null -eq $oldHist) { Remove-Item Env:REDISCLI_HISTFILE -ErrorAction SilentlyContinue } else { $env:REDISCLI_HISTFILE = $oldHist }
        if ($null -eq $oldRc) { Remove-Item Env:REDISCLI_RCFILE -ErrorAction SilentlyContinue } else { $env:REDISCLI_RCFILE = $oldRc }
    }
}

function Start-RedisServer {
    $recorded = Get-PidFromFile 'redis'
    if ($recorded) {
        if (Test-ProcessOwnedByEnv $recorded) {
            if ($state -and $state.PSObject.Properties.Name -contains 'redisPort' -and [int]$state.redisPort -ne $RedisPort) {
                Fail "Redis is already running on port $($state.redisPort); run stop before switching to $RedisPort."
            }
            Write-Ok "Redis is already running (PID $recorded)"
            return
        }
        Remove-PidFile 'redis'
    }

    $owner = Get-PortOwner -Port $RedisPort
    if ($owner) {
        if (Test-OwnedByEnv $owner) {
            Set-PidFile 'redis' $owner.ProcessId
            Write-Ok "Detected env Redis already running (PID $($owner.ProcessId))"
            return
        }
        Fail "Port $RedisPort is in use by $($owner.Name) (PID $($owner.ProcessId)). Use -RedisPort to choose another port."
    }

    Write-RedisConfig
    Write-Step "Starting Redis on port $RedisPort ..."
    $stdout = Join-Path $LogDir 'redis-stdout.log'
    $stderr = Join-Path $LogDir 'redis-stderr.log'
    $confArg = Quote-ProcessArg (ConvertTo-CygwinPath $RedisConfPath)

    $proc = Start-Process -FilePath $redisServer `
        -ArgumentList $confArg `
        -WorkingDirectory $RedisHome `
        -WindowStyle Hidden `
        -RedirectStandardOutput $stdout `
        -RedirectStandardError $stderr `
        -PassThru
    Set-PidFile 'redis' $proc.Id

    if (-not (Wait-ForPort -Port $RedisPort -Seconds 20)) {
        $tail = Get-LogTail (Join-Path $LogDir 'redis.log')
        $tail2 = Get-LogTail $stderr
        Fail "Redis start timed out.`n$tail`n$tail2"
    }

    $pwd = Get-RedisEffectivePassword
    $deadline = (Get-Date).AddSeconds(15)
    while ((Get-Date) -lt $deadline) {
        $r = Invoke-RedisCli -Arguments @('ping') -Password $pwd
        if ($r.ExitCode -eq 0 -and $r.Output -match 'PONG') {
            $listening = Get-PortOwner -Port $RedisPort
            if ($listening -and (Test-OwnedByEnv $listening)) {
                Set-PidFile 'redis' $listening.ProcessId
                Write-Ok "Redis started: 127.0.0.1:$RedisPort (PID $($listening.ProcessId))"
            } else {
                Write-Ok "Redis started: 127.0.0.1:$RedisPort"
            }
            return
        }
        Start-Sleep -Milliseconds 400
    }
    Fail "Redis is listening on port $RedisPort but PING did not return PONG: $($r.Output)"
}

function Stop-RedisServer {
    $recorded = Get-PidFromFile 'redis'
    $owner = Get-PortOwner -Port $RedisPort

    if (-not $recorded -and -not $owner) {
        Remove-PidFile 'redis'
        Write-Ok "Redis is not running"
        return
    }

    if ($recorded -and -not (Test-ProcessOwnedByEnv $recorded)) {
        Remove-PidFile 'redis'
        $recorded = $null
    }
    if (-not $recorded -and $owner -and -not (Test-OwnedByEnv $owner)) {
        Fail "The process on port $RedisPort is not env Redis ($($owner.Name), PID $($owner.ProcessId)); refusing to stop it."
    }

    Write-Step "Stopping Redis ..."
    $pwd = Get-RedisEffectivePassword
    $r = Invoke-RedisCli -Arguments @('shutdown', 'nosave') -Password $pwd

    $deadline = (Get-Date).AddSeconds(15)
    while ((Get-Date) -lt $deadline) {
        if (-not (Test-TcpPort -Port $RedisPort -TimeoutMs 300)) { break }
        Start-Sleep -Milliseconds 300
    }

    if (Test-TcpPort -Port $RedisPort -TimeoutMs 300) {
        Write-Warn "Redis did not respond to shutdown: $($r.Output.Trim())"
        if (-not $Force) {
            Fail "Could not stop Redis gracefully. Check the password or add -Force."
        }
        $target = if ($owner) { $owner.ProcessId } elseif ($recorded) { $recorded } else { $null }
        if ($target) { Stop-Process -Id $target -Force -ErrorAction SilentlyContinue }
        Start-Sleep -Milliseconds 500
    }

    Remove-PidFile 'redis'
    if (Test-TcpPort -Port $RedisPort -TimeoutMs 300) {
        Fail "Redis port $RedisPort is still listening after stop."
    }
    Write-Ok "Redis stopped"
}

# ---------------------------------------------------------------------------
# SQL initialization
# ---------------------------------------------------------------------------
function Get-SqlFiles {
    $result = New-Object System.Collections.Generic.List[string]
    $seen = @{}

    function Add-SqlFile([string]$PathValue) {
        $full = [System.IO.Path]::GetFullPath($PathValue)
        if (-not $seen.ContainsKey($full)) {
            $seen[$full] = $true
            $result.Add($full)
        }
    }

    foreach ($item in $InitSqlItems) {
        $itemText = [string]$item
        $resolved = Resolve-AbsolutePath $itemText $ProjectRoot

        if ($resolved -match '[*?]') {
            $matches = @(Get-ChildItem -Path $resolved -File -ErrorAction SilentlyContinue | Sort-Object FullName)
            if ($matches.Count -eq 0) { Fail "mysql.initSql matched no files: $itemText" }
            foreach ($m in $matches) {
                if ($m.Extension -ieq '.sql') { Add-SqlFile $m.FullName }
            }
        } elseif (Test-Path -LiteralPath $resolved -PathType Container) {
            $matches = @(Get-ChildItem -LiteralPath $resolved -Filter *.sql -File | Sort-Object Name)
            foreach ($m in $matches) { Add-SqlFile $m.FullName }
        } elseif (Test-Path -LiteralPath $resolved -PathType Leaf) {
            Add-SqlFile $resolved
        } else {
            Fail "mysql.initSql file does not exist: $resolved"
        }
    }

    if ($InitSqlDir) {
        $dir = Resolve-AbsolutePath $InitSqlDir $ProjectRoot
        if (Test-Path -LiteralPath $dir -PathType Container) {
            $matches = @(Get-ChildItem -LiteralPath $dir -Filter *.sql -File | Sort-Object Name)
            foreach ($m in $matches) { Add-SqlFile $m.FullName }
        } else {
            Write-Warn "mysql.initSqlDir does not exist, skipped: $dir"
        }
    }

    return $result
}

function Test-FileHasBom([string]$Path) {
    $fs = [System.IO.File]::OpenRead($Path)
    try {
        $b1 = $fs.ReadByte()
        $b2 = $fs.ReadByte()
        $b3 = $fs.ReadByte()
        return ($b1 -eq 0xEF -and $b2 -eq 0xBB -and $b3 -eq 0xBF)
    } finally {
        $fs.Dispose()
    }
}

function Invoke-SqlFile([string]$Path) {
    if (Test-FileHasBom $Path) {
        Fail "SQL file has a UTF-8 BOM; save it as UTF-8 without BOM: $Path"
    }

    $name = [System.IO.Path]::GetFileNameWithoutExtension($Path)
    $safe = $name -replace '[^A-Za-z0-9_.-]', '_'
    $hash = (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.Substring(0, 8)
    $out = Join-Path $SqlLogDir "sql-$safe-$hash.out.log"
    $err = Join-Path $SqlLogDir "sql-$safe-$hash.err.log"

    Write-Step "Running SQL: $Path"
    $args = @(
        '--no-defaults', '--protocol=TCP', '--connect-timeout=10',
        '-h', '127.0.0.1', '-P', "$MySqlPort", '-u', 'root'
    )
    if ($MySqlRootPassword) { $args += "--password=$MySqlRootPassword" }
    $args += @('--default-character-set=utf8mb4', '-D', $Database)

    $processArgs = @()
    foreach ($arg in $args) { $processArgs += Quote-ProcessArg $arg }

    $p = Start-Process -FilePath $mysql `
        -ArgumentList $processArgs `
        -WorkingDirectory $ProjectRoot `
        -RedirectStandardInput $Path `
        -RedirectStandardOutput $out `
        -RedirectStandardError $err `
        -Wait -PassThru

    if ($p.ExitCode -ne 0) {
        Fail "SQL failed (exit $($p.ExitCode)): $Path`n$(Get-LogTail $err)`n$(Get-LogTail $out)"
    }
    Write-Ok "SQL completed: $([System.IO.Path]::GetFileName($Path))"
}

function Load-SqlMarker {
    $marker = @{}
    if (Test-Path -LiteralPath $SqlMarkerPath) {
        try {
            $obj = Get-Content -LiteralPath $SqlMarkerPath -Raw -Encoding UTF8 | ConvertFrom-Json
            if ($obj.PSObject.Properties.Name -contains 'database' -and [string]$obj.database -ne $Database) {
                Write-Warn "SQL marker belongs to database $($obj.database), current database is $Database; rerunning."
                return $marker
            }
            if ($obj.PSObject.Properties.Name -contains 'files') {
                foreach ($p in $obj.files.PSObject.Properties) {
                    $marker[$p.Name] = [string]$p.Value
                }
            }
        } catch {
            Write-Warn "Could not parse SQL marker, rerunning: $($_.Exception.Message)"
        }
    }
    return $marker
}

function Save-SqlMarker($Marker) {
    $payload = @{ database = $Database; files = $Marker }
    Write-TextNoBom $SqlMarkerPath ($payload | ConvertTo-Json -Depth 4)
}

function Invoke-PendingSql {
    $files = @(Get-SqlFiles)
    if ($files.Count -eq 0) {
        Write-Ok "No SQL initialization files configured"
        return
    }

    $marker = Load-SqlMarker
    $ran = 0
    $skipped = 0

    foreach ($file in $files) {
        $hash = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash
        if (-not $Reapply -and $marker.ContainsKey($file) -and [string]$marker[$file] -eq $hash) {
            Write-Host "  [SKIP] $([System.IO.Path]::GetFileName($file))" -ForegroundColor DarkGray
            $skipped++
            continue
        }
        Invoke-SqlFile $file
        $marker[$file] = $hash
        Save-SqlMarker $marker
        $ran++
    }

    Write-Ok "SQL initialization complete: $ran run, $skipped skipped"
}

$Reapply = $ReapplySql -or ($Action -eq 'init' -and $ReapplySqlOnInit)

# ---------------------------------------------------------------------------
# Combined actions
# ---------------------------------------------------------------------------
function Start-All {
    Ensure-RuntimeLayout
    Save-State
    Start-MySqlServer
    Start-RedisServer
}

function Stop-All {
    $errors = @()
    try { Stop-RedisServer } catch { $errors += "Redis: $($_.Exception.Message)" }
    try { Stop-MySqlServer } catch { $errors += "MySQL: $($_.Exception.Message)" }
    if ($errors.Count -gt 0) { throw ($errors -join "`n") }
}

# ---------------------------------------------------------------------------
# Status and portability checks
# ---------------------------------------------------------------------------
function Show-Status {
    Write-Host ""
    Write-Host "Portable MySQL / Redis environment status" -ForegroundColor White
    Write-Host ("  config:     {0}" -f $(if ($ConfigPath) { $ConfigPath } else { '(no config file, using defaults)' }))
    Write-Host ("  project:    {0}" -f $ProjectRoot)
    Write-Host ("  env:        {0}" -f $EnvHome)
    Write-Host ("  runtime:    {0}" -f $RuntimeDir)
    Write-Host ("  mysqlHome:  {0}" -f $MySqlHome)
    Write-Host ("  redisHome:  {0}" -f $RedisHome)
    Write-Host ""

    $mysqlPid = Get-PidFromFile 'mysql'
    if ($mysqlPid -and -not (Test-ProcessOwnedByEnv $mysqlPid)) {
        Remove-PidFile 'mysql'
        $mysqlPid = $null
    }
    $mysqlPortOpen = Test-TcpPort -Port $MySqlPort -TimeoutMs 300
    $mysqlOwner = Get-PortOwner -Port $MySqlPort
    if (-not $mysqlPid -and $mysqlPortOpen -and $mysqlOwner -and (Test-OwnedByEnv $mysqlOwner)) {
        $mysqlPid = $mysqlOwner.ProcessId
        if (Test-Path -LiteralPath $RunDir) { Set-PidFile 'mysql' $mysqlPid }
    }
    $mysqlState = if ($mysqlPid -and $mysqlPortOpen) { 'running' }
                  elseif ($mysqlPortOpen -and $mysqlOwner -and -not (Test-OwnedByEnv $mysqlOwner)) { 'port used by another process' }
                  elseif ($mysqlPortOpen) { 'running (no PID file)' }
                  elseif (-not (Test-Path -LiteralPath (Join-Path $MySqlRuntime 'data'))) { 'not initialized' }
                  else { 'stopped' }

    $redisPid = Get-PidFromFile 'redis'
    if ($redisPid -and -not (Test-ProcessOwnedByEnv $redisPid)) {
        Remove-PidFile 'redis'
        $redisPid = $null
    }
    $redisPortOpen = Test-TcpPort -Port $RedisPort -TimeoutMs 300
    $redisOwner = Get-PortOwner -Port $RedisPort
    if (-not $redisPid -and $redisPortOpen -and $redisOwner -and (Test-OwnedByEnv $redisOwner)) {
        $redisPid = $redisOwner.ProcessId
        if (Test-Path -LiteralPath $RunDir) { Set-PidFile 'redis' $redisPid }
    }
    $redisState = if ($redisPid -and $redisPortOpen) { 'running' }
                  elseif ($redisPortOpen -and $redisOwner -and -not (Test-OwnedByEnv $redisOwner)) { 'port used by another process' }
                  elseif ($redisPortOpen) { 'running (no PID file)' }
                  elseif (-not (Test-Path -LiteralPath (Join-Path $RedisRuntime 'data'))) { 'not initialized' }
                  else { 'stopped' }

    $rows = @(
        [pscustomobject]@{
            Component = 'MySQL'
            State     = $mysqlState
            PID       = if ($mysqlPid) { $mysqlPid } else { '-' }
            Port      = $MySqlPort
            DataDir   = (Join-Path $MySqlRuntime 'data')
        },
        [pscustomobject]@{
            Component = 'Redis'
            State     = $redisState
            PID       = if ($redisPid) { $redisPid } else { '-' }
            Port      = $RedisPort
            DataDir   = (Join-Path $RedisRuntime 'data')
        }
    )
    $rows | Format-Table -AutoSize

    $sqlFiles = @()
    $sqlNote = $null
    try { $sqlFiles = @(Get-SqlFiles) } catch { $sqlNote = $_.Exception.Message }
    $marker = Load-SqlMarker
    $pending = 0
    foreach ($file in $sqlFiles) {
        $h = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash
        if (-not $marker.ContainsKey($file) -or [string]$marker[$file] -ne $h) { $pending++ }
    }

    Write-Host "Connection info:" -ForegroundColor White
    Write-Host ("  JDBC : jdbc:mysql://127.0.0.1:{0}/{1}?serverTimezone=Asia/Shanghai&characterEncoding=utf8" -f $MySqlPort, $Database)
    Write-Host ("  MySQL: root, password {0}" -f $(if ($MySqlRootPassword) { '(configured)' } else { '(empty)' }))
    if ($MySqlAppUser) {
        Write-Host ("  MySQL app account: {0} (password configured, database {1})" -f $MySqlAppUser, $Database)
    }
    Write-Host ("  Redis: 127.0.0.1:{0}, password {1}" -f $RedisPort, $(if (Get-RedisEffectivePassword) { '(configured)' } else { '(empty)' }))
    if ($sqlNote) {
        Write-Host ("  SQL  : config error - {0}" -f $sqlNote) -ForegroundColor Yellow
    } elseif ($sqlFiles.Count -eq 0) {
        Write-Host "  SQL  : no initialization scripts configured"
    } else {
        Write-Host ("  SQL  : {0} pending / {1} configured" -f $pending, $sqlFiles.Count)
    }
    Write-Host ""

    Write-Host "Logs:" -ForegroundColor White
    Write-Host ("  {0}" -f (Join-Path $LogDir 'mysql-error.log'))
    Write-Host ("  {0}" -f (Join-Path $LogDir 'redis.log'))
    Write-Host ("  {0}" -f $SqlLogDir)
    Write-Host ""

    Write-Step "Portability check (system residue)"
    $issues = @()
    $auditRoots = @($EnvHome, $RuntimeDir) | Where-Object { $_ } | ForEach-Object {
        try { [System.IO.Path]::GetFullPath($_) } catch { $_ }
    }

    try {
        $services = @(Get-CimInstance Win32_Service -ErrorAction Stop |
            Where-Object { $_.PathName -and (Test-UnderAnyRoot $_.PathName $auditRoots) })
        foreach ($s in $services) { $issues += "Windows service: $($s.Name) -> $($s.PathName)" }
    } catch {
        Write-Warn "Could not query Windows services ($($_.Exception.Message)); skipped."
    }

    $pathValues = @(
        [Environment]::GetEnvironmentVariable('Path', 'Machine'),
        [Environment]::GetEnvironmentVariable('Path', 'User'),
        $env:PATH
    ) -join ';'
    foreach ($entry in ($pathValues -split ';')) {
        if ($entry -and (Test-UnderAnyRoot $entry.Trim() $auditRoots)) {
            $issues += "PATH entry: $($entry.Trim())"
        }
    }

    foreach ($key in @(
        'HKCU:\Software\Microsoft\Windows\CurrentVersion\Run',
        'HKLM:\Software\Microsoft\Windows\CurrentVersion\Run'
    )) {
        if (Test-Path $key) {
            try {
                $props = Get-ItemProperty -Path $key -ErrorAction Stop
                foreach ($p in $props.PSObject.Properties) {
                    if ($p.Name -notlike 'PS*' -and "$($p.Value)" -and (Test-UnderAnyRoot "$($p.Value)" $auditRoots)) {
                        $issues += "Registry startup: $key\$($p.Name)"
                    }
                }
            } catch { }
        }
    }

    if ($issues.Count -eq 0) {
        Write-Ok "No Windows services, registry startup entries, or PATH residue found."
        Write-Ok "All runtime files are under runtimeDir; delete it to remove them completely."
    } else {
        foreach ($i in $issues) { Write-Warn $i }
    }
    Write-Host ""
}

function Show-Logs {
    $files = @(
        (Join-Path $LogDir 'mysql-error.log'),
        (Join-Path $LogDir 'redis.log')
    )
    if (Test-Path -LiteralPath $SqlLogDir) {
        $sqlLogs = @(Get-ChildItem -LiteralPath $SqlLogDir -Filter *.log -File |
            Sort-Object LastWriteTime -Descending | Select-Object -First 5 -ExpandProperty FullName)
        $files += $sqlLogs
    }
    foreach ($f in $files) {
        if (Test-Path -LiteralPath $f) {
            Write-Host "===== $f =====" -ForegroundColor DarkCyan
            Get-Content -LiteralPath $f -Tail 40 -ErrorAction SilentlyContinue
            Write-Host ""
        }
    }
}

function Clear-Runtime {
    if (-not (Test-Path -LiteralPath $RuntimeDir)) {
        Write-Ok "Runtime directory does not exist: $RuntimeDir"
        return
    }

    try { Stop-All } catch { Write-Warn $_.Exception.Message }

    if (-not $Force) {
        Write-Host ""
        Write-Warn "This will delete the runtime directory (data, logs, config, PIDs, SQL markers): $RuntimeDir"
        $answer = Read-Host "Type YES to continue"
        if ($answer -ne 'YES') {
            Write-Warn "Cancelled."
            return
        }
    }

    # Process exit and file handle release can take a moment; wait and retry.
    $deadline = (Get-Date).AddSeconds(10)
    while ((Get-Date) -lt $deadline) {
        $envProcs = @(Get-CimInstance Win32_Process -ErrorAction SilentlyContinue |
            Where-Object { $_.ExecutablePath -and $_.ExecutablePath.StartsWith($EnvHome, [System.StringComparison]::OrdinalIgnoreCase) })
        if ($envProcs.Count -eq 0) { break }
        Start-Sleep -Milliseconds 300
    }

    $removed = $false
    $lastError = $null
    for ($i = 0; $i -lt 10; $i++) {
        try {
            Remove-Item -LiteralPath $RuntimeDir -Recurse -Force -ErrorAction Stop
            $removed = $true
            break
        } catch {
            $lastError = $_.Exception.Message
            Start-Sleep -Milliseconds 500
        }
    }

    if (-not $removed) {
        Fail "Could not delete the runtime directory (a process may still hold a file): $RuntimeDir`n$lastError"
    }
    Write-Ok "Deleted runtime directory: $RuntimeDir"
    Write-Ok "env now contains only the original binaries; delete the whole env directory to remove everything."
}

function Show-Help {
    Write-Host @'
Portable MySQL 8 / Redis manager

Usage (Windows PowerShell 5.1 / PowerShell 7):
  .\scripts\env-service.ps1 [Action] [options]

  Action defaults to init when omitted.

Actions:
  init      Initialize and start, then run SQL initialization (idempotent).
  start     Start without running SQL.
  stop      Stop both services.
  restart   Stop, then start both services.
  status    Show state, SQL progress, and system residue checks.
  clean     Stop and delete runtimeDir (requires -Force or confirmation).
  logs      Show recent logs.
  sql       Run SQL initialization only (starts MySQL if needed).
  help      Show this help.

Common options:
  -ConfigFile <path>            env.config.json path
  -ProjectRoot <path>           project root for relative paths
  -EnvHome <path>               MySQL/Redis binary root (default <ProjectRoot>/env)
  -RuntimeDir <path>            runtime data/log root (default <EnvHome>/.runtime)
  -MySqlHome <path>             MySQL version directory
  -RedisHome <path>             Redis version directory
  -MySqlPort <port>             MySQL port
  -RedisPort <port>             Redis port
  -MySqlRootPassword <pwd>      MySQL root password
  -RedisPassword <pwd>          Redis password
  -Database <name>              database name
  -MySqlAppUser <name>          optional application account
  -MySqlAppPassword <pwd>       application account password
  -SkipSql                      skip SQL during init
  -ReapplySql                   rerun all SQL scripts
  -Force                        force stop / skip clean confirmation

env.config.json example:
{
  "projectRoot": ".",
  "envHome": "env",
  "runtimeDir": "env/.runtime",
  "mysql": {
    "port": 3306,
    "rootPassword": "",
    "database": "app_db",
    "appUser": "",
    "appPassword": "",
    "appUserHost": "",
    "charset": "utf8mb4",
    "collation": "utf8mb4_0900_ai_ci",
    "initSql": [],
    "initSqlDir": "db/init",
    "runSqlOnInit": true,
    "reapplySqlOnInit": false
  },
  "redis": {
    "port": 6379,
    "password": ""
  }
}

Path rules:
  - Relative paths in the config are resolved against ProjectRoot.
  - EnvHome may point to a shared env directory. When several projects share
    one env, give each project its own RuntimeDir.
  - The script searches the current directory, script directory, and parent
    directories for env.config.json.
  - This project uses scripts/env.config.json and scripts/env.

SQL initialization:
  - init runs SQL after MySQL starts and the database/account is ready.
  - mysql.initSql accepts files, wildcards, or directories.
  - mysql.initSqlDir accepts a directory; *.sql files run in name order.
  - Files already applied with unchanged content are skipped.
  - Use -ReapplySql to force all files to run again.
  - SQL files must be UTF-8 without BOM.
  - SQL logs: <RuntimeDir>/logs/sql/

Password priority:
  command line > environment variable > config file
  MySQL root: ENV_MANAGER_MYSQL_ROOT_PASSWORD
  Redis:      ENV_MANAGER_REDIS_PASSWORD
  MySQL app:  ENV_MANAGER_MYSQL_APP_PASSWORD

Examples:
  .\scripts\env-service.ps1
  .\scripts\env-service.ps1 status
  .\scripts\env-service.ps1 init -MySqlPort 3307 -RedisPort 6380
  .\scripts\env-service.ps1 sql -ReapplySql
  .\scripts\env-service.ps1 clean -Force

Notes:
  1. No Windows service, registry startup entry, or PATH change is created.
  2. MySQL/Redis bind to 127.0.0.1 only; do not expose them publicly.
  3. This script is pure ASCII, UTF-8 without BOM, for PowerShell 5.1 and 7.
'@ -ForegroundColor Gray
}

# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------
try {
    switch ($Action) {
        'help'   { Show-Help }
        'status' { Show-Status }
        'logs'   { Show-Logs }
        'clean'  { Clear-Runtime }
        'stop'   { Stop-All; Show-Status }
        'init' {
            Ensure-RuntimeLayout
            Save-State
            Start-MySqlServer
            Start-RedisServer
            if ($RunSqlOnInit -and -not $SkipSql) { Invoke-PendingSql }
            Show-Status
        }
        'start' {
            Ensure-RuntimeLayout
            Save-State
            Start-MySqlServer
            Start-RedisServer
            Show-Status
        }
        'restart' {
            Stop-All
            Ensure-RuntimeLayout
            Save-State
            Start-MySqlServer
            Start-RedisServer
            Show-Status
        }
        'sql' {
            Ensure-RuntimeLayout
            Save-State
            Start-MySqlServer
            Invoke-PendingSql
            Show-Status
        }
    }
} catch {
    Write-Host ""
    Write-Err $_.Exception.Message
    exit 1
}
