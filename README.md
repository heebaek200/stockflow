# StockFlow — 소상공인 재고 관리 SaaS

- [프로젝트 설계 문서 보기](docs/index.md)
- [GitHub Projects 보기](https://github.com/heebaek200/stockflow/projects)
- [팀 프로젝트 일일 리포트 보기](https://github.com/heebaek200/stockflow/discussions)

## 로컬 실행 방법

<table>
<tr><th align="left">목차</th></tr>
<tr><td>

1. [공통 준비](#1-공통-준비) · [Workbench로 DB 접속하기 (선택)](#선택--mysql-workbench로-docker-db-접속)
2. [백엔드 실행](#2-백엔드-실행) (택 1) · [PowerShell](#powershell) / [Bash](#bash) / [IntelliJ IDEA](#intellij-idea)
3. [프런트엔드 실행](#3-프런트엔드-실행) (택 1) · [터미널](#터미널) / [IntelliJ IDEA](#intellij-idea에서-npm-실행)
4. [접속과 회원가입 확인](#4-접속과-회원가입-확인)

**선택 환경 설정** · [Google·네이버 소셜 인증](#google네이버-소셜-인증-환경-설정) / [PG 결제](#pg-결제-연동-환경-설정) / [Gemini API](#gemini-api-연동-환경-설정) / [JWT 유효 시간](#로컬-액세스-jwt-유효-시간)

</td></tr>
</table>

아래 순서대로 진행합니다. 백엔드와 프런트엔드는 각각 실행 방법 하나를 골라 실행한 상태로 둡니다.

```mermaid
flowchart TD
    setup["1. 공통 준비 · .env 작성 및 Docker Compose 실행"]
    backend{"2. 백엔드 실행 방법 택 1"}
    ps["PowerShell"]
    bash["Bash"]
    idea["IntelliJ IDEA"]
    frontend{"3. 프런트엔드 실행 방법 택 1"}
    terminal["터미널 · npm"]
    npm["IntelliJ IDEA · npm"]
    signup["4. 브라우저에서 접속 · Mailpit으로 가입 확인"]

    setup --> backend
    backend --> ps --> frontend
    backend --> bash --> frontend
    backend --> idea --> frontend
    frontend --> terminal --> signup
    frontend --> npm --> signup
```

### 1. 공통 준비

| 준비물 | 용도 |
|---|---|
| JDK 21 | Spring Boot 백엔드와 Gradle Wrapper 실행 |
| Node.js 24.22.1 및 npm | React·Vite 프런트엔드 실행 |
| Docker Desktop 또는 Docker Engine과 Compose | MySQL 8.4, Redis, Mailpit 실행 |
| IntelliJ IDEA (선택) | IDE에서 실행할 경우 저장소 루트를 Gradle 프로젝트로 열고 Project SDK와 Gradle JVM을 JDK 21로 설정 |

1. 저장소 루트에서 [`.env.example`](.env.example)을 `.env`로 복사합니다.

   | 환경 | 복사 명령 |
   |---|---|
   | PowerShell | `Copy-Item .env.example .env` |
   | Bash | `cp .env.example .env` |

2. 다음 명령이 출력한 세 줄을 `.env`의 해당 줄에 붙여 넣습니다. 기본 프로파일은 `local`이며, 백엔드를 시작할 때마다 스키마를 새로 생성하므로 이 프로젝트의 로컬 전용 DB를 사용합니다.

   ```sh
   node -e "const { randomBytes } = require('node:crypto'); console.log('DB_PASSWORD=' + randomBytes(24).toString('hex')); for (const key of ['JWT_SIGNING_KEY_BASE64', 'EMAIL_VERIFICATION_KEY_BASE64']) console.log(key + '=' + randomBytes(32).toString('base64'))"
   ```

3. 기존 MySQL이 `3306`번 포트를 사용 중이면 `.env`의 `DB_HOST_PORT`와 `DB_URL`의 포트를 모두 `33306`으로 맞춥니다. 소셜 로그인, 결제, 발주 추천 AI 설명을 시험하려면 [선택 환경 설정](#선택-환경-설정)을 이때 적용합니다.
4. Docker를 실행하고 저장소 루트에서 아래 명령으로 MySQL·Redis·Mailpit을 시작합니다. 명령이 성공하면 백엔드 실행으로 넘어갑니다.

   ```sh
   docker compose up -d --wait
   ```

#### 선택 · MySQL Workbench로 Docker DB 접속

1. Compose를 실행한 PC에서 MySQL Workbench를 열고 **MySQL Connections** 옆의 **+**를 누릅니다. [Workbench 화면 안내](https://dev.mysql.com/doc/workbench/en/wb-getting-started-tutorial-create-connection.html)
2. 아래 값으로 연결을 설정합니다.

   | Workbench 항목 | 입력값 |
   |---|---|
   | Connection Name | `StockFlow Local` (목록에 표시할 이름) |
   | Connection Method | `Standard (TCP/IP)` |
   | Hostname | `127.0.0.1` |
   | Port | `.env`의 `DB_HOST_PORT` 값. 기본은 `3306`, 위에서 변경했다면 `33306` |
   | Username | `.env`의 `DB_USERNAME` 값. 기본은 `stockflow` |
   | Default Schema | `stockflow` |

3. **Test Connection**을 누르고 비밀번호 창에 로컬 `.env`의 `DB_PASSWORD` 값을 입력합니다. 성공하면 **OK**로 연결을 저장하고 홈에서 **StockFlow Local**을 엽니다.
4. SQL 편집기에서 `SELECT DATABASE();`를 실행해 결과가 `stockflow`인지 확인합니다. 처음에는 테이블이 비어 있을 수 있습니다. 다음 단계에서 백엔드를 기동한 뒤 **Schemas**를 새로 고치고 **stockflow → Tables**를 펼칩니다.

연결에 실패하면 저장소 루트에서 `docker compose ps mysql`로 MySQL이 `healthy`인지 확인합니다. `docker compose port mysql 3306`이 출력한 호스트 주소와 포트가 Workbench 설정과 일치해야 합니다.

### 2. 백엔드 실행

PowerShell, Bash, IntelliJ IDEA 중 **한 가지**를 선택합니다. 실행 로그에서 백엔드가 `8080`번 포트로 기동했는지 확인합니다.

#### PowerShell

저장소 루트에서 `.env`를 불러오고 Gradle Wrapper를 실행합니다.

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^([A-Z_][A-Z0-9_]*)=(.*)$') {
        [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
    }
}
.\gradlew.bat bootRun
```

#### Bash

저장소 루트에서 `.env`를 불러오고 Gradle Wrapper를 실행합니다.

```bash
set -a
. ./.env
set +a
./gradlew bootRun
```

#### IntelliJ IDEA

1. **Run → Edit Configurations… → + → Application**을 선택합니다.
2. **Main class**에 `com.stockflow.stockflow.StockflowApplication`을 지정하고, 클래스패스에는 백엔드의 main 소스가 포함된 모듈을 선택합니다. **JRE**는 JDK 21, **Working directory**는 저장소 루트로 설정합니다.
3. **Environment variables**에서 저장소 루트의 `.env`를 선택합니다. 항목이 숨겨져 있으면 **Modify options → Environment variables**를 선택합니다.
4. **Apply → OK**를 누른 뒤 상단의 **Run ▶**을 클릭합니다. [IntelliJ 환경변수 설정](https://www.jetbrains.com/help/idea/program-arguments-and-environment-variables.html)

### 3. 프런트엔드 실행

백엔드를 실행한 상태에서 **터미널과 IntelliJ IDEA 중 한 가지**를 선택합니다.

#### 터미널

별도 터미널을 열고 저장소 루트에서 실행합니다.

```sh
npm ci --prefix frontend
npm run dev --prefix frontend
```

#### IntelliJ IDEA에서 npm 실행

1. IntelliJ의 **Terminal**에서 `npm ci --prefix frontend`를 실행합니다. 처음 실행할 때와 의존성이 바뀌었을 때 필요합니다.
2. 프로젝트 창에서 [`frontend/package.json`](frontend/package.json)을 열고 `scripts`의 `dev` 왼쪽에 있는 **Run ▶**을 클릭합니다.
3. 실행 아이콘이 보이지 않으면 **Run → Edit Configurations… → + → NPM**에서 `frontend/package.json`을 선택합니다. **Command**는 `run-script`, **Scripts**는 `dev`, **Node.js runtime**은 Node.js 24.22.1로 설정합니다. NPM 실행 설정을 지원하지 않는 IDE에서는 터미널 방법을 사용합니다. [IntelliJ npm 실행 설정](https://www.jetbrains.com/help/idea/run-debug-configuration-npm.html)

백엔드 없이 화면만 개발하려면 `npm ci --prefix frontend`를 실행한 뒤 `npm run dev:mock --prefix frontend`를 사용합니다. [프런트엔드 개발 견본](frontend/README.md)

### 4. 접속과 회원가입 확인

브라우저에서 [https://localhost:5173](https://localhost:5173)을 엽니다. 로컬 개발 인증서 안내가 뜨면 주소가 `localhost:5173`인지 확인하고 계속합니다. 프런트엔드는 `/api` 요청을 로컬 백엔드의 `8080`번 포트로 전달합니다.

1. [점주 가입 화면](https://localhost:5173/signup)에서 `owner@example.test` 같은 테스트 이메일을 입력하고 **확인 코드 받기**를 누릅니다.
2. [Mailpit 받은편지함](http://localhost:8025)에서 **StockFlow 이메일 확인** 메일의 6자리 코드를 복사합니다.
3. 가입 화면에서 코드를 확인하고 점주 이름과 비밀번호를 입력해 가입합니다.
4. [로그인 화면](https://localhost:5173/login)의 **점주** 탭에서 등록한 계정으로 로그인합니다.

메일이 보이지 않으면 `docker compose ps mailbox`로 Mailpit 실행 여부를 확인하고 백엔드에 `.env`가 적용됐는지 확인합니다. 로컬 SMTP 기본 주소는 `127.0.0.1:1025`입니다.

## 선택 환경 설정

기본 실행과 이메일 가입은 아래의 외부 서비스 설정 없이 확인할 수 있습니다. 시험할 기능에 필요한 값만 백엔드 시작 전에 `.env`에 넣습니다.

### Google·네이버 소셜 인증 환경 설정

`.env`의 `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `NAVER_CLIENT_ID`, `NAVER_CLIENT_SECRET`에 각 개발자 콘솔에서 발급한 값을 입력합니다.
백엔드가 실행 중이면 `.env`를 다시 불러와 재기동합니다. 비밀값은 Git과 로그에 남기지 않습니다.

두 제공자 콘솔에는 `APP_ORIGIN`과 정확히 일치하는 주소를 기준으로 다음 콜백 URL을 등록합니다.

- Google: `${APP_ORIGIN}/api/auth/social/google/callback`
- 네이버: `${APP_ORIGIN}/api/auth/social/naver/callback`

기본 로컬 주소라면 `https://localhost:5173/api/auth/social/google/callback`과
`https://localhost:5173/api/auth/social/naver/callback`입니다. Google 앱이 테스트 모드이면 테스트 사용자도 등록합니다.
네이버는 애플리케이션의 서비스 URL·콜백 URL과 제공 정보의 이메일·이름 설정을 확인합니다.
`/login`의 점주 탭 또는 `/signup`에서 Google·네이버 로그인 버튼을 선택하여 소셜 인증을 시작합니다. 백엔드의 모의 제공자 자동 테스트는 실제 Client Secret 없이 실행할 수 있습니다.

### PG 결제 연동 환경 설정

1. PortOne 관리자 콘솔의 **결제 연동 → 연동 정보 → 채널 관리**에서 카카오페이와 토스페이 채널을 각각 **테스트** 환경으로 추가합니다. 토스페이는 **간편결제 → 일반/정기결제 (V1·V2)** 모듈에서 일반 결제를 사용합니다. [PortOne 채널 관리](https://developers.portone.io/opi/ko/console/guide/channel-manage?v=v2) · [토스페이 V2 가이드](https://developers.portone.io/opi/ko/integration/pg/v2/tosspay-v2?v=v2)
2. 같은 상점의 **식별코드 · API Keys → V2 API**와 채널 상세 화면에서 값을 확인하고, 저장소 루트의 `.env`에 입력합니다.

   | 환경변수 | 입력값 |
   |---|---|
   | `PORTONE_STORE_ID` | PortOne V2 상점 식별자(Store ID) |
   | `PORTONE_KAKAO_CHANNEL_KEY` | 카카오페이 테스트 채널 키 |
   | `PORTONE_TOSS_CHANNEL_KEY` | 토스페이 테스트 채널 키 |
   | `PORTONE_API_SECRET` | 같은 상점의 PortOne V2 API Secret |

3. 백엔드를 시작하고 점주 계정으로 로그인한 뒤 [이용권 결제 화면](https://localhost:5173/billing)에서 결제사를 선택합니다. 실제 결제 전송 전에 PortOne 콘솔에서 해당 채널이 **테스트**인지 확인하고 결제사가 안내하는 테스트 수단을 사용합니다.

`PORTONE_API_SECRET`은 백엔드에만 설정합니다. Git, 프런트엔드 설정, 로그 및 캡처에 남기지 않습니다. `local`은 시작 시 PortOne 스키마를 적용합니다.

### Gemini API 연동 환경 설정

기본값은 `AI_ENABLED=false`입니다. API 키 없이도 발주 추천 수량과 기본 계산 근거를 확인할 수 있습니다. AI 설명까지 확인하려면 아래 설정을 적용합니다.

1. [Google AI Studio](https://aistudio.google.com/apikey)에서 개인 개발용 Gemini API 키를 발급합니다. 키는 로컬 `.env`에만 입력하고 Git, 프런트엔드 설정, 로그, 캡처에 남기지 않습니다.
2. 저장소 루트의 `.env`에서 아래 네 항목을 설정합니다. 기존 `.env`에 없는 항목은 추가합니다.

   | 환경변수 | 설정값 |
   |---|---|
   | `AI_ENABLED` | `true` |
   | `GEMINI_API_KEY` | 발급한 개인 개발용 키 |
   | `GEMINI_MODEL` | `gemini-3.5-flash-lite` |
   | `AI_TIMEOUT` | `10s` |

3. [백엔드 실행](#2-백엔드-실행) 절차에 따라 `.env`를 다시 불러와 시작합니다. **`local` 프로파일은 백엔드를 시작할 때마다 DB 스키마를 새로 생성합니다.**
4. 유효한 이용권이 있는 점주 계정으로 [발주 추천 API](docs/api-design.md#post-apistoresstoreidrecommendations)를 호출합니다. HTTP 201 응답의 `data.aiExplanation`에 설명이 표시되면 연동에 성공한 것입니다. Gemini 호출이 실패하면 이 값은 `null`이고 추천 수량과 기본 계산 근거는 유지됩니다.

### 로컬 액세스 JWT 유효 시간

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
