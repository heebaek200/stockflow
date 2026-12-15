$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
if (-not $env:BOARD_PERF_DB_PASSWORD) { throw '전용 DB 비밀번호가 필요합니다.' }
$env:DB_URL='jdbc:mysql://127.0.0.1:33375/stockflow_board_perf'
$env:DB_USERNAME='root'
$env:DB_PASSWORD=$env:BOARD_PERF_DB_PASSWORD
$env:REDIS_URL='redis://127.0.0.1:6395'
$env:APP_ORIGIN='https://localhost:18077'
$env:MAIL_FROM='board-perf@example.test'
$env:MAIL_HOST='127.0.0.1'
$env:MAIL_PORT='46575'
if (-not $env:BOARD_PERF_SIGNING_KEY) { throw '전용 서명 키가 필요합니다.' }
$env:JWT_SIGNING_KEY_BASE64=$env:BOARD_PERF_SIGNING_KEY
$env:EMAIL_VERIFICATION_KEY_BASE64=$env:BOARD_PERF_SIGNING_KEY
# 스키마를 초기화하지 않고 검증하며 공통 제약만 기존 dev 방식으로 적용한다.
& java -Xms512m -Xmx1g -XX:ActiveProcessorCount=2 -jar "$repo/build/libs/board-query-utc.jar" --spring.profiles.active=dev --spring.jpa.hibernate.ddl-auto=validate --server.address=127.0.0.1 --server.port=18077 --logging.level.org.hibernate.SQL=OFF --logging.level.org.hibernate.orm.jdbc.bind=OFF
exit $LASTEXITCODE



