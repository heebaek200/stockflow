param([ValidateSet('Check','Live','LiveOne','Diagnose')][string]$Mode = 'Check')
$ErrorActionPreference = 'Stop'
$validationRoot = $PSScriptRoot
$projectRoot = [IO.Path]::GetFullPath((Join-Path $validationRoot '../..'))
$adapterRoot = Join-Path $validationRoot 'adapter'
# Windows PowerShell 5.1의 스크립트 해석과 자식 프로세스 출력 모두 UTF-8로 맞춘다.
$previousConsoleEncoding = [Console]::OutputEncoding
$previousOutputEncoding = $OutputEncoding
$validationExitCode = 2
try {
    [Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
    $OutputEncoding = [Text.UTF8Encoding]::new($false)
    if ($Mode -in @('Live','LiveOne')) {
        if ($env:GEMINI_VALIDATION_LIVE_CONFIRM -ne 'ISSUE141_FREE_TIER_APPROVED') {
            Write-Output '차단: Free Tier·키 권한·잔여 한도 확인 후 별도 실제 실행 승인이 필요합니다.'
        } else {
            & (Join-Path $projectRoot 'gradlew.bat') -p $adapterRoot --offline --console=plain run "--args=$(if ($Mode -eq 'LiveOne') { 'live-one' } else { 'live' })"
            $validationExitCode = $LASTEXITCODE
        }
    } elseif ($Mode -eq 'Diagnose') {
        # 실제 키는 환경변수로만 전달한다. 원장 예약과 외부 전송은 차단한다.
        & (Join-Path $projectRoot 'gradlew.bat') -p $adapterRoot --offline --console=plain diagnose
        $validationExitCode = $LASTEXITCODE
    } else {
        & (Join-Path $projectRoot 'gradlew.bat') -p $adapterRoot --offline --console=plain classes localCheck
        $validationExitCode = $LASTEXITCODE
    }
} finally {
    [Console]::OutputEncoding = $previousConsoleEncoding
    $OutputEncoding = $previousOutputEncoding
}
exit $validationExitCode
