# StockFlow — 소상공인 재고 관리 SaaS

- [프로젝트 설계 문서 보기](docs/index.md)
- [GitHub Projects 보기](https://github.com/heebaek200/stockflow/projects)
- [팀 프로젝트 일일 리포트 보기](https://github.com/heebaek200/stockflow/discussions)

## 실행 방법

### 로컬 실행 방법

#### 준비물과 환경 설정

| 준비물 | 용도 |
|---|---|
| JDK 21 | Spring Boot 백엔드와 Gradle Wrapper 실행 |
| Node.js 24.22.1 및 npm | React·Vite 프런트엔드 실행 |
| Docker Desktop 또는 Docker Engine과 Compose | MySQL 8.4, Redis, 테스트 메일함 실행 |
| IntelliJ IDEA | IDE에서 실행할 때 저장소 루트를 Gradle 프로젝트로 열고 Project SDK와 Gradle JVM을 JDK 21로 설정 |

1. 저장소 루트의 `.env.example`을 같은 위치의 `.env`로 복사합니다. PowerShell은 `Copy-Item .env.example .env`, Bash는 `cp .env.example .env`를 사용합니다.
2. 아래 명령이 출력한 세 줄을 `.env`의 해당 줄에 붙여 넣습니다. `SPRING_PROFILES_ACTIVE=local`과 나머지 기본값은 그대로 사용합니다.

   ```sh
   node -e "const { randomBytes } = require('node:crypto'); console.log('DB_PASSWORD=' + randomBytes(24).toString('hex')); for (const key of ['JWT_SIGNING_KEY_BASE64', 'EMAIL_VERIFICATION_KEY_BASE64']) console.log(key + '=' + randomBytes(32).toString('base64'))"
   ```

3. Docker를 실행한 뒤 저장소 루트에서 아래 명령을 실행합니다. MySQL과 Redis가 준비되면 백엔드를 시작할 수 있습니다.

   ```sh
   docker compose up -d --wait
   ```

기존 MySQL이 3306번 포트를 사용 중이면 `.env`에서 `DB_HOST_PORT=33306`으로 바꾸고 `DB_URL`의 포트도 `33306`으로 맞춥니다. `local` 프로파일은 백엔드를 시작할 때 스키마를 새로 생성하므로 이 프로젝트의 개발용 DB를 사용합니다.

#### 백엔드 실행

**터미널**에서 저장소 루트의 `.env`를 실행 환경에 불러온 뒤 Gradle Wrapper로 시작합니다.

PowerShell

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^([A-Z_][A-Z0-9_]*)=(.*)$') {
        [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
    }
}
.\gradlew.bat bootRun
```

Bash

```bash
set -a
. ./.env
set +a
./gradlew bootRun
```

**IntelliJ IDEA**

1. **Run → Edit Configurations… → + → Application**을 선택합니다.
2. **Main class**에 `com.stockflow.stockflow.StockflowApplication`을 지정하고, 클래스패스에는 백엔드의 main 소스가 포함된 모듈을 선택합니다. **JRE**는 JDK 21, **Working directory**는 저장소 루트로 설정합니다.
3. **Environment variables**에서 저장소 루트의 `.env`를 선택합니다. 항목이 숨겨져 있으면 **Modify options → Environment variables**를 선택합니다.
4. **Apply → OK**를 누른 뒤 상단의 초록색 **Run ▶**을 클릭합니다. 실행 로그에서 백엔드가 `8080`번 포트에 기동했는지 확인합니다. [IntelliJ 환경변수 설정](https://www.jetbrains.com/help/idea/program-arguments-and-environment-variables.html)

#### 로컬 액세스 JWT 유효 시간

`local` 프로파일만 활성화한 백엔드는 액세스 JWT를 기본 12시간(`43200`초)으로 발급합니다.
Postman에서 만료와 갱신을 빠르게 확인하려면 `.env`에 다음 값을 설정합니다.

```dotenv
JWT_ACCESS_TOKEN_TTL=10s
```

`10s`, `15m`, `12h`처럼 양의 정수 초로 환산되는 값을 사용합니다. 백엔드를 재기동하고 새로 로그인하거나
갱신 쿠키로 토큰을 갱신하면 새 JWT부터 변경한 유효 시간이 적용됩니다. 이미 발급된 JWT의 만료 시각은 유지됩니다.
공용 개발·CI·시연·운영과 프로파일 미지정 환경은 15분으로 발급합니다.

Redis 로그인 세션은 액세스 JWT와 별도로 3시간 미활동 시 만료됩니다. Redis 세션이 만료되거나 로그아웃하면
JWT의 남은 유효 시간과 관계없이 보호 API는 요청을 거부합니다.

#### Google·네이버 소셜 인증 환경 설정

`.env`의 `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `NAVER_CLIENT_ID`, `NAVER_CLIENT_SECRET`에 각 개발자 콘솔에서 발급한 값을 입력합니다.
위의 PowerShell 환경변수 로드 명령 또는 IntelliJ 실행 설정으로 주입한 뒤 백엔드를 재기동합니다. 비밀값은 Git과 로그에 남기지 않습니다.

두 제공자 콘솔에는 `APP_ORIGIN`과 정확히 일치하는 주소를 기준으로 다음 콜백 URL을 등록합니다.

- Google: `${APP_ORIGIN}/api/auth/social/google/callback`
- 네이버: `${APP_ORIGIN}/api/auth/social/naver/callback`

기본 로컬 주소라면 `https://localhost:5173/api/auth/social/google/callback`과
`https://localhost:5173/api/auth/social/naver/callback`입니다. Google 앱이 테스트 모드이면 테스트 사용자도 등록합니다.
네이버는 애플리케이션의 서비스 URL·콜백 URL과 제공 정보의 이메일·이름 설정을 확인합니다.
`/login`의 점주 탭 또는 `/signup`에서 Google·네이버 로그인 버튼을 선택하여 소셜 인증을 시작합니다. 백엔드의 모의 제공자 자동 테스트는 실제 Client Secret 없이 실행할 수 있습니다.

#### 프런트엔드 실행

**터미널**에서 저장소 루트를 기준으로 실행합니다.

```sh
npm ci --prefix frontend
npm run dev --prefix frontend
```

**IntelliJ IDEA**

1. 처음 한 번은 IntelliJ의 **Terminal**에서 `npm ci --prefix frontend`를 실행합니다. 의존성이 바뀌면 같은 명령을 다시 실행합니다.
2. 프로젝트 창에서 [`frontend/package.json`](frontend/package.json)을 열고 `scripts`의 `dev` 왼쪽에 있는 **Run ▶**을 클릭합니다.
3. 실행 아이콘이 보이지 않으면 **Run → Edit Configurations… → + → NPM**에서 `frontend/package.json`을 선택합니다. **Command**는 `run-script`, **Scripts**는 `dev`, **Node.js runtime**은 Node.js 24.22.1로 설정한 뒤 **Run ▶**을 클릭합니다. **NPM** 유형이 없으면 IntelliJ의 JavaScript·Node.js 지원을 확인하고, 지원이 없는 환경에서는 위 터미널 명령을 사용합니다. [IntelliJ npm 실행 설정](https://www.jetbrains.com/help/idea/run-debug-configuration-npm.html)

브라우저에서 [https://localhost:5173](https://localhost:5173)을 엽니다. 로컬 개발 인증서 안내가 뜨면 `localhost:5173` 주소를 확인하고 계속합니다. 이 주소에서 프런트엔드가 `/api` 요청을 백엔드 `8080`번 포트로 전달합니다.

백엔드 없이 화면부터 개발할 때는 `npm run dev:mock --prefix frontend`를 사용합니다. 견본 계정, 폴더 구조와 새 화면 추가 절차는 [프런트엔드 개발 견본](frontend/README.md)을 참고합니다.

#### 회원가입과 이메일 확인

로컬에서는 Docker Compose가 띄운 **Mailpit**이 가입 메일을 받습니다. 별도 메일 계정이나 SMTP 서비스에 가입할 필요는 없습니다. 백엔드는 Mailpit의 `127.0.0.1:1025`로 보내고, 개발자는 웹 받은편지함에서 코드를 확인합니다. [Mailpit 설정](https://mailpit.axllent.org/docs/configuration/)

1. [점주 가입 화면](https://localhost:5173/signup)에서 테스트 이메일을 입력하고 **확인 코드 받기**를 누릅니다. 예를 들어 `owner@example.test`를 사용할 수 있습니다.
2. [Mailpit 받은편지함](http://localhost:8025)을 열어 해당 주소로 온 **StockFlow 이메일 확인** 메일의 6자리 코드를 복사합니다.
3. 가입 화면에 코드를 입력하고 **코드 확인**을 누른 뒤, 점주 이름과 비밀번호를 입력해 가입합니다.
4. 가입 완료 후 [로그인 화면](https://localhost:5173/login)의 **점주**에서 방금 등록한 계정으로 로그인합니다.

메일이 보이지 않으면 `docker compose ps mailbox`로 컨테이너가 실행 중인지 확인하고, 백엔드를 실행한 터미널이나 IntelliJ에서 `.env`가 반영됐는지 확인합니다.

### 통합 테스트와 시연 환경

MySQL과 Redis가 실행 중인 테스트 환경에서는 `RUN_FOUNDATION_INTEGRATION=true`를 설정하고 `./gradlew clean build`를 실행하면 이메일 확인·가입·JWT와 DB
제약을 함께 검증합니다. 테스트는 스키마를 새로 생성하므로 테스트 전용 DB를 지정합니다.

스키마 버전 관리 통합 테스트는 격리된 MySQL 8.4에서 실행합니다. `stockflow_schema_test` DB를 준비하고, 테스트를 실행할 터미널에서
`SCHEMA_TEST_DB_URL`, `SCHEMA_TEST_DB_USERNAME`, `SCHEMA_TEST_DB_PASSWORD`를 설정합니다.
테스트 계정은 전용 인스턴스에서 임시 DB를 생성·삭제할 수 있어야 합니다.

Windows PowerShell에서는 아래 명령을 실행합니다.

```powershell
.\gradlew.bat test --tests "*CommonSchemaVersioningTests" --rerun-tasks
```

`build/reports/tests/test/index.html`에서 `CommonSchemaVersioningTests`가 통과했고 건너뛴 테스트가 없는지 확인합니다.

시연·운영의 신규 DB에는 [초기 스키마](src/main/resources/db/schema.sql)와 [공통 제약 SQL](src/main/resources/db/constraints/)을 순서대로 적용한 뒤
애플리케이션을 기동합니다. [DB 환경과 스키마 관리](docs/database-design.md#db-환경과-스키마-관리)

점원 인증 버전 `staff.auth_version`은 신규 DB의 `schema.sql`에 포함되어 있으므로 신규 DB에는 V004를 추가 적용하지 않습니다.
기존 DB는 컬럼 적용 여부를 확인하고, 없다면 [V004 SQL](src/main/resources/db/migration/V004__staff_auth_version.sql)을 한 번 적용합니다. V004는 자동 실행되지 않습니다.
`ddl-auto=validate` 환경은 애플리케이션 기동 전에 선적용해야 합니다.
인증 버전 정보가 없는 기존 점원 세션은 재로그인이 필요합니다. 구버전 서버가 인증 요청을 처리하지 않도록 전체 인증 서버를 새 코드로 교체해야 합니다.

공통 제약 SQL이 중간에 실패하면 MySQL의 암묵적 커밋으로 앞선 구문이 이미 적용됐을 수 있습니다. 기동 로그에서 실패한 버전과 제약을 확인한 뒤
`information_schema`에서 실제 적용 상태를 대조합니다. 공용 개발에서는 `common_schema_history`에서 실패한 버전의 성공 이력 여부도 확인합니다.
원인을 해결한 뒤 공용 개발 앱을 재기동하고 미적용 구문만 실행된 뒤 성공 이력이 기록되는지 확인합니다. 시연·운영에서는 검토된 복구 SQL을 배포 단계에서 적용한 후
앱을 기동해 검증합니다. 성공 이력을 임의로 등록하거나 버전 SQL 전체를 일괄 재실행하지 않습니다.

### PortOne DB 전환

MySQL 8.4에서 대상 DB를 백업하고 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`에 해당 환경의 접속 정보를 설정합니다.
기존 DB의 결제사 CHECK와 공용 개발의 `common_schema_history`를 확인합니다. PR #53의 수정된 V001이 이미 적용됐다면 실제 스키마와 이력을 대조하고 적용을 보류합니다.
신규 DB에서는 먼저 `schema.sql`과 원본 V001을 적용합니다.

| 단계 | PowerShell 명령 | 완료 조건 |
|---|---|---|
| 확장 | `.\gradlew.bat portOneSchema --args=expand` | 구버전과 신버전이 기동하고 기존 쓰기가 유지된다. |
| 전환 | `.\gradlew.bat portOneSchema --args=verify` | 신버전 기동과 구버전 복귀를 확인한다. 새 PortOne 결제 쓰기는 정리 이후에 연다. |
| 정리 | `.\gradlew.bat portOneSchema --args=contract` | 기존 버전의 쓰기와 복귀 기간이 끝난 뒤 실행한다. 완료하면 새 앱에서 기동 및 스키마를 재확인한다. |

단계는 실제 컬럼·인덱스·제약과 기준 코드로 적용 상태를 판별하고 완료한 구문을 건너뜁니다. 잠금 대기가 제한을 넘거나 예상과 다른 정의를 만나면 중단됩니다. 원인을 해결한 뒤 같은 단계를 다시 실행합니다.
MySQL 8.4의 결제사 CHECK 교체에는 테이블 복사가 필요합니다. 정리 단계는 기존 CHECK로 쓰기를 보호하는 동안 대체 외래 키를 추가하고, 이후 기존 CHECK를 제거합니다.
미확정 기존 결제나 멱등 키가 없는 미확정 환불이 있으면 정리가 중단됩니다. 정리한 뒤 구버전으로 직접 돌아갈 수 없으므로 폐기 가능한 DB에서 복원 절차를 먼저 확인합니다.

공용 개발·시연·운영의 이메일 발송은 `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`에 STARTTLS
SMTP 접속 정보와 발신 주소를 설정합니다. [Spring Boot 메일 설정](https://docs.spring.io/spring-boot/reference/io/email.html)

