param(
    [string]$DbPassword = $env:DB_PASSWORD
)

# 后端启动（正确姿势：打包后单 JVM 跑，不要 nohup mvn spring-boot:run）
# 用法：.\scripts\start-backend.ps1 -DbPassword hzx051002

$root = Split-Path -Parent $PSScriptRoot

if (-not $DbPassword) {
    Write-Host "缺少 DB_PASSWORD：用 -DbPassword 传，或先设置环境变量。" -ForegroundColor Red
    exit 1
}

Push-Location "$root\backend"
mvn -q -DskipTests package
if ($LASTEXITCODE -ne 0) { Pop-Location; exit 1 }

$env:DB_PASSWORD = $DbPassword
$env:CACHE_STORE = "memory"
$jar = Get-ChildItem target\*.jar | Where-Object { $_.Name -notmatch 'sources|javadoc' } | Select-Object -First 1

Write-Host "启动 $($jar.Name) ..." -ForegroundColor Cyan
java -jar $jar.FullName
Pop-Location
