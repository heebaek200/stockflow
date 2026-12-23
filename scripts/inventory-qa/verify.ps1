#Requires -Version 7.4
[CmdletBinding()]
param([string]$BrowserPath)

$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$gradle = if ($IsWindows) { Join-Path $repo 'gradlew.bat' } else { Join-Path $repo 'gradlew' }
$npm = if ($IsWindows) { 'npm.cmd' } else { 'npm' }
$containers = @()
$tempDir = $null
$mysqlPassword = [System.Security.Cryptography.RandomNumberGenerator]::GetHexString(40)
$previousMysqlPassword = $env:MYSQL_PASSWORD
$previousQaPassword = $env:INVENTORY_QA_MYSQL_PASSWORD

function Invoke-Checked {
    param([string]$Command, [Parameter(ValueFromRemainingArguments)][string[]]$Arguments)
    & $Command @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Command failed (exit $LASTEXITCODE)" }
}

function Get-ContainerPort([string]$Container, [string]$Port) {
    $binding = docker port $Container "$Port/tcp"
    if ($LASTEXITCODE -ne 0 -or $binding -notmatch '^127\.0\.0\.1:(\d+)$') {
        throw "Expected one loopback binding for container port $Port"
    }
    return $Matches[1]
}

if (-not $BrowserPath) {
    $browserNames = @('msedge', 'google-chrome', 'chromium', 'chromium-browser')
    $BrowserPath = Get-Command $browserNames -CommandType Application -ErrorAction SilentlyContinue |
        Select-Object -First 1 -ExpandProperty Source
    if (-not $BrowserPath -and $IsWindows) {
        $BrowserPath = @(
            "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe"
            "$env:ProgramFiles\Google\Chrome\Application\chrome.exe"
        ) | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
    }
    if (-not $BrowserPath -and $IsMacOS) {
        $BrowserPath = @(
            '/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge'
            '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'
        ) | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
    }
}
if (-not $BrowserPath -or -not (Test-Path -LiteralPath $BrowserPath -PathType Leaf)) {
    throw 'Pass the path to an installed Edge, Chrome or Chromium executable with -BrowserPath.'
}
$BrowserPath = (Resolve-Path -LiteralPath $BrowserPath).Path

Push-Location $repo
try {
    Invoke-Checked $gradle 'bootJar' '--no-daemon'
    $jar = @(Get-ChildItem -LiteralPath 'build/libs' -Filter 'stockflow-*.jar' -File |
        Where-Object Name -NotLike '*-plain.jar')
    if ($jar.Count -ne 1) { throw 'Expected one StockFlow boot JAR in build/libs.' }

    Push-Location 'frontend'
    try {
        if (-not (Test-Path -LiteralPath 'node_modules/vite/package.json')) {
            Invoke-Checked $npm 'ci'
        }
        Invoke-Checked $npm 'run' 'build'
    } finally {
        Pop-Location
    }

    $tempDir = [System.IO.Directory]::CreateTempSubdirectory('stockflow-inventory-qa-').FullName
    $rsa = [System.Security.Cryptography.RSA]::Create(2048)
    try {
        $request = [System.Security.Cryptography.X509Certificates.CertificateRequest]::new(
            'CN=localhost', $rsa, [System.Security.Cryptography.HashAlgorithmName]::SHA256,
            [System.Security.Cryptography.RSASignaturePadding]::Pkcs1)
        $certificate = $request.CreateSelfSigned([DateTimeOffset]::UtcNow.AddMinutes(-1), [DateTimeOffset]::UtcNow.AddDays(1))
        try {
            $pfx = $certificate.Export([System.Security.Cryptography.X509Certificates.X509ContentType]::Pfx)
            [System.IO.File]::WriteAllBytes((Join-Path $tempDir 'localhost.pfx'), $pfx)
        } finally {
            $certificate.Dispose()
        }
    } finally {
        $rsa.Dispose()
    }

    $env:MYSQL_PASSWORD = $mysqlPassword
    $env:INVENTORY_QA_MYSQL_PASSWORD = $mysqlPassword
    $mysql = Invoke-Checked 'docker' 'run' '--rm' '--detach' '--publish' '127.0.0.1::3306' `
        '--tmpfs' '/var/lib/mysql' '--env' 'MYSQL_RANDOM_ROOT_PASSWORD=yes' '--env' 'MYSQL_USER=inventory_qa' `
        '--env' 'MYSQL_PASSWORD' '--env' 'MYSQL_DATABASE=stockflow_qa' 'mysql:8.4' '--skip-log-bin'
    $containers += $mysql
    $redis = Invoke-Checked 'docker' 'run' '--rm' '--detach' '--publish' '127.0.0.1::6379' 'redis:7.4-alpine'
    $containers += $redis
    $mailpit = Invoke-Checked 'docker' 'run' '--rm' '--detach' '--publish' '127.0.0.1::1025' `
        '--publish' '127.0.0.1::8025' 'axllent/mailpit:v1.27'
    $containers += $mailpit

    $ready = $false
    for ($attempt = 0; $attempt -lt 90; $attempt++) {
        docker exec $mysql sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" mysql --protocol=TCP -h 127.0.0.1 -u "$MYSQL_USER" "$MYSQL_DATABASE" -Nse "SELECT 1"' 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) { $ready = $true; break }
        Start-Sleep -Seconds 1
    }
    if (-not $ready) { throw 'Isolated MySQL startup timed out.' }

    $mysqlPort = Get-ContainerPort $mysql '3306'
    $redisPort = Get-ContainerPort $redis '6379'
    $smtpPort = Get-ContainerPort $mailpit '1025'
    $mailpitPort = Get-ContainerPort $mailpit '8025'
    Invoke-Checked 'node' (Join-Path $PSScriptRoot 'browser-qa.cjs') $jar[0].FullName `
        (Join-Path $repo 'frontend/dist') $tempDir $BrowserPath $mysql $mysqlPort $redisPort $smtpPort $mailpitPort
} finally {
    foreach ($container in $containers) {
        if ($container -match '^[a-f0-9]{64}$') {
            docker stop $container | Out-Null
            if ($LASTEXITCODE -ne 0) { Write-Warning "Could not stop QA container $container" }
        }
    }
    $env:MYSQL_PASSWORD = $previousMysqlPassword
    $env:INVENTORY_QA_MYSQL_PASSWORD = $previousQaPassword
    if ($tempDir) {
        $resolved = (Resolve-Path -LiteralPath $tempDir).Path
        $parent = (Resolve-Path -LiteralPath ([System.IO.Path]::GetTempPath())).Path
        if ((Split-Path -Parent $resolved) -eq $parent.TrimEnd([System.IO.Path]::DirectorySeparatorChar) -and
            (Split-Path -Leaf $resolved) -like 'stockflow-inventory-qa-*') {
            for ($attempt = 1; $attempt -le 10; $attempt++) {
                try {
                    Remove-Item -LiteralPath $resolved -Recurse -Force -ErrorAction Stop
                    break
                } catch {
                    if ($attempt -eq 10) { throw }
                    # Chromium can release profile file handles shortly after Browser.close.
                    Start-Sleep -Milliseconds 300
                }
            }
        }
    }
    Pop-Location
}
