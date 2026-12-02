# StockFlow — 소상공인 재고 관리 SaaS

- [프로젝트 설계 문서 보기](docs/index.md)
- [GitHub Projects 보기](https://github.com/heebaek200/stockflow/projects)
- [팀 프로젝트 일일 리포트 보기](https://github.com/heebaek200/stockflow/discussions)

## 개인 개발

Java 21과 Node.js 24.22.1을 사용합니다. `.env.example`을 `.env`로 복사한 뒤 개발 DB 비밀번호와 서로 다른 32바이트 Base64 키 두 개를 설정합니다. `openssl rand -base64 32`로 키를 생성할 수 있습니다.

```bash
docker compose up -d --wait
set -a
. ./.env
set +a
./gradlew bootRun
```

PowerShell에서 백엔드를 실행할 때는 아래 명령으로 프로세스 환경에 값을 넣습니다.

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^([A-Z_][A-Z0-9_]*)=(.*)$') {
        [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
    }
}
.\gradlew.bat bootRun
```

다른 터미널에서 `npm ci --prefix frontend`, `npm run dev --prefix frontend`를 실행하고 `https://localhost:5173/signup`을 엽니다. 로컬 개발용 HTTPS 인증서를 사용하며, 확인 메일은 `http://localhost:8025`에서 읽습니다.

MySQL과 Redis가 실행 중인 테스트 환경에서는 `RUN_FOUNDATION_INTEGRATION=true`를 설정하고 `./gradlew clean build`를 실행하면 이메일 확인·가입·JWT와 DB 제약을 함께 검증합니다. 테스트는 스키마를 새로 생성하므로 테스트 전용 DB를 지정합니다.

시연·운영의 신규 DB에는 `db/schema.sql`과 `db/constraints/`의 SQL을 버전 순으로 적용한 뒤 애플리케이션을 기동합니다. [DB 환경과 스키마 관리](docs/database-design.md#db-환경과-스키마-관리)

