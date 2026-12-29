#Requires -Version 7.4
<#
.SYNOPSIS
전용 임시 MySQL과 Redis에서 최초 적재, 시연 초기화, 재적재와 인증·추천을 검사한다.
.DESCRIPTION
프로세스 전용 환경 변수를 설정하므로 pwsh -NoProfile -File로 실행한다.
#>
$ErrorActionPreference = 'Stop'
$mysqlId = $null
$redisId = $null
$env:MYSQL_PASSWORD = [System.Security.Cryptography.RandomNumberGenerator]::GetHexString(40)
$env:SEED_TEST_MYSQL_PASSWORD = $env:MYSQL_PASSWORD
$env:JWT_SIGNING_KEY_BASE64 = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:EMAIL_VERIFICATION_KEY_BASE64 = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:APP_ORIGIN = 'https://stockflow.example.test'
Push-Location (Join-Path $PSScriptRoot '../..')
try {
    $mysqlId = docker run --rm --detach --publish 127.0.0.1::3306 --tmpfs /var/lib/mysql --env MYSQL_RANDOM_ROOT_PASSWORD=yes --env MYSQL_USER=sf88 --env MYSQL_PASSWORD --env MYSQL_DATABASE=stockflow_seed_88 mysql:8.4 --skip-log-bin
    if ($LASTEXITCODE -ne 0 -or $mysqlId -notmatch '^[a-f0-9]{64}$') { throw 'MySQL startup failed' }
    $redisId = docker run --rm --detach --publish 127.0.0.1::6379 redis:7.4-alpine
    if ($LASTEXITCODE -ne 0 -or $redisId -notmatch '^[a-f0-9]{64}$') { throw 'Redis startup failed' }
    $env:SEED_TEST_MYSQL_PORT = (docker port $mysqlId 3306/tcp).Split(':')[-1]
    $env:SEED_TEST_REDIS_PORT = (docker port $redisId 6379/tcp).Split(':')[-1]
    if ($env:SEED_TEST_MYSQL_PORT -notmatch '^[0-9]+$' -or $env:SEED_TEST_REDIS_PORT -notmatch '^[0-9]+$') { throw 'No temporary test ports' }
    for ($i = 0; $i -lt 90; $i++) {
        docker exec $mysqlId sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" mysql --protocol=TCP -h 127.0.0.1 --user=sf88 stockflow_seed_88 -Nse "SELECT 1"' 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) { break }
        Start-Sleep -Seconds 1
    }
    if ($i -eq 90) { throw 'MySQL startup timeout' }
    # 포트가 잘못 전달되더라도 이번 실행에서 만든 컨테이너에서만 초기화를 허용한다.
    $env:SEED_TEST_SERVER_UUID = docker exec $mysqlId sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" mysql --user=sf88 stockflow_seed_88 -Nse "SELECT @@GLOBAL.server_uuid"'
    $server = docker exec $redisId redis-cli --raw INFO server
    $env:SEED_TEST_REDIS_RUN_ID = ($server | Where-Object { $_ -match '^run_id:' }) -replace '^run_id:', ''
    if ($env:SEED_TEST_SERVER_UUID -notmatch '^[0-9a-f-]{36}$' -or $env:SEED_TEST_REDIS_RUN_ID -notmatch '^[0-9a-f]{40}$') {
        throw 'Missing temporary MySQL or Redis identity'
    }
    if ((docker exec $redisId redis-cli -n 1 SET stockflow:login:other-db keep) -ne 'OK') {
        throw 'Failed to prepare Redis DB 1'
    }
    $wrapper = if ($IsWindows) { './gradlew.bat' } else { './gradlew' }
    $testClass = 'com.stockflow.stockflow.demo.DemoSeedIntegrationTest'
    & $wrapper test --tests $testClass --rerun
    if ($LASTEXITCODE -ne 0) { throw 'Demo seed test failed' }

    # 환경 변수 조건으로 테스트가 건너뛰어져도 Gradle은 성공할 수 있다.
    $report = [xml](Get-Content -Raw -LiteralPath "build/test-results/test/TEST-$testClass.xml")
    $suite = $report.testsuite
    if ([int]$suite.tests -lt 1 -or [int]$suite.skipped -ne 0) {
        throw "DemoSeedIntegrationTest incomplete (tests=$($suite.tests), skipped=$($suite.skipped))"
    }
    if ((docker exec $redisId redis-cli -n 1 GET stockflow:login:other-db) -ne 'keep') {
        throw 'Reset changed Redis DB 1'
    }
    Write-Output "DemoSeedIntegrationTest passed (tests=$($suite.tests), skipped=$($suite.skipped))"
} finally {
    Pop-Location
    if ($redisId -match '^[a-f0-9]{64}$') { docker stop $redisId | Out-Null }
    if ($mysqlId -match '^[a-f0-9]{64}$') { docker stop $mysqlId | Out-Null }
}
