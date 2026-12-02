# Redis + JWT 기술 검증 결과

검증 기록일: 2026-12-02  
대상 프로젝트: `redis-jwt-poc` / `com.newtenco.redisjwtpoc`

## 1. 기술 검증 목적 및 범위

StockFlow에 Redis 기반 세션과 JWT를 적용할 수 있는지 확인하기 위해 다중 서버 인증, Refresh Token 회전, 브라우저 탭 간 갱신 조정, 로그아웃, 권한 회수, 미활동 만료 정책을 검증했다.

실제 StockFlow 서비스와 분리한 로컬 PoC이다. 관계형 DB, 실제 재고 처리, 실제 알림 시스템, 운영용 계정 관리, AWS 배포는 구현하지 않았다. 이 문서는 기존 코드와 보존된 결과를 정리한 것으로, 문서 작성 과정에서 테스트 재실행이나 서버 재시작을 하지 않았다.

### 검증 근거와 판정 기준

아래 경로는 **PoC 저장소 루트 기준**이다. 문서만 StockFlow로 옮긴 경우 원본 증빙과 소스는 별도의 PoC 체크아웃에서 확인해야 한다. 본문에 핵심 측정값을 포함해 문서 단독으로도 결과를 판단할 수 있도록 했다.

| 근거 | 보존 경로 | 사용한 내용 |
|---|---|---|
| E2 | `verification-results/2026-12-02-stage2/stage2-results.json` | 동일 AT의 A/B 인증, 변조·만료·세션 삭제 차단 |
| E3 | `verification-results/stage3-20261202-162430/summary.json`, `concurrency.json`, `checks.json` | 서버 동시 Refresh 30회, TTL·버전, 재사용 차단 |
| E3-R | `verification-results/stage3-20261202-164233/concurrency.json`, `checks.json` | 이후 서버 동시성 회귀 검증. E3와 합산하지 않음 |
| E4 | `verification-results/stage4-20261202-164331/summary.json`, `browser-results.json`, `audit-correlation.json` | 브라우저 20회, HTTP 이벤트와 서버 로그 대조 |
| E4-S | 같은 디렉터리의 `browser-sync-results.json` | 초기 동기화, 이전 메시지 거부, 탭 종료 후 동작 |
| E5 | `verification-results/stage5-final/results.json`, `summary.json` | 로그아웃, 점포·기능 권한 회수, STAFF 관리자 접근 차단 |
| E6 | `verification-results/stage6-final/results.json`, `summary.json`, `gradle.log`, `TEST-*.xml` | 활동 TTL 갱신, 자동 요청 중 만료, 최종 자동 테스트 |
| E6-L | `verification-results/stage6-2026-12-02T08-11-22-481Z/` | 활동·자동 요청 검증 서버 로그 |

`통과`는 기록된 HTTP 응답과 측정값이 기대 결과를 충족했다는 뜻이다. 코드 검토로만 확인한 경계 조건은 실행 검증과 구분한다. 단계별 결과는 당시 코드의 스냅샷이며, 최종 코드에서 모든 과거 반복 검증을 다시 실행한 것은 아니다.

## 2. 검증 환경

### 2.1 기술 및 버전

| 항목 | 확인한 버전 또는 설정 | 확인 근거 |
|---|---|---|
| Java | 21, 검증 실행 버전 `21.0.11` | Gradle toolchain, E6-L 시작 로그 |
| Spring Boot | `4.2.0` | `build.gradle`, 시작 로그 |
| Gradle | `9.9.3` | `gradle/wrapper/gradle-wrapper.properties` |
| Spring Security | `7.2.0` | 최종 빌드 JAR의 `BOOT-INF/lib` |
| Spring Data Redis | `4.2.0` | 최종 빌드 JAR의 `BOOT-INF/lib` |
| Redis 클라이언트 | Lettuce `7.8.0.RELEASE` | 최종 빌드 JAR의 `BOOT-INF/lib` |
| JJWT | `0.12.6` | `build.gradle` |
| Lombok | Spring Boot BOM 관리 버전 `1.18.48` | Gradle 의존성 선언과 보존된 Boot 4.2.0 BOM |
| Redis | `redis:7.4-alpine` 이미지 | `compose.yml`. 정확한 패치 버전은 보존 기록에 없음 |
| Nginx | 실제 실행 `1.30.8`, 이미지 `nginx:stable-alpine` | E4의 `nginx-final.log`, `compose.yml` |
| Node.js | 검증 환경 `22.15.0` | 실행 환경 확인 기록 |
| Playwright | 설치 버전 `1.65.2` | `package-lock.json` |
| Chromium | `159.0.8154.6` | E4 요약 |
| 호스트 | Windows / PowerShell 5.1 / Docker Compose | 실행 환경 및 스크립트. Docker 도구의 정확한 버전은 미기록 |

Docker 이미지 태그는 변경될 수 있다. 위 버전은 기록된 실행 또는 프로젝트 설정이며, 향후 같은 태그를 받아도 동일한 바이너리라는 의미는 아니다.

### 2.2 서버 구성

```text
동일 BrowserContext의 Tab 1 / Tab 2
               │ http://localhost:8080
               ▼
             Nginx
          ┌────┴────┐
          ▼         ▼
     Server A    Server B
       :8081       :8082
          └────┬────┘
               ▼
       공유 Redis :6379
```

- A/B는 같은 애플리케이션이며 `SERVER_ID=A/B`, `SERVER_PORT=8081/8082`로 구분한다.
- 두 서버는 같은 JWT 서명·검증 키와 Redis를 사용한다.
- Nginx는 Docker 컨테이너에서 `host.docker.internal:8081/8082`로 전달한다. 브라우저는 두 탭 모두 `http://localhost:8080`을 사용한다.
- Nginx의 `proxy_next_upstream off`로 Refresh 요청의 upstream 자동 재전송을 막았다.
- API의 `serverId`, `X-Server-Id`, `X-Request-Id`로 처리 서버와 요청을 확인한다. 서버 감사 로그에는 메서드·경로·상태·요청 ID만 기록하고 토큰 원문은 기록하지 않는다.
- Redis는 `127.0.0.1:6379`, Nginx는 `127.0.0.1:8080`으로 노출한다. 기존 Redis 데이터를 지우거나 컨테이너를 재생성하는 방식으로 검증하지 않았다.

### 2.3 가상 계정과 시간 설정

| 계정 | userId | username | password | role |
|---|---|---|---|---|
| 직원 | `staff-001` | `staff` | `test1234` | `STAFF` |
| 관리자 | `admin-001` | `admin` | `test1234` | `ADMIN` |

두 계정은 코드에 정의한 PoC 전용 가상 계정이다. 실제 계정 DB나 운영용 비밀번호 정책은 없다. 권한 검증 점포는 `STORE-001`, 기능은 `DASHBOARD_VIEW`, `FIELD_INPUT`이다.

| 구분 | 포트 | AT / 미활동 / 절대 만료 | 비고 |
|---|---|---|---|
| 기본 A/B | 8081 / 8082 | 10초 / 30초 / 300초 | 동일 Origin 브라우저, 로그아웃·권한 회수 |
| 동일 JWT 검증 | 18081 / 18082 | 10초 / 30초 / 300초 | 기존 실행 서버와 분리 |
| 서버 Refresh 동시성 | 19081 / 19082 | 10초 / 30초 / 300초 | 30회 동시 시작 |
| 절대 만료 검증용 D | 19084 | 10초 / 30초 / **3초** | 테스트에서 키를 남겨 절대 시각 검사만 분리 |
| 활동 갱신 검증 | 21081 | 10초 / 30초 / 300초 | 서버 ID `ACTIVITY` |
| 자동 요청 만료 검증 | 21082 | **4초 / 10초** / 300초 | 서버 ID `AUTO` |

Redis 장애 검증은 별도 서버가 연결되지 않는 포트 `6399`를 사용하도록 구성했다. 실제 Redis 컨테이너를 중단하지 않았다. 자동 테스트의 Redis 연결 불가 케이스도 같은 포트를 사용한다.

## 3. 인증 및 인가 설계

### 3.1 JWT와 Redis 세션 인증

로그인마다 UUID `sid`를 생성하고 Redis 세션을 저장한 뒤 AT와 RT를 발급한다. AT는 JJWT의 HS256으로 서명하며, `JWT_SECRET_BASE64`를 Base64 디코딩한 키가 최소 32바이트인지 검사한다. 두 서버의 키가 같아야 한다.

AT에는 `sub`(userId), `sid`, `jti`, `type=access`, `iat`, `exp`와 갱신 버전 `rv`를 담는다. 브라우저 응답에도 `refreshVersion`을 제공한다. 서버는 서명·알고리즘·필수 Claim·토큰 타입·만료를 확인하고, Redis의 `userId`와 `sub`, 세션 존재 여부, 절대 만료를 검증한다. 역할은 Redis 세션에서 읽어 SecurityContext에 저장한다.

Spring Security는 `STATELESS`이며 form login과 HTTP Basic을 사용하지 않는다. `/auth/login`, `/auth/refresh`, health, 기존 Redis 테스트 API, 테스트 페이지 리소스는 공개하고 보호 API는 인증을 요구한다. `/api/admin/**`에는 `ADMIN` 역할이 필요하다.

주요 응답은 다음과 같다.

| 상황 | HTTP / 오류 코드 | 브라우저 Refresh 여부 |
|---|---|---|
| AT 만료, Redis 세션은 유효 | 401 / `ACCESS_TOKEN_EXPIRED` | 사용자 요청 처리 중 갱신 가능 |
| 세션 삭제·만료·불일치 | 401 / `SESSION_INVALID` | 갱신하지 않음 |
| 잘못된 AT | 401 / `INVALID_ACCESS_TOKEN` | 갱신하지 않음 |
| 인증 없음 | 401 / `AUTHENTICATION_REQUIRED` | 갱신하지 않음 |
| RT 불일치·만료 | 401 / `REFRESH_REJECTED` | 자동 반복하지 않음 |
| 점포·기능·관리자 권한 부족 | 403 / `FORBIDDEN` | 갱신하지 않음 |
| Redis 접근 실패 | 503 / `AUTH_STORAGE_UNAVAILABLE` | 인증 우회·자동 갱신하지 않음 |

만료된 AT라도 서명과 Claim을 확인한 뒤 Redis 상태를 조회한다. 따라서 Redis 세션 만료와 AT 자연 만료를 구분하며, Redis 장애를 AT 만료로 숨기지 않는다. 초기 2단계의 장애 시 인증 401 기록은 당시 동작이고, 최종 코드는 장애를 503으로 구분한다.

### 3.2 Refresh Token과 Rotation

RT는 SecureRandom 32바이트를 Base64URL로 인코딩한 256비트 불투명 토큰이다. 원문은 Redis에 저장하지 않고 SHA-256의 64자리 16진수 해시만 저장한다.

`refresh_token`과 세션 선택용 `refresh_sid`를 각각 HttpOnly 쿠키로 전달한다. 두 쿠키는 `SameSite=Strict`, `Path=/auth`, Domain 미지정이며, `Secure`는 로컬 HTTP에서 false, HTTPS에서는 true로 설정하도록 분리했다. RT 원문을 JSON 응답에 중복 노출하지 않는다. 쿠키 Max-Age는 남은 세션 시간을 초 단위로 내림해 설정한다.

`POST /auth/refresh`는 쿠키의 sid와 RT 해시를 세션에 연결하여 검증한다. 브라우저가 `X-Session-Id`를 보낸 경우 쿠키 sid와 일치해야 한다. 만료된 Bearer 헤더가 붙어 있어도 Refresh는 자체 쿠키로 인증한다. 성공하면 새 AT·RT를 발급하고 RT는 Set-Cookie로 교체한다.

해시 비교·교체와 버전 증가는 `rotate-refresh.lua` 한 번으로 처리한다. 같은 RT의 동시 요청은 한 요청만 소비에 성공한다. 기존 RT 재사용은 거부하지만 정상 회전한 세션까지 폐기하지 않는다.

### 3.3 브라우저 두 탭 동기화

AT는 JavaScript 클로저 메모리와 일시적인 BroadcastChannel 메시지에서만 다룬다. RT는 HttpOnly 쿠키에 두며, 두 토큰 모두 localStorage·sessionStorage에 저장하지 않는다.

localStorage에는 `sid`, `generation`, `version`, `status`, `owner`만 담은 비밀이 아닌 조정 메타데이터를 저장한다. `redis-jwt-poc:auth-cookie`라는 Origin 단일 Web Lock을 로그인과 Refresh가 함께 사용한다. 같은 Origin의 쿠키가 로그인 세션 간에도 공유되기 때문에 로그인까지 직렬화한다.

보호 API에서 `ACCESS_TOKEN_EXPIRED`를 받았을 때의 처리 순서는 다음과 같다.

1. 같은 탭의 중복 호출은 진행 중인 갱신 Promise를 공유한다.
2. Web Lock 획득 후 sid·세대를 재확인한다.
3. 공유 버전이 이미 증가했다면 BroadcastChannel로 그 버전의 토큰을 확인한다. Refresh HTTP 요청은 보내지 않는다.
4. 아직 갱신되지 않았다면 상태를 `rotating`으로 기록하고 Refresh를 한 번 요청한다.
5. 성공 시 메모리 토큰과 `ready` 메타데이터의 버전을 **채널 전송 및 Lock 해제 전에** 갱신한다.
6. 각 탭은 원래 보호 API를 한 번만 재시도한다.

이 순서가 Lock 해제와 채널 전달 사이의 경합을 막는다. 단순히 Lock을 얻었다는 이유로 매번 Refresh하지 않는다. 채널 응답이 오지 않으면 3초 후 재로그인을 요구하며 두 번째 Refresh를 보내지 않는다. Lock 대기는 9초, HTTP 요청은 5초로 제한한다.

새 탭은 조정 메타데이터를 읽고 활성 탭에 상태를 요청한다. sid·세대·버전이 현재 메타데이터와 정확히 일치하는 상태만 채택하여 이전 로그인이나 지연된 메시지의 덮어쓰기를 막는다. 메타데이터만 남고 토큰을 가진 탭이 없으면 재로그인이 필요하다. Web Locks 또는 BroadcastChannel 미지원 환경에서는 기능을 비활성화하며 fallback은 구현하지 않았다. 페이지에는 자동 보호 API 폴링이나 자동 Refresh가 없다.

### 3.4 로그아웃과 권한 회수

- `POST /auth/logout`: 유효한 AT로 확인한 현재 sid의 Redis 세션을 DEL하고 두 쿠키를 같은 Path로 삭제한다.
- `DELETE /api/admin/users/{userId}/stores/{storeId}`: 점포 배정 Set에서 점포를 제거한다.
- `DELETE /api/admin/users/{userId}/stores/{storeId}/permissions/{permission}`: 기능 Set에서 해당 권한만 제거한다.
- `GET /api/stores/{storeId}/dashboard`: 점포 배정과 `DASHBOARD_VIEW`를 확인한다.
- `POST /api/stores/{storeId}/field-input`: 점포 배정과 `FIELD_INPUT`을 확인한다. 실제 재고 입력은 수행하지 않는다.

점포·기능 권한은 JWT에 고정하거나 로컬 캐시하지 않고 매 요청 Redis에서 읽는다. 권한 회수는 세션을 지우지 않으므로 로그인 상태를 유지하면서 다음 요청부터 403을 반환한다. 로그인·Refresh·애플리케이션 시작 시 권한을 자동 부여하지 않는다. 테스트 데이터 초기화는 검증 스크립트의 명시적인 Redis 명령으로만 수행한다.

DEL과 Rotation Lua는 Redis에서 순서대로 처리된다. DEL이 먼저면 Rotation은 실패하고, Rotation이 먼저라도 이후 DEL로 새 AT·RT가 의존하는 세션이 사라진다. 삭제 후 Refresh가 세션을 다시 만드는 경로는 없다. 이 경합은 코드로 검토했으며 별도 대규모 경합 테스트는 하지 않았다.

### 3.5 사용자 활동과 자동 요청

현재 활동 인정 대상은 **인증·권한 검증에 성공한 현장 입력 POST만**이다. 이 경로에서만 `recordActivity`를 호출한다. dashboard, `/api/me`, `/api/notifications`, Refresh에는 활동 갱신 호출이 없다. 요청 헤더나 클라이언트의 활동 주장으로 구분하지 않고 서버의 명시적인 경로로 구분한다.

`GET /api/notifications`는 인증된 사용자의 빈 알림 목록만 반환하는 모방 API이다. 실제 알림 데이터·폴링 서비스·WebSocket·SSE는 구현하지 않았다.

## 4. Redis 키 구조 및 TTL 정책

| 키 패턴 | 자료형 | 필드 또는 데이터 | TTL 정책 |
|---|---|---|---|
| `auth:session:{sid}` | Hash | 아래 7개 필드 | 초기 `min(미활동, 절대 유지 시간)`, 기본 30초 |
| `auth:stores:{userId}` | Set | 배정 점포 ID. 예: `STORE-001` | 자동 TTL 없음. 명시적으로 변경 |
| `auth:permissions:{userId}:{storeId}` | Set | `DASHBOARD_VIEW`, `FIELD_INPUT` | 자동 TTL 없음. 명시적으로 변경 |
| `poc:test` | String | 기존 연결 검사용 `Hello Redis` | 300초, 인증·권한과 무관 |

세션 Hash의 내용은 다음과 같다.

| 필드 | 내용 | 변경 시점 |
|---|---|---|
| `userId` | 계정 ID | 로그인 |
| `role` | `STAFF` 또는 `ADMIN` | 로그인 |
| `createdAt` | ISO-8601 로그인 시각 | 로그인 |
| `lastActivityAt` | ISO-8601 마지막 활동 시각 | 로그인, 허용된 사용자 활동 |
| `absoluteExpiresAt` | 로그인 시각 + 절대 유지 시간 | 로그인에만 설정 |
| `refreshTokenHash` | RT의 SHA-256 해시 | 로그인, 성공한 Rotation |
| `refreshVersion` | 0부터 시작하는 회전 버전 | 성공한 Rotation마다 1 증가 |

Redis에는 별도의 RT 인덱스 키를 만들지 않았다. sid 쿠키로 세션을 선택하고 그 세션의 RT 해시를 비교하므로, 로그인 세션과 RT를 같은 키의 수명으로 관리한다.

### 원자적 처리

- **로그인:** `MULTI/EXEC`으로 Hash 저장과 초기 만료 설정을 묶는다.
- **Rotation Lua:** 세션 존재, 양수 PTTL, 기존 RT 해시, 절대 만료 값, userId·role, Redis TIME, 버전의 정상 형식을 먼저 검사한 뒤 해시 교체와 `HINCRBY`를 수행한다. 시간 필드나 만료 시각은 변경하지 않는다. 손상된 버전으로 쓰기 도중 실패하지 않도록 정수 형식과 범위를 검사한다.
- **활동 Lua:** 세션 존재와 양수 PTTL, userId, 절대 만료 값의 일치, Redis TIME을 확인한 뒤 `lastActivityAt`과 `PEXPIREAT`를 변경한다. 새 만료 시각은 `min(Redis 현재 시각 + 미활동 시간, absoluteExpiresAt)`이다.
- ISO 시각의 epoch 변환은 Java에서 하되 Lua에서 원래 Redis 필드와 다시 비교해 변환 대상이 바뀌지 않았음을 확인한다. 삭제 확인과 쓰기 사이에는 다른 요청이 개입할 수 없다.

미활동 만료는 Redis 키 만료로, 절대 만료는 고정된 `absoluteExpiresAt` 검사로 적용한다. AT가 아직 유효해도 Redis 세션이 없으면 인증을 거부한다. 키가 남아 있어도 절대 만료가 지났다면 거부한다. 활동 갱신도 절대 만료를 이동시키지 않는다. 초기 세션 TTL 설정과 달리 활동 갱신은 절대 epoch 시각을 상한으로 직접 사용한다.

쿠키 Max-Age는 로그인·Refresh 응답에서만 설정한다. 현재 활동 API는 Redis TTL만 갱신하며 쿠키 수명은 재설정하지 않는다. 이 차이에 따른 실제 브라우저의 장시간 활동 흐름은 추가 검토 대상이다.

## 5. 필수 검증 시나리오 및 결과

### 5.1 동일 JWT를 이용한 A/B 인증

| 구분 | 내용 |
|---|---|
| 절차 | A 로그인 → 같은 AT로 A와 B의 `/api/me` 호출 |
| 기대 | 두 서버 모두 같은 사용자·sid를 인증 |
| 실제 | 로그인 200, A 200, B 200. 초기 Redis Hash TTL 29초 확인 |
| 판정 | **통과** |
| 근거 | E2의 `Same token accepted by A/B`, 세션 저장 검사 |

변조·만료 AT와 JWT 유효 중 삭제한 세션도 양쪽 서버에서 401로 차단했다. 이는 JWT 서명 검증만으로 인증을 허용하지 않는다는 근거이다.

### 5.2 두 서버의 동시 Refresh 요청

| 구분 | 내용 |
|---|---|
| 절차 | 같은 sid·RT로 두 작업자를 준비시킨 뒤 공통 게이트에서 A/B 요청 동시 출발, 30회 반복 |
| 기대 | 매회 200 한 건·401 한 건, 버전 +1, 새 AT 양쪽 인증, 만료 시각 유지 |
| 실제 | 30회 모두 기대 충족. 총 60요청 중 성공 30·거부 30, 매회 버전 0→1. 새 AT로 A/B 모두 200 |
| TTL | PTTL 감소량 264~300ms, 절대 Redis 만료 시각 변경 0회 |
| 판정 | **통과** |
| 근거 | E3의 `concurrency.json`, 요약. E3-R에서도 같은 30회 결과를 재확인했으나 합산하지 않음 |

서버는 중복 HTTP 요청을 받은 상태에서 하나만 성공시켰다. 브라우저가 HTTP 요청 자체를 하나로 만드는 검증과 구분한다.

### 5.3 브라우저 두 탭의 만료 요청과 한 번의 Refresh

| 구분 | 내용 |
|---|---|
| 절차 | 동일 BrowserContext 두 페이지 → 로그인 상태 동기화 → 두 탭 정상 API 확인 → AT 실제 만료 대기 → 최초 보호 요청을 네트워크 게이트에서 함께 출발 → 20회 반복 |
| 기대 | 최초 두 요청 모두 만료 401, Refresh HTTP 정확히 1건·성공 1건, 두 재시도 200, 버전 +1, Redis 만료 시각 유지 |
| 실제 | 최초 요청 40건 모두 `ACCESS_TOKEN_EXPIRED` 401, Refresh 20건 모두 200, 재시도 40건 모두 200 |
| 계측 | 화면 카운터가 아닌 Playwright request/response 이벤트 사용. Refresh 요청 ID 20개를 서버 감사 로그와 대조해 각각 정확히 1건 확인 |
| 서버 분산 | Refresh A 8건·B 12건, 보호 API 재시도 A 25건·B 15건 |
| TTL | PTTL 감소량 697~1,538ms, Redis 만료 시각 변경 0회 |
| 판정 | **통과** |
| 근거 | E4의 요약, 브라우저 원본 결과, 감사 로그 대조 |

모든 회차의 Refresh HTTP 건수는 1이고, 두 탭은 각각 최초 401 후 재시도 200이다. 아래는 회차별 처리 서버이다.

| 회차 | Refresh HTTP 건수 | Refresh 서버 | Tab 1 재시도 서버 | Tab 2 재시도 서버 |
|---:|---:|:---:|:---:|:---:|
| 1 | 1 | B | A | A |
| 2 | 1 | B | A | A |
| 3 | 1 | B | A | A |
| 4 | 1 | B | A | B |
| 5 | 1 | B | A | A |
| 6 | 1 | B | A | A |
| 7 | 1 | A | B | A |
| 8 | 1 | A | B | A |
| 9 | 1 | B | A | B |
| 10 | 1 | A | B | A |
| 11 | 1 | B | A | B |
| 12 | 1 | A | B | A |
| 13 | 1 | B | A | B |
| 14 | 1 | A | B | A |
| 15 | 1 | B | A | B |
| 16 | 1 | A | B | A |
| 17 | 1 | B | A | B |
| 18 | 1 | A | B | A |
| 19 | 1 | B | B | A |
| 20 | 1 | A | B | A |

4·8·12·16·20회에는 채널 메시지 750ms 지연을 주입했다. 모두 추가 Refresh 없이 통과했다. 별도 검증에서도 로그인 후 새로 연 탭의 초기 동기화, 실제 이전 버전 메시지 재전달 시 최신 버전 유지, 같은 탭 4개 요청의 Refresh 공유를 확인했다.

채널 유실은 약 3,020ms 후 대기를 종료했다. 갱신 소유 탭이 응답을 받기 전 종료되면 재로그인을 요구했고, `ready` 기록 후 메시지 전달 전에 소유 탭이 사라진 경우에도 약 3,027ms 후 종료하며 두 번째 Refresh를 보내지 않았다. 성공 응답 유실까지 정상 복구한 것으로 판정하지 않는다.

기록의 해석에 주의할 점은 다음과 같다. 필수 20회 실측은 첫 실행에서 완료했다. 이후 응답 유실 주입 도구의 쿠키 공유 영향으로 추가 시나리오가 실패하여 주입 방식을 수정하고 추가 시나리오를 다시 실행했다. E4의 `browser-first-attempt.json`과 재실행 결과를 모두 보존했으며, 같은 20회를 두 번 집계하지 않았다. 브라우저의 일부 오류 응답 검사는 주입 테스트이고 실제 Redis 장애 실행 검증과는 구분한다.

### 5.4 기존 RT 재사용 차단

| 구분 | 내용 |
|---|---|
| 절차 | 회전 전 RT를 보관하고 정상 회전 후 같은 RT로 다시 요청 |
| 기대 | 이전 RT 401, 정상 회전한 세션은 유지 |
| 실제 | 서버 검증에서 이전 RT 차단·새 RT 사용 성공. 브라우저 20회에서도 회차별 별도 재사용 요청이 모두 401 |
| 판정 | **통과** |
| 근거 | E3 `Old token is immediately rejected`, `Replay did not revoke...`; E4 회차별 `replayStatus` |

재사용 검사 요청은 독립 API 클라이언트로 보냈으며 5.3의 브라우저 Refresh HTTP 20건에 포함하지 않는다. RT 변조, AT의 RT 대입, 다른 sid, 삭제된 세션도 401로 차단했다.

### 5.5 로그아웃 후 다른 서버의 AT·RT 차단

| 구분 | 내용 |
|---|---|
| 절차 | A 로그인 → B 기존 AT 인증 → A 로그아웃 → B에서 기존 AT·RT 사용 |
| 기대 | 로그아웃 200, 쿠키 삭제, 이후 B의 AT·RT 모두 401. AT 자연 만료와 구분 |
| 실제 | B 사전 인증 200, A 로그아웃 200, B AT 401·RT 401, 쿠키 2개 삭제, 세션 키 없음 |
| 만료 구분 | 검사 종료 시 JWT 잔여 **9,211ms**. 자연 만료로 차단된 것이 아님 |
| 판정 | **통과** |
| 근거 | E5 `logout` 시나리오와 HTTP 목록 |

### 5.6 점포 배정 회수

| 구분 | 내용 |
|---|---|
| 절차 | 두 기능이 허용된 직원으로 로그인 → B 대시보드·현장 입력 호출 → ADMIN이 A에서 점포 배정 회수 → 같은 AT로 B 재호출 |
| 기대 | 두 기능 200→403, 로그인은 유지 |
| 실제 | 회수 전 200/200, 회수 API 200, 회수 후 403/403, B `/api/me` 200 |
| 판정 | **통과 — 토큰 재발급 없음** |
| 근거 | E5 `store-assignment-revoked` |

### 5.7 대시보드 권한만 회수

| 구분 | 내용 |
|---|---|
| 절차 | 점포 배정과 두 권한을 명시적으로 준비 → A에서 ADMIN이 `DASHBOARD_VIEW`만 회수 → 기존 AT로 B 호출 |
| 기대 | 대시보드 403, 현장 입력 200, 점포 배정 유지 |
| 실제 | 회수 전 200/200, 회수 API 200, 회수 후 403/200, 점포 Set 멤버 유지 |
| 판정 | **통과 — 토큰 재발급 없음** |
| 근거 | E5 `dashboard-only-revoked` |

STAFF로 점포·기능 권한 회수 API를 호출한 추가 필수 검사도 각각 403이었다. 로그인·Refresh가 권한 Set을 쓰지 않는 점은 코드로 확인했다. 회수 후 로그인·Refresh를 통한 권한 비복구 자체를 별도 HTTP 시나리오로 반복한 것은 아니다.

### 5.8 실제 사용자 활동 시 미활동 TTL 갱신

| 구분 | 내용 |
|---|---|
| 절차 | 21081에서 로그인 → 세션 측정 → 1.5초 대기 → 권한이 있는 현장 입력 호출 → 재측정 |
| 기대 | 200, PTTL과 `lastActivityAt` 갱신, 절대 만료 유지, 새 만료 시각이 절대 만료 이내 |
| 실제 | HTTP 200, 아래 측정값 확인. 새 만료 시각이 절대 만료 이내임을 검사 |
| 판정 | **통과** |
| 근거 | E6 `user-activity` |

| 측정 | 로그인 직후 | 활동 직전 | 활동 직후 |
|---|---|---|---|
| PTTL(ms) | 29,738 | **28,104** | **29,867** |
| Redis 만료 epoch(ms) | 1796199118890 | 1796199118890 | **1796199120843** |
| `lastActivityAt`(UTC) | 08:11:28.450286700Z | 08:11:28.450286700Z | **08:11:30.864935200Z** |
| `absoluteExpiresAt`(UTC) | 08:16:28.450286700Z | 동일 | 동일 |

시각의 날짜는 모두 2026-12-02이다. KST는 UTC에 9시간을 더한다. 절대 만료에 임박한 연장과 삭제 경합은 코드로 검토했으며 별도 경계·경합 실행 검증은 하지 않았다.

### 5.9 자동 알림 조회·Refresh 중 미활동 만료

| 구분 | 내용 |
|---|---|
| 절차 | 21082에서 새 로그인, AT 4초·미활동 10초 → 일정 간격 알림 조회 → 실제 AT 만료 401일 때 Refresh → 최초 미활동 만료 후 AT·RT 재사용 |
| 기대 | 자동 요청이 `lastActivityAt`·Redis 만료 시각을 바꾸지 않음. 세션 만료 후 JWT 잔여 시간이 있어도 AT·RT 401 |
| 실제 | 알림 조회 13회 중 200 11회·AT 만료 401 2회. Refresh 2회 모두 200. 활동 시각·만료 시각 변경 0회 |
| 만료 후 | AT 401 `SESSION_INVALID`, RT 401 `REFRESH_REJECTED`, PTTL -2(키 없음) |
| 만료 구분 | 최종 AT 검사 시작 시 JWT 잔여 **1,250ms**. Redis 세션 만료에 의한 차단 |
| 판정 | **통과** |
| 근거 | E6 `automatic-requests-idle-expiry`, `automaticRequests` |

| 지점 | PTTL(ms) | Redis 만료 epoch(ms) | `lastActivityAt`(UTC) |
|---|---:|---:|---|
| 로그인 직후 | 9,770 | 1796199101438 | 2026-12-02T08:11:31.098615100Z |
| 첫 알림 조회 후 | 9,581 | 동일 | 동일 |
| 1차 Refresh 직전 / 직후 | **6,220 / 6,071** | 동일 | 동일 |
| 2차 Refresh 직전 / 직후 | **2,210 / 2,065** | 동일 | 동일 |
| 마지막 유효 알림 조회 후 | 539 | 동일 | 동일 |
| 미활동 만료 후 | -2 | -2 | 키 없음 |

13회는 만료 전 자동 조회 루프의 요청 수이며, 만료 후 AT 차단 확인 요청은 별도이다. AT가 먼저 자연 만료한 두 시점에는 Redis 세션이 남아 있어 Refresh가 성공했다. 마지막에는 JWT가 남아 있어도 세션이 사라져 인증이 거부되었다.

## 6. 주요 검증 결과 요약

| 지표 | 채택 결과 | 근거 |
|---|---|---|
| 서버 동시 갱신 | 대표 **30회**, 성공 30·거부 30, 매회 1건씩 | E3 |
| 서버 동시성 회귀 | 별도 30회도 동일. 대표 수치에 합산하지 않음 | E3-R |
| 브라우저 두 탭 | **20회**, 실제 Refresh 요청 20·성공 20 | E4 |
| 두 탭 API 재시도 | **40건 모두 200** | E4 |
| 브라우저 요청·서버 로그 | 20/20 요청 ID가 각각 1건으로 일치 | E4 |
| 이전 RT 재사용 | 브라우저 회차별 별도 요청 **20건 모두 401** | E4 |
| 로그아웃 시 JWT 잔여 | **9,211ms**, 이후 B AT·RT 모두 401 | E5 |
| 점포 배정 회수 | 기능 200/200 → 403/403, 로그인 200 유지 | E5 |
| 대시보드 권한 회수 | 기능 200/200 → 403/200, 점포 배정 유지 | E5 |
| 실제 활동 전후 PTTL | **28,104 → 29,867ms**, 활동 시각 증가 | E6 |
| 자동 요청 | 알림 **13회**, Refresh **2회** | E6 |
| 자동 요청의 활동·만료 시각 변경 | 각각 **0회** | E6 |
| 미활동 만료 시 JWT 잔여 | **1,250ms**, AT·RT 모두 401 | E6 |
| 최종 자동 테스트 | 전체 1회 실행, **32개 통과 / 실패·오류 0** | E6 |

단계별 19개·26개·32개 테스트는 발전 과정의 같은 테스트 묶음을 포함한다. 이를 합산한 누적 통과 수를 제시하지 않는다. 최종 자동 테스트는 32개이며, 이전 단계의 모든 브라우저·서버 반복 검증을 최종 단계에서 재실행한 것은 아니다.

## 7. 검증 재현 방법

이 절의 명령은 재현을 위한 안내이다. 문서 작성 중 실행하지 않았다. 명령은 PoC 저장소 루트에서 PowerShell로 실행한다. Java 21, Docker Desktop/Compose, Node.js가 필요하다.

### 7.1 기본 Redis·A/B·Nginx 실행

Redis 데이터를 불필요하게 지우는 `FLUSHDB`, `FLUSHALL`, `docker compose down -v`는 사용하지 않는다.

```powershell
docker compose up -d redis
.\gradlew.bat bootJar

# 이 PowerShell 세션에서 실행할 A/B에 공통으로 전달할 키. 값은 출력하지 않는다.
$keyBytes = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($keyBytes) } finally { $rng.Dispose() }
$env:JWT_SECRET_BASE64 = [Convert]::ToBase64String($keyBytes)
$env:JWT_ACCESS_TOKEN_SECONDS = '10'
$env:REFRESH_COOKIE_SECURE = 'false'
$env:AUTH_TRUSTED_ORIGINS = 'http://localhost:8080,http://localhost:8081,http://localhost:8082'

$jar = (Resolve-Path '.\build\libs\redis-jwt-poc-0.0.1-SNAPSHOT.jar').Path
$serverA = Start-Process java -ArgumentList @('-jar', "`"$jar`"", '--server.port=8081', '--app.server-id=A') -WindowStyle Hidden -PassThru
$serverB = Start-Process java -ArgumentList @('-jar', "`"$jar`"", '--server.port=8082', '--app.server-id=B') -WindowStyle Hidden -PassThru

docker compose up -d --no-deps nginx
docker exec redis-jwt-poc-nginx nginx -t
```

위 명령으로 A/B를 시작하기 전에 8081/8082를 사용 중인 기존 PoC 프로세스를 종료해야 한다.

필요한 환경변수와 설정은 다음과 같다.

| 설정 | 용도·기본값 |
|---|---|
| `JWT_SECRET_BASE64` | 필수. A/B 공통, 디코딩 후 32바이트 이상 |
| `JWT_ACCESS_TOKEN_SECONDS` | AT 유효기간(초). 기본 10 |
| `SERVER_PORT`, `SERVER_ID` | 기본 8081, A. 위 명령은 CLI 인자로 명시 |
| `REFRESH_COOKIE_SECURE` | 로컬 HTTP false, HTTPS true |
| `AUTH_TRUSTED_ORIGINS` | Origin 완전 일치 허용 목록. Nginx의 8080 포함 |
| `--app.session.idle-seconds=30` | 미활동 시간 변경용 기존 설정 |
| `--app.session.absolute-seconds=300` | 절대 유지 시간 변경용 기존 설정 |

JWT 키를 서로 다른 PowerShell에서 각각 새로 생성하면 공유 키가 되지 않는다. 위와 같이 같은 부모 세션에서 두 서버를 시작하거나, IntelliJ 두 실행 구성에 같은 외부 키를 전달한다. 키를 소스·문서·로그에 저장하지 않는다.

### 7.2 현재 코드용 자동 검증 명령

```powershell
# 기존 자동 테스트: Redis가 실행 중이어야 함. 테스트용 Redis 장애 포트 6399는 비어 있어야 함.
.\gradlew.bat test bootJar

# 서버 측 동시 Rotation 검증: 자체적으로 19081~19084 서버 실행·종료
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Test-Stage3.ps1 -Iterations 30

# 브라우저 검증 도구 설치
npm ci
npx playwright install chromium

# A/B·Nginx 및 브라우저 20회와 추가 동기화 검증
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Test-Stage4.ps1 -Iterations 20 -RestartPocServers -KeepServers

# 실행 중인 최신 A/B(8081/8082)를 이용하는 로그아웃·권한 검증
node .\scripts\test-stage5.mjs

# 별도 21081/21082를 실행하고 종료하는 미활동 만료 검증
node .\scripts\test-stage6.mjs
```

`Test-Stage4.ps1`은 확인된 PoC의 8081/8082 프로세스를 재시작하고 최신 JAR를 실행한다. `-KeepServers`를 지정하지 않으면 검증용 백엔드를 종료한다. `test-stage4.mjs`를 단독 실행하면 A/B·Nginx가 이미 실행 중이어야 하며, 감사 로그 대조에 필요한 같은 실행의 A/B 로그도 증빙 디렉터리에 있어야 한다. 일반적인 재현에는 PowerShell 래퍼를 사용한다.

`test-stage5.mjs`는 `staff-001`의 지정된 두 권한 키를 명시적으로 초기화하고 회수한다. `test-stage6.mjs`는 검증에 필요한 점포 배정과 `FIELD_INPUT`을 SADD한다. 따라서 공유 운영 Redis가 아닌 PoC Redis에서 실행한다. 두 스크립트 모두 생성한 테스트 세션만 정리한다. A/B와 별도 포트가 다른 애플리케이션에 사용 중이지 않은지 먼저 확인한다.

현재 코드에서도 해당 동작을 확인할 수 있도록 보존한 명령이며, 이 문서 작성 시점에 명령 전체를 다시 실행해 통과를 주장하는 것은 아니다. 6단계에서는 기존 자동 테스트와 미활동 두 시나리오만 실행했다.

### 7.3 이전 단계 전용 스크립트와 수동 브라우저 절차

`scripts/Test-Stage2.ps1`은 원본을 보존한 이전 단계 전용 스크립트이다. Hash 필드 수 5개와 Redis 장애 시 인증 401을 고정 기대한다. 최종 구현은 Hash 7개, 장애 503이므로 현재 코드에 그대로 적용하면 해당 검사가 실패한다. 과거 결과를 수정하지 않았으며 최종 회귀 판단에는 최종 자동 테스트와 이후 스크립트를 사용한다.

수동 브라우저 확인은 다음 순서로 한다.

1. Nginx를 통해 `http://localhost:8080`을 열고 가상 STAFF 로그인 버튼을 누른다.
2. 같은 주소를 같은 브라우저의 새 탭으로 열어 sid·버전·만료 시각 동기화를 확인한다.
3. 두 탭에서 보호 API를 호출해 200과 처리 서버를 확인한다.
4. 표시된 AT 만료 시각 이후 두 탭에서 보호 API를 호출한다.
5. 각 탭의 갱신·대기·생략·재시도 로그를 확인한다. 토큰 원문은 화면에 표시되지 않는다.

사람의 버튼 클릭만으로 두 최초 요청의 동시 시작이나 전체 탭 HTTP 건수 1회를 증명하지 않는다. 정량 판정은 Playwright가 최초 네트워크 요청들을 공통 게이트에서 함께 출발시키고 request/response 이벤트를 집계하는 절차를 사용한다. 테스트에는 시간 초과 시 순차 실행으로 대체하는 경로가 없으며 게이트 시간 초과는 실패로 처리한다. HAR나 전체 네트워크 trace는 토큰·쿠키 원문을 포함할 수 있어 보존하지 않았다.

## 8. StockFlow 적용 시 고려사항

| 항목 | PoC에서 확인한 사실 | 실제 서비스에 필요한 검토 |
|---|---|---|
| DB와 권한 동기화 | Redis의 최신 점포·기능 Set으로 다음 요청 차단 | DB를 원본으로 둘 때 변경 반영, 실패 재처리, 정합성 복구, 점포 재배정 시 잔여 기능 권한 처리. 현재 두 Set 확인은 별도 명령이므로 진행 중 요청까지 원자적으로 취소하는 것은 아님 |
| 실제 계정 정책 | STAFF·ADMIN 가상 계정 및 역할 분리 | 계정 DB, 비밀번호 해시, 잠금·탈퇴, MFA, 로그인 제한, 관리자 감사 및 역할 변경 정책 |
| HTTPS·쿠키 | HttpOnly·Strict·Path 및 Secure 설정 분리 | 실제 TLS 경로·프록시 신뢰·도메인 설계. Secure=true 헤더는 확인했지만 실제 HTTPS 브라우저 환경은 미검증 |
| 쿠키와 활동 TTL | 활동은 Redis TTL만 연장, 로그인·Refresh만 쿠키 Max-Age 재설정 | 활동으로 서버 세션이 연장되어도 기존 RT 쿠키가 먼저 만료할 수 있음. 브라우저 장시간 활동 시 쿠키 수명 갱신 정책과 사용자 경험 검증 필요. 초 단위 내림으로 마지막 1초 미만이 일찍 종료될 수 있음 |
| CSRF | Refresh·로그아웃은 전용 헤더와 Origin 검사, 로그인에도 Origin 검사 | 실제 프런트 Origin과 CORS를 엄격히 맞추고 임의 Origin 허용 금지. 현재 Origin 없는 CLI 요청은 허용하며 전용 헤더 값 자체는 비밀 토큰이 아님. XSS 방어를 대신하지 않음 |
| Redis 장애·운영 | 장애 시 503, 인증 우회 없음 | 장애 복구, 타임아웃, HA·failover, 백업·지속성, 세션 상실 시 재로그인 정책. Compose에는 명시적인 영속 볼륨·운영 HA 구성이 없음 |
| 키 관리 | 외부 공유 키, HS256 | Secret 관리, 키 교체·유예 검증, 접근 통제. PoC는 키 순환·다중 키 검증 미구현 |
| RT 재사용 | 이전 RT 거부, 정상 회전한 세션은 폐기하지 않음 | 정상 동시 요청이 세션을 강제 종료시키는 위험은 줄지만, 탈취자가 먼저 성공한 경우 자동 폐기하지 않음. 재사용 감지·토큰 계보·세션 폐기 정책 별도 결정 |
| 응답 유실·탭 종료 | 불확실한 갱신은 재전송 없이 제한 시간 후 재로그인 | 응답 유실 복구 또는 멱등 처리 필요성 검토. PoC는 정확히 한 번의 요청 조정과 실패 종료를 검증했으며 모든 장애에서 로그인 유지까지 보장하지 않음 |
| Web Locks 지원 | Chromium 실측, 미지원 시 기능 비활성화 | 대상 브라우저·모바일·백그라운드 탭·절전 환경 검증. 검증되지 않은 fallback은 없음 |
| 탭 상태와 저장소 | 토큰은 메모리, 비밀이 아닌 메타데이터만 저장 | 저장소 접근 차단·XSS·악성 동일 Origin 코드·프로세스 종료 검토. 활성 토큰 보유 탭이 없으면 메타데이터만으로 복구할 수 없음 |
| 사용자 활동 범위 | 허용된 현장 입력 POST만 TTL 갱신 | 실제 화면 조작 중 어떤 요청을 활동으로 인정할지 합의. 대시보드·알림·상태 조회는 현재 연장하지 않음. 시간 기준을 위해 서버·Redis 시계 동기화도 관리 |
| 로그아웃 | 유효한 AT로 현재 세션 삭제, 다른 서버 AT·RT 차단 | AT가 만료된 상태의 로그아웃 UX, 진행 중 응답의 쿠키 덮어쓰기, 탭 UI 상태 전파 정책. 현재 브라우저 페이지에는 로그아웃 UI·동기화 추가 없음 |
| 절대 만료·삭제 경합 | 로그인·인증·Rotation에서 절대 만료 확인, 활동 Lua의 절대 상한과 미복구 구조 검토 | 6단계 활동 갱신의 절대 경계·삭제 동시성 스트레스는 미실행. 대규모 요청의 처리량·지연·부하도 미검증 |

서비스 적용 시 Redis 조회를 캐시로 바꾸거나 권한을 JWT에 고정하면 즉시 회수라는 이번 검증의 전제가 달라진다. 운영 인증 시스템의 완성도나 장애 복구 수준을 이 PoC의 통과 결과로 대신 판단해서는 안 된다.

## 9. 최종 결론

| 최초 필수 완료 조건 | 충족 여부 | 판정 근거 |
|---|---|---|
| 동일 JWT로 A/B 인증 | 충족 | 동일 AT로 양쪽 200 |
| 두 서버의 동시 Refresh 원자적 처리 | 충족 | 대표 30회 모두 1성공·1거부, 버전 +1 |
| 동일 브라우저 두 탭의 중복 Refresh 방지 | 충족 | 20회 모두 실제 Refresh HTTP 1건 |
| 두 탭 원래 보호 API 재시도 성공 | 충족 | 40건 모두 200 |
| 기존 RT 재사용 차단 | 충족 | 회차별 이전 RT 401, 정상 회전 세션 유지 |
| A 로그아웃 후 B의 기존 AT·RT 차단 | 충족 | JWT 9,211ms 잔여 상태에서 모두 401 |
| 점포 배정 회수 즉시 반영 | 충족 | 기존 AT로 두 기능 403, 로그인 유지 |
| 대시보드 권한만 회수 | 충족 | 대시보드 403·현장 입력 200·점포 배정 유지 |
| STAFF의 관리자 API 차단 | 충족 | 점포·기능 회수 모두 403 |
| 실제 사용자 활동의 미활동 TTL 갱신 | 충족 | 현장 입력 후 PTTL·활동 시각 갱신, 절대 만료 유지 |
| 자동 알림·Refresh의 TTL 연장 방지 | 충족 | 알림 13회·Refresh 2회 중 활동·만료 시각 변경 0회 |
| 미활동 만료 후 AT·RT 차단 | 충족 | JWT 1,250ms 잔여 상태에서 모두 401 |

필수 기술 검증 조건은 기록된 PoC 범위에서 모두 충족했다. StockFlow에는 공유 Redis 세션, 원자적 RT 회전, 서버 기준 최신 권한 검사, 사용자 활동 경로 분리라는 구조를 적용할 수 있다. 실제 도입은 8절의 계정·DB 정합성·쿠키 수명·운영 장애 정책을 결정하고 서비스 환경에서 검증하는 것을 전제로 한다.

### PoC 원본 저장소 및 검증 자료

- 원본 저장소: https://github.com/JinwooLeeDev/redis-jwt-poc
- 최종 검증 대상 커밋: `01fe707228d56a118fef2e8307a9d49bff357270`
- 검증 증빙 자료: [verification-results/](https://github.com/JinwooLeeDev/redis-jwt-poc/tree/01fe707228d56a118fef2e8307a9d49bff357270/verification-results)
- 검증 재현 스크립트: [scripts/](https://github.com/JinwooLeeDev/redis-jwt-poc/tree/01fe707228d56a118fef2e8307a9d49bff357270/scripts)