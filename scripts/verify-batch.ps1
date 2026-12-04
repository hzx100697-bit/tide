param(
    [Parameter(Mandatory = $true)]
    [string]$Batch
)

# 一批的验收：编译后端 → 构建前端 → 该批 FR 的冒烟
# 用法：.\scripts\verify-batch.ps1 B02

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$fail = 0

function Step($name, [scriptblock]$action) {
    Write-Host "`n=== $name ===" -ForegroundColor Cyan
    & $action
    if ($LASTEXITCODE -ne 0) {
        Write-Host "FAILED: $name" -ForegroundColor Red
        $script:fail = 1
    } else {
        Write-Host "OK: $name" -ForegroundColor Green
    }
}

Step "后端编译" {
    Push-Location "$root\backend"
    mvn -q -DskipTests package
    Pop-Location
}

Step "前端构建" {
    Push-Location "$root\frontend"
    npm run build
    Pop-Location
}

# 冒烟：按批次挑几个只读接口，验证服务活着且路由没坏
$smoke = @{
    "B01" = @("/api/v1/emotions/tree")
    "B02" = @("/api/v1/emotions/tree", "/api/v1/self-index/meta")
    "B03" = @("/api/v1/self-index/meta")
    "B04" = @("/api/v1/assessments/scales")
    "B05" = @("/api/v1/self-index/meta")
    "B06" = @("/api/v1/self-index/meta")
    "B07" = @("/api/v1/self-index/meta")
    "B08" = @("/api/v1/self-index/meta")
    "B09" = @("/api/v1/themes/presets")
    "B10" = @("/api/v1/members/plans")
    "B11" = @("/api/v1/self-index/meta")
    "B12" = @("/api/v1/self-index/meta")
}

$base = "http://localhost:8080"
$urls = $smoke[$Batch]
if (-not $urls) {
    Write-Host "`n（该批次无预置冒烟项，跳过）" -ForegroundColor Yellow
} else {
    foreach ($u in $urls) {
        Write-Host "`n--- GET $u" -ForegroundColor Cyan
        try {
            $resp = Invoke-WebRequest -Uri "$base$u" -UseBasicParsing -TimeoutSec 5
            Write-Host ("HTTP " + $resp.StatusCode) -ForegroundColor Green
        } catch {
            Write-Host ("请求失败: " + $_.Exception.Message) -ForegroundColor Red
            $fail = 1
        }
    }
}

if ($fail -ne 0) {
    Write-Host "`n验收未通过，不许开下一批。" -ForegroundColor Red
    exit 1
}
Write-Host "`n验收通过。记得更新 PROGRESS.md 并提交。" -ForegroundColor Green
