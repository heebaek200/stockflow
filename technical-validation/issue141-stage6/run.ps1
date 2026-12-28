$ErrorActionPreference = 'Stop'
$name = 'stockflow-141-stage6-redis'
if (docker ps -a --filter "name=^/$name$" --format '{{.Names}}') { throw '동일 이름의 검증 컨테이너가 있습니다. 덮어쓰지 않습니다.' }
Push-Location $PSScriptRoot
New-Item -ItemType Directory -Path evidence -Force | Out-Null
$created = $false
try {
    npm.cmd ci --no-audit --no-fund
    if ($LASTEXITCODE -ne 0) { throw '검증 의존성 설치 실패' }
    docker run -d --name $name -p 127.0.0.1:6416:6379 redis:7.4-alpine | Out-Null
    if ($LASTEXITCODE -ne 0) { throw '전용 Redis 생성 실패' }; $created = $true
    $ready = $false
    for ($attempt=0; $attempt -lt 10; $attempt++) {
        $pong = docker exec $name redis-cli PING 2>$null
        if ($pong -eq 'PONG') { $ready=$true; break }; Start-Sleep -Seconds 1
    }
    if (-not $ready) { throw 'Redis 준비 실패' }
    & ../issue141-stage2/node_modules/node/bin/node.exe verify.mjs
    if ($LASTEXITCODE -ne 0) { throw '6단계 검증 실패. 비식별 results.json을 확인해 주세요.' }
} finally {
    if ($created) { docker stop $name | Out-Null; docker rm -v $name | Out-Null }
    Pop-Location
}
