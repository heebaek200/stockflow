$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
$mysqlName = 'stockflow-141-stage4-mysql'
$redisName = 'stockflow-141-stage4-redis'
$createdMysql = $false
$createdRedis = $false
try {
    foreach ($name in @($mysqlName, $redisName)) {
        if (docker ps -a --filter "name=^/$name$" --format '{{.Names}}') { throw '같은 이름의 검증 컨테이너가 있습니다. 덮어쓰지 않습니다.' }
    }
    New-Item -ItemType Directory -Path evidence -Force | Out-Null
    docker run -d --name $mysqlName -e MYSQL_ROOT_PASSWORD=stage4-local-only -e MYSQL_DATABASE=stage4 -p 127.0.0.1:33414:3306 mysql:8.4 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw '검증 MySQL 생성 실패' }; $createdMysql = $true
    docker run -d --name $redisName -p 127.0.0.1:6414:6379 redis:7.4-alpine | Out-Null
    if ($LASTEXITCODE -ne 0) { throw '검증 Redis 생성 실패' }; $createdRedis = $true
    $ready = $false
    for ($attempt = 0; $attempt -lt 40; $attempt++) {
        docker exec $mysqlName mysqladmin -uroot -pstage4-local-only ping 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) { $ready = $true; break }; Start-Sleep -Seconds 1
    }
    if (-not $ready) { throw 'MySQL 준비 시간 초과' }
    docker cp "${mysqlName}:/var/lib/mysql/ca.pem" evidence/mysql-ca.pem
    npm.cmd ci --no-audit --no-fund
    if ($LASTEXITCODE -ne 0) { throw '검증 의존성 설치 실패' }
    $nodePath = '../issue141-stage2/node_modules/node/bin/node.exe'
    if (-not (Test-Path $nodePath)) { $nodePath = 'node' }
    & $nodePath verify.mjs
    if ($LASTEXITCODE -ne 0) { throw '4단계 검증 실패. results.json을 확인해 주세요.' }
} finally {
    if ($createdRedis) { docker rm -fv $redisName | Out-Null }
    if ($createdMysql) { docker rm -fv $mysqlName | Out-Null }
    Pop-Location
}
