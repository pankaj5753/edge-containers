# Shared helpers for scripts/start-local.ps1 (and similar local run scripts).

function Import-DotEnvFile {
    param([string]$Path)
    if (-not (Test-Path -LiteralPath $Path)) { return @{} }
    $vars = @{}
    Get-Content -LiteralPath $Path | ForEach-Object {
        $line = ($_ -replace "`r", '').Trim()
        if ($line -match '^\s*#' -or $line -match '^\s*$') { return }
        $i = $line.IndexOf('=')
        if ($i -le 0) { return }
        $key = $line.Substring(0, $i).Trim()
        $val = $line.Substring($i + 1).Trim().Trim('"')
        $vars[$key] = $val
    }
    return $vars
}

function Expand-DotEnvVariables {
    param([hashtable]$Vars)
    for ($pass = 0; $pass -lt 10; $pass++) {
        $changed = $false
        foreach ($k in @($Vars.Keys)) {
            $v = [string]$Vars[$k]
            $newV = $v
            foreach ($ek in @($Vars.Keys)) {
                $newV = $newV.Replace('${' + $ek + '}', [string]$Vars[$ek])
            }
            if ($newV -ne $v) {
                $Vars[$k] = $newV
                $changed = $true
            }
        }
        if (-not $changed) { break }
    }
    return $Vars
}

function Merge-DotEnvFiles {
    param([string[]]$Paths)
    $merged = @{}
    foreach ($path in $Paths) {
        if (-not (Test-Path -LiteralPath $path)) { continue }
        $chunk = Import-DotEnvFile $path
        foreach ($k in $chunk.Keys) {
            $merged[$k] = $chunk[$k]
        }
        $merged = Expand-DotEnvVariables $merged
    }
    return $merged
}

function Apply-DotEnvToProcess {
    param([hashtable]$Vars)
    foreach ($k in @($Vars.Keys)) {
        if ([string]$Vars[$k] -match '\$\{[^}]+\}') {
            throw "Unresolved env reference in ${k}=$($Vars[$k]). Fix your .env file(s)."
        }
    }
    foreach ($k in ($Vars.Keys | Sort-Object)) {
        [Environment]::SetEnvironmentVariable($k, [string]$Vars[$k], 'Process')
    }
}

function Resolve-JavaHome {
    $candidates = @(
        $env:JAVA_HOME,
        "C:\Program Files\Java\jdk-21",
        "C:\Program Files\Java\jdk-17"
    )
    foreach ($candidate in $candidates) {
        if ([string]::IsNullOrWhiteSpace($candidate)) { continue }
        $javaExe = Join-Path $candidate "bin\java.exe"
        if (Test-Path -LiteralPath $javaExe) {
            return $candidate
        }
    }
    $javaDir = "C:\Program Files\Java"
    if (Test-Path -LiteralPath $javaDir) {
        $found = Get-ChildItem -LiteralPath $javaDir -Directory -ErrorAction SilentlyContinue |
            Sort-Object Name -Descending |
            Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName "bin\java.exe") } |
            Select-Object -First 1
        if ($found) { return $found.FullName }
    }
    throw @"
JAVA_HOME not found. Install JDK 21 or set JAVA_HOME before running start-local.ps1.
  Tip: scripts\install-jdk-and-certs.ps1 (elevated PowerShell)
"@
}

function Parse-JdbcMySqlUrl {
    param([string]$JdbcUrl)
    if ($JdbcUrl -notmatch '^jdbc:mysql://([^:/]+)(?::(\d+))?/([^?;]+)') {
        throw "DB_URL is not a valid MySQL JDBC URL: $JdbcUrl"
    }
    return [PSCustomObject]@{
        Host     = $Matches[1]
        Port     = if ($Matches[2]) { [int]$Matches[2] } else { 3306 }
        Database = $Matches[3]
    }
}

function Test-IsLocalDbHost {
    param([string]$HostName)
    $normalized = $HostName.Trim().ToLowerInvariant()
    return $normalized -in @('localhost', '127.0.0.1', '::1')
}

function Find-MySqlClient {
    $candidates = @(
        (Get-Command mysql -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source),
        "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe",
        "C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe",
        "C:\Program Files\MariaDB 10.11\bin\mysql.exe",
        "C:\Program Files\MariaDB 11.4\bin\mysql.exe"
    ) | Where-Object { $_ -and (Test-Path -LiteralPath $_) }
    return $candidates | Select-Object -First 1
}

function Assert-EdgeLocalPaths {
    param(
        [string]$BasePath,
        [string]$UploadsPath
    )

    if ([string]::IsNullOrWhiteSpace($BasePath)) {
        throw "EDGE_BASE_PATH is not set. Add it to your env file or local overlay (e.g. .env.qa.local)."
    }
    if ([string]::IsNullOrWhiteSpace($UploadsPath)) {
        throw "EDGE_UPLOADS_PATH is not set. Add it to your env file or local overlay (e.g. .env.qa.local)."
    }

    if ($IsWindows -or ($env:OS -match 'Windows')) {
        foreach ($path in @($BasePath, $UploadsPath)) {
            if ($path -match '^/opt/' -or $path -match '^/var/') {
                throw @"
Edge local paths use a Linux filesystem path ($path) on Windows.
Create or update your local env overlay (e.g. .env.qa.local) with Windows paths, for example:
  EDGE_BASE_PATH=C:/edge-api
  EDGE_UPLOADS_PATH=C:/edge-api/uploads
"@
            }
            if ($path -match '^[A-Za-z]:\\') {
                # backslashes are fine; normalize not required for existence check
            }
        }
    }

    try {
        New-Item -ItemType Directory -Force -Path $UploadsPath | Out-Null
        $probe = Join-Path $UploadsPath ".write-test-$PID"
        [System.IO.File]::WriteAllText($probe, "ok")
        Remove-Item -LiteralPath $probe -Force
    }
    catch {
        throw "EDGE_UPLOADS_PATH is not writable: $UploadsPath ($($_.Exception.Message))"
    }
}

function Assert-MySqlDatabase {
    param(
        [string]$JdbcUrl,
        [string]$Username,
        [string]$Password
    )

    if ([string]::IsNullOrWhiteSpace($JdbcUrl)) {
        throw "DB_URL is not set. Configure database settings in your env file(s)."
    }
    if ([string]::IsNullOrWhiteSpace($Username)) {
        throw "DB_USERNAME is not set."
    }

    $parsed = Parse-JdbcMySqlUrl $JdbcUrl
    $target = "$($parsed.Host):$($parsed.Port)/$($parsed.Database)"
    $isLocal = Test-IsLocalDbHost $parsed.Host

    Write-Host "[start-local] validating MySQL at $target (user=$Username)..."

    $portOk = $false
    try {
        $probe = Test-NetConnection -ComputerName $parsed.Host -Port $parsed.Port -WarningAction SilentlyContinue
        $portOk = [bool]$probe.TcpTestSucceeded
    }
    catch {
        throw "Could not reach MySQL at $($parsed.Host):$($parsed.Port). Is the server running? $($_.Exception.Message)"
    }

    if (-not $portOk) {
        if ($isLocal) {
            throw @"
Local MySQL is not reachable at $($parsed.Host):$($parsed.Port).
Start MySQL/MariaDB locally and ensure your local env overlay (e.g. .env.qa.local) contains valid DB settings, for example:
  DB_URL=jdbc:mysql://localhost:3306/edgeqa?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC
  DB_USERNAME=root
  DB_PASSWORD=your-password
"@
        }
        throw "MySQL port $($parsed.Port) on $($parsed.Host) is not reachable from this machine. Check VPN/network or DB_URL."
    }

    $mysqlExe = Find-MySqlClient
    if (-not $mysqlExe) {
        if ($isLocal) {
            throw @"
MySQL is listening on $($parsed.Host):$($parsed.Port) but mysql.exe was not found.
Install MySQL/MariaDB client tools (or add mysql to PATH) so the script can verify database '$($parsed.Database)' and credentials.
"@
        }
        Write-Host "[start-local] mysql client not found; TCP reachability to $target OK (login/schema not verified)." -ForegroundColor DarkYellow
        return
    }

    $mysqlArgs = @(
        "--host=$($parsed.Host)",
        "--port=$($parsed.Port)",
        "--user=$Username",
        "--connect-timeout=5",
        "--batch",
        "--skip-column-names",
        "-e",
        "SELECT 1 FROM information_schema.schemata WHERE schema_name = '$($parsed.Database)';"
    )
    $oldPwd = $env:MYSQL_PWD
    try {
        if ($Password) { $env:MYSQL_PWD = $Password }
        $output = & $mysqlExe @mysqlArgs 2>&1
        $exitCode = $LASTEXITCODE
    }
    finally {
        if ($null -ne $oldPwd) { $env:MYSQL_PWD = $oldPwd } else { Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue }
    }

    if ($exitCode -ne 0) {
        $detail = ($output | Out-String).Trim()
        if ($detail -match 'Access denied') {
            throw "MySQL rejected DB_USERNAME/DB_PASSWORD for user '$Username' at $target. Fix credentials in your env file(s)."
        }
        throw "MySQL login failed for user '$Username' at $target. $detail"
    }
    if ($output -notmatch '1') {
        throw "MySQL database '$($parsed.Database)' does not exist on $target. Create it before starting edge-api, e.g.: CREATE DATABASE $($parsed.Database);"
    }

    Write-Host "[start-local] MySQL OK ($target as $Username)" -ForegroundColor Green
}

function Resolve-EdgeKeystore {
    param([string]$Root)
    $keystoreCandidates = @(
        (Join-Path $Root "src\main\resources\keystore.p12"),
        (Join-Path $Root "certs\keystore.p12")
    )
    $keystorePath = $keystoreCandidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
    if (-not $keystorePath) {
        throw "Keystore not found. Checked: $($keystoreCandidates -join ', ')"
    }
    return (Resolve-Path -LiteralPath $keystorePath).Path -replace '\\', '/'
}

function Stop-ListenerOnPort {
    param([int]$Port)
    $conn = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($conn) {
        Write-Host "Stopping process on port $Port (PID $($conn.OwningProcess))..."
        Stop-Process -Id $conn.OwningProcess -Force -ErrorAction SilentlyContinue
        Start-Sleep -Seconds 2
    }
}
