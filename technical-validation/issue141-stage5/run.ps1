$ErrorActionPreference = 'Stop'
$name = 'stockflow-141-stage5-redis'
if (docker ps -a --filter "name=^/$name$" --format '{{.Names}}') { throw '동일 이름의 컨테이너가 있습니다. 덮어쓰지 않습니다.' }
$repositoryRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
New-Item -ItemType Directory -Path (Join-Path $PSScriptRoot 'evidence') -Force | Out-Null
docker run -d --name $name -p 127.0.0.1:6415:6379 redis:7.4-alpine | Out-Null
if ($LASTEXITCODE -ne 0) { throw '검증 Redis 생성 실패' }
Push-Location $repositoryRoot
try {
    # 업무 소스의 main 코드만 재사용하며 루트 test 작업은 실행하지 않는다.
    $output = & .\gradlew.bat -p technical-validation/issue141-stage5 run 2>&1
    $verificationExit = $LASTEXITCODE
    ($output | Out-String).Replace($env:USERPROFILE, '<사용자 경로>') | Set-Content -Encoding utf8 (Join-Path $PSScriptRoot 'evidence/process.txt')
    if ($verificationExit -ne 0) { throw 'Java 검증 실패. 비식별 결과를 확인해 주세요.' }
    & technical-validation/issue141-stage2/node_modules/node/bin/node.exe technical-validation/issue141-stage5/verify-client.mjs
    if ($LASTEXITCODE -ne 0) { throw '요청 수명·전송 경계 검증 실패' }
} finally {
    docker stop $name | Out-Null
    docker rm -v $name | Out-Null
    Pop-Location
}
