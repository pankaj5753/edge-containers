# Start edge-api locally.
#
# Loads a base env file (default .env.qa), then optional local overrides (.env.qa.local).
# Put machine-specific settings in the local file: Windows paths, local MySQL, purge dry-run, etc.
#
# Usage (from repo root, in PowerShell):
#   .\scripts\start-local.ps1
#   .\scripts\start-local.ps1 -LoadOnly
#   .\scripts\start-local.ps1 -EnvFile .env.dev -LocalEnvFile .env.dev.local
#   .\scripts\start-local.ps1 -SkipPackage
#
# Example .env.qa.local (gitignored):
#   EDGE_BASE_PATH=C:/edge-api
#   EDGE_UPLOADS_PATH=C:/edge-api/uploads
#   DB_URL=jdbc:mysql://localhost:3306/edgeqa?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC
#   DB_USERNAME=root
#   DB_PASSWORD=secret
#   FILE_UPLOAD_CLOUD_TRANSFER_ENABLED=false
#   FILE_UPLOAD_PURGE_DRY_RUN=true

[CmdletBinding()]
param(
    [switch]$SkipPackage,
    [switch]$LoadOnly,
    [switch]$SkipDbCheck,
    [switch]$SkipLocalEnv,
    [string]$EnvFile = ".env.qa",
    [string]$LocalEnvFile = ".env.qa.local"
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root
. "$PSScriptRoot\edge-local-env.ps1"

Write-Host "[start-local] repo=$Root"

function Show-FailureAndExit {
    param([string]$Message)
    Write-Host ""
    Write-Host "ERROR: $Message" -ForegroundColor Red
    Write-Host "Run from repo root:  cd $Root  then  .\scripts\start-local.ps1" -ForegroundColor Yellow
    if ($Host.Name -eq "ConsoleHost") {
        Read-Host "Press Enter to close"
    }
    exit 1
}

try {
    $basePath = Join-Path $Root $EnvFile
    if (-not (Test-Path -LiteralPath $basePath)) {
        throw "Base env file not found: $basePath"
    }

    $envPaths = @($basePath)
    $localPath = Join-Path $Root $LocalEnvFile
    if (-not $SkipLocalEnv -and (Test-Path -LiteralPath $localPath)) {
        $envPaths += $localPath
        Write-Host "[start-local] loading $EnvFile + $LocalEnvFile"
    }
    else {
        Write-Host "[start-local] loading $EnvFile (no local overlay)"
    }

    $vars = Merge-DotEnvFiles $envPaths
    Apply-DotEnvToProcess $vars

    Assert-EdgeLocalPaths -BasePath $env:EDGE_BASE_PATH -UploadsPath $env:EDGE_UPLOADS_PATH

    Write-Host "Loaded $($vars.Count) env variable(s)."
    Write-Host "  SPRING_PROFILES_ACTIVE=$env:SPRING_PROFILES_ACTIVE"
    Write-Host "  EDGE_BASE_PATH=$env:EDGE_BASE_PATH"
    Write-Host "  EDGE_UPLOADS_PATH=$env:EDGE_UPLOADS_PATH"
    Write-Host "  OKTA_DOMAIN=$env:OKTA_DOMAIN"
    Write-Host "  DB_URL=$env:DB_URL"
    Write-Host "  DB_USERNAME=$env:DB_USERNAME"
    Write-Host "  FILE_UPLOAD_CLOUD_TRANSFER_ENABLED=$env:FILE_UPLOAD_CLOUD_TRANSFER_ENABLED"
    Write-Host "  FILE_UPLOAD_PURGE_DRY_RUN=$env:FILE_UPLOAD_PURGE_DRY_RUN"

    if ($LoadOnly) {
        Write-Host "LoadOnly: env vars set for this PowerShell session. App not started."
        return
    }

    if (-not $SkipDbCheck) {
        Assert-MySqlDatabase -JdbcUrl $env:DB_URL -Username $env:DB_USERNAME -Password $env:DB_PASSWORD
    }

    $env:JAVA_HOME = Resolve-JavaHome
    $env:Path = "$env:JAVA_HOME\bin;$env:Path"
    Write-Host "[start-local] JAVA_HOME=$env:JAVA_HOME"

    $keystore = Resolve-EdgeKeystore $Root
    Stop-ListenerOnPort -Port 443

    if (-not $SkipPackage) {
        Write-Host "Building (first run can take several minutes)..."
        & "$Root\mvnw.cmd" package -DskipTests
        if ($LASTEXITCODE -ne 0) {
            throw "Maven package failed with exit code $LASTEXITCODE"
        }
    }

    Write-Host "Starting edge-api on https://localhost:443 ..."
    & "$Root\mvnw.cmd" spring-boot:run "-Dspring-boot.run.jvmArguments=-Dserver.ssl.key-store=file:$keystore"
    if ($LASTEXITCODE -ne 0) {
        throw "spring-boot:run failed with exit code $LASTEXITCODE"
    }
}
catch {
    Show-FailureAndExit $_.Exception.Message
}
