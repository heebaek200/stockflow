$ErrorActionPreference = 'Stop'
$validationRoot = $PSScriptRoot
$evidenceRoot = Join-Path $validationRoot 'evidence'
New-Item -ItemType Directory -Path $evidenceRoot -Force | Out-Null
$containerName = 'stockflow-issue141-stage1-verify'
Push-Location $validationRoot
try {
    # 검증용 컨테이너 이름이 이미 있으면 지우거나 덮어쓰지 않고 중단한다.
    $existing = docker ps -a --filter "name=^/$containerName$" --format '{{.Names}}'
    if ($existing) { throw '같은 이름의 검증 컨테이너가 있습니다. 상태를 확인해 주세요.' }
    docker compose -p stockflow-issue141-stage1 run --name $containerName boundary
    $verificationExit = $LASTEXITCODE
    $containerInfo = (docker inspect $containerName | ConvertFrom-Json)[0]
    $imageInfo = (docker image inspect $containerInfo.Image | ConvertFrom-Json)[0]
    $environmentEvidence = [ordered]@{
        stage = 1
        imageId = $containerInfo.Image
        imageDigests = @($imageInfo.RepoDigests)
        networkMode = $containerInfo.HostConfig.NetworkMode
        readOnlyRoot = $containerInfo.HostConfig.ReadonlyRootfs
        capDrop = @($containerInfo.HostConfig.CapDrop)
        mounts = @($containerInfo.Mounts | ForEach-Object { @{ destination = $_.Destination; readWrite = $_.RW } })
        exitCode = $containerInfo.State.ExitCode
    }
    $environmentEvidence | ConvertTo-Json -Depth 6 | Set-Content -Encoding utf8 (Join-Path $evidenceRoot 'environment.json')
    docker rm $containerName | Out-Null
    if ($verificationExit -ne 0) { throw '1단계 검증 실패: 비식별 증빙의 실패 항목을 확인해 주세요.' }
} finally {
    Pop-Location
}
