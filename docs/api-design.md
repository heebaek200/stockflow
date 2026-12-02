# REST API 계약서

## 전송과 책임

| 영역 | 공통 계약 |
|---|---|
| 프런트엔드 | 아래 접근 규칙에 맞춰 화면과 요청을 연결한다. `data`를 읽고 실패는 HTTP 상태와 `code`로 분기한다. `errors[].field`는 같은 입력 경로에 연결한다. |
| 백엔드 | 요청 타입·권한·업무 제약을 검사하고 아래 필드와 상태만 공개한다. 요청 범위의 권한과 이용권을 매번 확인한다. |
| 전송 | 화면과 API는 동일 출처다. JSON 본문 요청과 응답은 `application/json`을 사용한다. 일반 보호 API에는 `Authorization: Bearer <token>`을 사용한다. |
| 인증 | 액세스 JWT는 메모리에 보관하며 유효 시간은 15분이다. 갱신 토큰은 `HttpOnly`, `Secure`, `SameSite` 쿠키에 두고 갱신 시 교체한다. 갱신·로그아웃은 동일 출처를 확인한다. |
| 로그인 유효성 | 두 AWS 서버는 동일 검증 키 집합과 Redis를 사용한다. 직전 키는 기존 토큰 만료까지 검증에 사용한다. 3시간 미활동 시 만료한다. 갱신과 자동 알림 조회는 활동 시간을 갱신하지 않는다. 여러 탭의 동시 갱신은 한 번만 호출한다. 로그아웃은 해당 로그인을 무효화한다. |

<a id="인증과-요청-보호"></a>

### 접근 규칙

| 표기 | 적용 대상 |
|---|---|
| 공개 / 인증 | 공개 요청은 로그인 없이 호출한다. 인증 요청은 유효한 JWT를 사용한다. |
| 점주 / 점포 / 대시보드 | 점주는 소유 데이터를 사용한다. 점포는 소유 점주와 유효한 이용권의 소속 점원이다. 대시보드는 점주 또는 해당 점포의 대시보드 권한이 있는 소속 점원이다. |
| 설정 점주 | 현재 유효한 이용권을 가졌거나 첫 이용권 획득 전인 점주다. 허용되는 설정은 점포 등록·수정, 품목, 초기 재고, 추천·알림, 체크리스트 확인이다. |
| 운영 점주 / 운영 점포 | 해당 역할과 범위에 유효한 이용권이 필요하다. 정정 권한 점원도 이 조건에 더해 실입고 정정 권한을 확인한다. |
| 점원 본인 / 현재 로그인 | 점원 본인은 자기 로그인 정보로 처리한다. 로그아웃 대상은 유효한 JWT 또는 갱신 쿠키로 식별한다. |
| 갱신 쿠키 / 소셜 가입 쿠키 | 갱신은 갱신 쿠키, 소셜 가입 완료는 브라우저의 일회성 가입 상태 쿠키를 사용한다. |

## 공통 응답

| 필드 | JSON 타입 | 의미 |
|---|---|---|
| `status` | 정수 | 실제 HTTP 상태 |
| `code` | 문자열 | 성공 `SUCCESS`, 실패는 아래 공개 오류 코드 |
| `message` | 문자열 | 공개 메시지 |
| `data` | 객체 또는 null | 성공 스키마는 엔드포인트 표, 실패는 null |
| `errors` | 배열 | 입력 오류의 `{field, code, message}` 문자열 객체 배열. 기타 응답은 빈 배열 |
| `traceId` | 문자열 | 요청 추적 식별자 |

`errors[].field`는 `items[0].quantity`처럼 요청 경로를 사용한다. 필드 코드는 `REQUIRED`, `INVALID_FORMAT`, `OUT_OF_RANGE`, `INVALID_VALUE`다. `204`, `304`, HEAD와 OAuth 리다이렉트는 본문 없이 반환한다. 파일 다운로드·스트리밍·외부 전용 API에는 각 계약의 규격을 적용한다.

### 오류 처리

각 엔드포인트의 실패 코드 표를 따른다. JSON 오류 응답은 [공통 응답](#공통-응답)의 필드를 사용하며 `data`는 null이다. `errors`는 필드 오류가 있을 때만 그 내용을 담는다. 성공 또는 실패에 `Location`이나 쿠키가 필요하면 해당 엔드포인트의 표에 명시한다.

## 이력 목록 공통 조회

| 항목 | 규칙 |
|---|---|
| 페이지 | 기본 첫 페이지 0, 기본 20건, 허용 1~100건. 결과가 없으면 빈 배열 |
| 날짜·품목 필터 | 한국 업무일 기준으로 시작일과 종료일을 모두 포함한다. 시작일이 종료일보다 늦으면 `400 VALIDATION_FAILED`다. 품목이 들어 있는 기록을 조회한다. |
| 이력 정렬 | 기록 시각 내림차순, 같은 시각이면 ID 내림차순. 발주는 발주일을 사용한다. |
| 월별 조회 | 시작 월과 종료 월을 함께 지정한다. 모두 생략하면 이번 달 포함 최근 6개월이다. 과거 월부터 반환한다. |

## 가입·인증

- 점주 직접 가입은 코드 확인 후 제출한다. 확인 코드는 5분 유효, 최대 5회 입력이다. 이메일별 재발송 간격은 60초이며 재발송하면 이전 코드를 폐기한다. `429`의 `Retry-After`는 남은 초다. 확인 토큰은 이메일과 연결하고 가입 성공 시 한 번만 소모한다. 직접 가입 이메일의 중복만 `OWNER_EMAIL_DUPLICATE`를 반환한다.
- 로그인 실패는 일치하지 않는 자격 증명·삭제 계정에 동일한 `INVALID_CREDENTIALS`를 반환한다. 로그인·갱신 응답은 `Cache-Control: no-store`를 설정한다. `data.entitlementActive`는 현재 활성 여부이며 점주 계정의 `entitlementState`는 획득 기록 유무와 현재 활성 여부로 구분한다.
- 소셜 시작은 제공자 인증 주소로 이동한다. 콜백은 동일 브라우저의 일회성 `state`와 `code` 또는 `error`를 처리한다. `Location`은 `/login?social=success`, `cancelled`, `failed`, `email_required` 중 하나다. 성공 시 갱신 쿠키를 사용해 액세스 JWT를 받고, 이메일 누락 시 서버의 브라우저 연결 가입 상태와 확인 토큰으로 가입을 마친다. URL에는 제공자 인증 코드·토큰·내부 오류를 포함하지 않는다.

| 제공자 | 서버 검증과 계정 식별 | 취소·실패 |
|---|---|---|
| 네이버 | 등록 정보에서 이메일과 이름 제공을 요청한다. `code`와 `state`로 서버에서 토큰을 교환하고 프로필 `response.id`로 계정을 찾는다. 최초 등록에는 `response.email`, `response.name`을 사용한다. | 유효한 `state`와 `error=access_denied`를 받으면 `cancelled`, 공급자의 다른 오류나 프로필 검증 실패는 `failed`다. [네이버 로그인 API](https://developers.naver.com/docs/login/api/api.md) · [프로필 조회](https://developers.naver.com/docs/login/devguide/devguide.md) |
| Google | `openid email profile`을 요청한다. 서버에서 코드 교환 후 ID 토큰의 서명, 발급자, 대상, 만료, `nonce`를 확인하고 `sub`로 계정을 찾는다. 최초 등록에 사용하는 이메일은 `email_verified=true`인 값이다. | 유효한 `state`와 `error=access_denied`는 `cancelled`, 다른 오류나 ID 토큰 검증 실패는 `failed`다. [Google OpenID Connect](https://developers.google.com/identity/openid-connect/openid-connect) |

`state`가 누락·불일치·재사용되거나 `code`와 `error`가 동시에 오면 `failed`다. 이미 등록된 소셜 계정은 해당 식별자로 로그인하고 기존 알림 주소를 유지한다. 신규 계정에서 이메일을 사용할 수 없으면 `email_required`로 이동해 StockFlow 이메일 확인을 완료한다. 이름을 제공받지 못했으면 표시 이름 `점주`를 사용한다.

<a id="post-api-auth-owners-email-verifications"></a>

### `POST /api/auth/owners/email-verifications`

기능 ACC-001 · 접근 로그인 없이 호출.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `email` | 문자열 | 필수 | 유효한 이메일 형식 · 최대 254자 · 점주 이메일 주소 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 202 | 정수 | 필수 | 발송 요청 접수 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.verificationId` | 문자열 | 필수 | 비어 있지 않은 토큰 · 확인 코드 발송 시도 식별자 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 429 | `EMAIL_VERIFICATION_COOLDOWN` | 같은 이메일에 60초 안에 코드를 재발송함. `Retry-After` 헤더는 남은 초 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-auth-owners-email-verifications-verificationid-confirm"></a>

### `POST /api/auth/owners/email-verifications/{verificationId}/confirm`

기능 ACC-001 · 접근 로그인 없이 호출.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 경로 | `verificationId` | 문자열 | 필수 | 비어 있지 않은 토큰 · 확인 코드 발송 시도 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `code` | 문자열 | 필수 | 숫자 6자리 · 이메일로 받은 확인 코드 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.verificationToken` | 문자열 | 필수 | 비어 있지 않은 토큰 · 확인한 이메일에 연결된 가입용 일회성 토큰 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 400 | `EMAIL_VERIFICATION_INVALID` | 코드 또는 확인 증명이 누락·불일치·만료·사용 완료 상태이거나 시도 횟수를 초과함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-auth-owners-signup"></a>

### `POST /api/auth/owners/signup`

기능 ACC-001 · 접근 로그인 없이 호출.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `email` | 문자열 | 필수 | 유효한 이메일 형식 · 최대 254자 · 점주 이메일 주소 |
| 요청 본문 | `displayName` | 문자열 | 필수 | 1~100자 · 계정 표시 이름 |
| 요청 본문 | `password` | 문자열 | 필수 | 비어 있지 않은 비밀번호 · 입력한 비밀번호 |
| 요청 본문 | `verificationToken` | 문자열 | 필수 | 비어 있지 않은 토큰 · 확인한 이메일에 연결된 가입용 일회성 토큰 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.accountId` | 정수 | 필수 | 64비트 양의 정수 · 로그인 또는 가입 계정 식별자 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 400 | `EMAIL_VERIFICATION_INVALID` | 코드 또는 확인 증명이 누락·불일치·만료·사용 완료 상태이거나 시도 횟수를 초과함 |
| 409 | `OWNER_EMAIL_DUPLICATE` | 이메일을 사용하는 직접 가입 점주 계정이 이미 있음 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-auth-owners-login"></a>

### `POST /api/auth/owners/login`

기능 ACC-001 · 접근 로그인 없이 호출.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `email` | 문자열 | 필수 | 유효한 이메일 형식 · 최대 254자 · 점주 이메일 주소 |
| 요청 본문 | `password` | 문자열 | 필수 | 비어 있지 않은 비밀번호 · 입력한 비밀번호 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 헤더 | `Set-Cookie` | 문자열 | 조건에 따름 | 갱신 토큰 쿠키를 설정한다. 갱신 요청이면 기존 값을 교체한다. |
| 응답 헤더 | `Cache-Control` | 문자열 | 필수 | `no-store` |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · `expiresIn`은 초이며 기본 900. |
| 응답 본문 | `data.accessToken` | 문자열 | 필수 | 비어 있지 않은 토큰 · 서비스 액세스 JWT |
| 응답 본문 | `data.expiresIn` | 정수 | 필수 | 64비트 양의 정수 · 액세스 JWT 유효 시간. 900초 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `INVALID_CREDENTIALS` | 로그인 정보가 일치하지 않거나 계정이 삭제됨 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-auth-staff-login"></a>

### `POST /api/auth/staff/login`

기능 ACC-002 · 접근 로그인 없이 호출.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `loginId` | 문자열 | 필수 | 1~64자 · 점원 로그인 ID |
| 요청 본문 | `password` | 문자열 | 필수 | 비어 있지 않은 비밀번호 · 입력한 비밀번호 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 헤더 | `Set-Cookie` | 문자열 | 조건에 따름 | 갱신 토큰 쿠키를 설정한다. 갱신 요청이면 기존 값을 교체한다. |
| 응답 헤더 | `Cache-Control` | 문자열 | 필수 | `no-store` |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · `expiresIn`은 초이며 기본 900. |
| 응답 본문 | `data.accessToken` | 문자열 | 필수 | 비어 있지 않은 토큰 · 서비스 액세스 JWT |
| 응답 본문 | `data.expiresIn` | 정수 | 필수 | 64비트 양의 정수 · 액세스 JWT 유효 시간. 900초 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `INVALID_CREDENTIALS` | 로그인 정보가 일치하지 않거나 계정이 삭제됨 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-auth-me"></a>

### `GET /api/auth/me`

기능 ACC-001 · ACC-002 · 접근 유효한 액세스 JWT가 있는 점주 또는 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · 해당하는 역할의 문맥만 채운다. |
| 응답 본문 | `data.accountId` | 정수 | 필수 | 64비트 양의 정수 · 로그인 또는 가입 계정 식별자 |
| 응답 본문 | `data.role` | 문자열 | 필수 | `OWNER`, `STAFF` · 로그인 계정의 역할 |
| 응답 본문 | `data.displayName` | 문자열 | 필수 | 1~100자 · 계정 표시 이름 |
| 응답 본문 | `data.entitlementActive` | 불리언 | 필수 | true 또는 false · 현재 유효한 이용권 여부 |
| 응답 본문 | `data.ownerContext` | 객체 | 필수 · null 허용 | 점주 문맥. 점원 로그인에서는 null |
| 응답 본문 | `data.ownerContext.onboardingComplete` | 불리언 | 필수 · `data.ownerContext`이 있는 경우 | true 또는 false · 첫 설정 체크리스트 완료 여부 |
| 응답 본문 | `data.ownerContext.activeStoreIds` | 정수 배열 | 필수 · `data.ownerContext`이 있는 경우 | 64비트 양의 정수 · 해당 점주의 활성 점포 식별자 목록 |
| 응답 본문 | `data.ownerContext.entitlementState` | 문자열 | 필수 · `data.ownerContext`이 있는 경우 | `NOT_PURCHASED`, `ACTIVE`, `INACTIVE` · 점주 이용권 상태 |
| 응답 본문 | `data.staffContext` | 객체 | 필수 · null 허용 | 점원 문맥. 점주 로그인에서는 null |
| 응답 본문 | `data.staffContext.storeId` | 정수 | 필수 · `data.staffContext`이 있는 경우 | 64비트 양의 정수 · 대상 점포 식별자 |
| 응답 본문 | `data.staffContext.canViewDashboard` | 불리언 | 필수 · `data.staffContext`이 있는 경우 | true 또는 false · 대시보드 조회 허용 여부 |
| 응답 본문 | `data.staffContext.canCorrectReceipt` | 불리언 | 필수 · `data.staffContext`이 있는 경우 | true 또는 false · 실입고 정정 허용 여부 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-auth-refresh"></a>

### `POST /api/auth/refresh`

기능 ACC-001 · ACC-002 · 접근 갱신 쿠키를 받은 브라우저.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Origin` | 문자열 | 필수 | StockFlow 화면과 같은 출처 |
| 쿠키 | 갱신 토큰 | 문자열 | 필수 | 로그인 때 받은 브라우저 쿠키 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 헤더 | `Set-Cookie` | 문자열 | 조건에 따름 | 갱신 토큰 쿠키를 설정한다. 갱신 요청이면 기존 값을 교체한다. |
| 응답 헤더 | `Cache-Control` | 문자열 | 필수 | `no-store` |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · `expiresIn`은 초이며 기본 900. |
| 응답 본문 | `data.accessToken` | 문자열 | 필수 | 비어 있지 않은 토큰 · 서비스 액세스 JWT |
| 응답 본문 | `data.expiresIn` | 정수 | 필수 | 64비트 양의 정수 · 액세스 JWT 유효 시간. 900초 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-auth-logout"></a>

### `POST /api/auth/logout`

기능 ACC-001 · ACC-002 · 접근 유효한 액세스 JWT 또는 갱신 쿠키로 확인한 현재 로그인.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 갱신 쿠키가 없으면 필수 | `Bearer <accessToken>` |
| 요청 헤더 | `Origin` | 문자열 | 필수 | StockFlow 화면과 같은 출처 |
| 쿠키 | 갱신 토큰 | 문자열 | 유효한 액세스 토큰이 없으면 필수 | 로그인 때 받은 브라우저 쿠키 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 204 | 정수 | 필수 | 처리 완료 · 본문 없음 |
| 응답 헤더 | `Set-Cookie` | 문자열 | 조건에 따름 | 현재 로그인 갱신 토큰 쿠키를 만료시킨다. |
| 응답 본문 | 없음 | — | — | JSON 본문을 반환하지 않는다. |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-auth-social-provider-start"></a>

### `GET /api/auth/social/{provider}/start`

기능 ACC-001 · 접근 로그인 없이 호출.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 경로 | `provider` | 문자열 | 필수 | `naver`, `google` · 사용하는 외부 제공자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 302 | 정수 | 필수 | 제공자 인증 화면으로 이동 · 본문 없음 |
| 응답 헤더 | `Location` | 문자열 | 필수 | 선택한 제공자의 인증 화면 주소 |
| 응답 본문 | 없음 | — | — | JSON 본문을 반환하지 않는다. |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-auth-social-provider-callback"></a>

### `GET /api/auth/social/{provider}/callback`

기능 ACC-001 · 접근 로그인 없이 호출.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 쿠키 | 소셜 로그인 시작 상태 | 문자열 | 필수 | 같은 브라우저에서 만든 일회성 요청 상태 |
| 경로 | `provider` | 문자열 | 필수 | `naver`, `google` · 사용하는 외부 제공자 |
| 쿼리 | `state` | 문자열 | 필수 | 비어 있지 않은 토큰 · 같은 브라우저에서 발급한 일회성 OAuth 상태값 |
| 쿼리 | `code` | 문자열 | 선택 | 비어 있지 않은 토큰 · 공급자가 반환한 인증 코드. 오류와 동시에 보낼 수 없음 |
| 쿼리 | `error` | 문자열 | 선택 | 비어 있지 않은 문자열 · 공급자의 콜백 오류 코드 |
| 쿼리 | `error_description` | 문자열 | 선택 | 비어 있지 않은 문자열 · 공급자가 전달한 오류 설명 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 303 | 정수 | 필수 | 서비스 로그인 화면으로 이동 · 본문 없음 |
| 응답 헤더 | `Set-Cookie` | 문자열 | 조건에 따름 | 로그인 성공에는 갱신 토큰, 이메일이 누락된 신규 가입에는 일회성 가입 상태를 설정한다. |
| 응답 헤더 | `Location` | 문자열 | 필수 | `/login?social=success`, `/login?social=cancelled`, `/login?social=failed`, `/login?social=email_required` 중 하나 |
| 응답 본문 | 없음 | — | — | JSON 본문을 반환하지 않는다. |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 303 | — | 소셜 인증 실패는 `social=failed`, 사용자 취소는 `social=cancelled`로 이동한다. JSON 오류 본문은 없다. |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-auth-social-complete"></a>

### `POST /api/auth/social/complete`

기능 ACC-001 · 접근 일회성 소셜 가입 상태 쿠키를 받은 브라우저.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 쿠키 | 소셜 가입 상태 | 문자열 | 필수 | 이메일 누락 반환 단계에서 발급된 일회성 쿠키 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `email` | 문자열 | 필수 | 유효한 이메일 형식 · 최대 254자 · 점주 이메일 주소 |
| 요청 본문 | `verificationToken` | 문자열 | 필수 | 비어 있지 않은 토큰 · 확인한 이메일에 연결된 가입용 일회성 토큰 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 헤더 | `Set-Cookie` | 문자열 | 조건에 따름 | 갱신 토큰 쿠키를 설정한다. 갱신 요청이면 기존 값을 교체한다. |
| 응답 헤더 | `Cache-Control` | 문자열 | 필수 | `no-store` |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · `expiresIn`은 초이며 기본 900. |
| 응답 본문 | `data.accessToken` | 문자열 | 필수 | 비어 있지 않은 토큰 · 서비스 액세스 JWT |
| 응답 본문 | `data.expiresIn` | 정수 | 필수 | 64비트 양의 정수 · 액세스 JWT 유효 시간. 900초 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 400 | `EMAIL_VERIFICATION_INVALID` | 코드 또는 확인 증명이 누락·불일치·만료·사용 완료 상태이거나 시도 횟수를 초과함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

## 점원 관리

- 목록은 본인이 만든 삭제되지 않은 점원을 ID 내림차순으로 반환한다. `storeId`는 소유 점포만 허용한다. 회수 상태의 권한값은 모두 false다.
- 복원은 같은 점포에서만 수행한다. 이미 활성 배정의 복원 또는 비활성 배정의 권한 수정은 `CONFLICT`다. 비밀번호 변경·재설정 후 기존 토큰은 다음 요청부터 거절한다.

<a id="get-api-staff"></a>

### `GET /api/staff`

기능 ACC-002 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 쿼리 | `page` | 정수 | 선택 | 64비트 정수 · 0 이상 · 기본값 0 |
| 쿼리 | `size` | 정수 | 선택 | 1~100 · 기본값 20 |
| 쿼리 | `storeId` | 정수 | 선택 | 64비트 양의 정수 · 대상 점포 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.items[].storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 응답 본문 | `data.items[].loginId` | 문자열 | 필수 | 1~64자 · 점원 로그인 ID |
| 응답 본문 | `data.items[].displayName` | 문자열 | 필수 | 1~100자 · 계정 표시 이름 |
| 응답 본문 | `data.items[].assignmentActive` | 불리언 | 필수 | true 또는 false · 해당 점포 배정의 활성 여부 |
| 응답 본문 | `data.items[].canViewDashboard` | 불리언 | 필수 | true 또는 false · 대시보드 조회 허용 여부 |
| 응답 본문 | `data.items[].canCorrectReceipt` | 불리언 | 필수 | true 또는 false · 실입고 정정 허용 여부 |
| 응답 본문 | `data.page` | 정수 | 필수 | 64비트 정수 · 0 이상 · 0부터 시작하는 페이지 번호 |
| 응답 본문 | `data.size` | 정수 | 필수 | 64비트 정수 · 0 이상 · 페이지당 항목 수 |
| 응답 본문 | `data.totalElements` | 정수 | 필수 | 64비트 정수 · 0 이상 · 조건에 해당하는 전체 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-staff"></a>

### `POST /api/staff`

기능 ACC-002 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 요청 본문 | `loginId` | 문자열 | 필수 | 1~64자 · 점원 로그인 ID |
| 요청 본문 | `displayName` | 문자열 | 필수 | 1~100자 · 계정 표시 이름 |
| 요청 본문 | `password` | 문자열 | 필수 | 비어 있지 않은 비밀번호 · 입력한 비밀번호 |
| 요청 본문 | `canViewDashboard` | 불리언 | 필수 | true 또는 false · 대시보드 조회 허용 여부 |
| 요청 본문 | `canCorrectReceipt` | 불리언 | 필수 | true 또는 false · 실입고 정정 허용 여부 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 응답 본문 | `data.loginId` | 문자열 | 필수 | 1~64자 · 점원 로그인 ID |
| 응답 본문 | `data.displayName` | 문자열 | 필수 | 1~100자 · 계정 표시 이름 |
| 응답 본문 | `data.assignmentActive` | 불리언 | 필수 | true 또는 false · 해당 점포 배정의 활성 여부 |
| 응답 본문 | `data.canViewDashboard` | 불리언 | 필수 | true 또는 false · 대시보드 조회 허용 여부 |
| 응답 본문 | `data.canCorrectReceipt` | 불리언 | 필수 | true 또는 false · 실입고 정정 허용 여부 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `STAFF_LOGIN_ID_DUPLICATE` | 사용 중인 점원 로그인 ID임 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-staff-staffid-permissions"></a>

### `PUT /api/staff/{staffId}/permissions`

기능 STR-002 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `staffId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점원 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `canViewDashboard` | 불리언 | 필수 | true 또는 false · 대시보드 조회 허용 여부 |
| 요청 본문 | `canCorrectReceipt` | 불리언 | 필수 | true 또는 false · 실입고 정정 허용 여부 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 응답 본문 | `data.loginId` | 문자열 | 필수 | 1~64자 · 점원 로그인 ID |
| 응답 본문 | `data.displayName` | 문자열 | 필수 | 1~100자 · 계정 표시 이름 |
| 응답 본문 | `data.assignmentActive` | 불리언 | 필수 | true 또는 false · 해당 점포 배정의 활성 여부 |
| 응답 본문 | `data.canViewDashboard` | 불리언 | 필수 | true 또는 false · 대시보드 조회 허용 여부 |
| 응답 본문 | `data.canCorrectReceipt` | 불리언 | 필수 | true 또는 false · 실입고 정정 허용 여부 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `CONFLICT` | 회수된 배정의 권한을 수정함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="delete-api-staff-staffid-assignment"></a>

### `DELETE /api/staff/{staffId}/assignment`

기능 STR-002 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `staffId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점원 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 204 | 정수 | 필수 | 처리 완료 · 본문 없음 |
| 응답 본문 | 없음 | — | — | JSON 본문을 반환하지 않는다. |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-staff-staffid-assignment"></a>

### `PUT /api/staff/{staffId}/assignment`

기능 STR-002 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `staffId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점원 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `canViewDashboard` | 불리언 | 필수 | true 또는 false · 대시보드 조회 허용 여부 |
| 요청 본문 | `canCorrectReceipt` | 불리언 | 필수 | true 또는 false · 실입고 정정 허용 여부 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 응답 본문 | `data.loginId` | 문자열 | 필수 | 1~64자 · 점원 로그인 ID |
| 응답 본문 | `data.displayName` | 문자열 | 필수 | 1~100자 · 계정 표시 이름 |
| 응답 본문 | `data.assignmentActive` | 불리언 | 필수 | true 또는 false · 해당 점포 배정의 활성 여부 |
| 응답 본문 | `data.canViewDashboard` | 불리언 | 필수 | true 또는 false · 대시보드 조회 허용 여부 |
| 응답 본문 | `data.canCorrectReceipt` | 불리언 | 필수 | true 또는 false · 실입고 정정 허용 여부 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `CONFLICT` | 이미 활성 상태인 배정을 복원함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="delete-api-staff-staffid"></a>

### `DELETE /api/staff/{staffId}`

기능 ACC-002 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `staffId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점원 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 204 | 정수 | 필수 | 처리 완료 · 본문 없음 |
| 응답 본문 | 없음 | — | — | JSON 본문을 반환하지 않는다. |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-staff-staffid-password"></a>

### `PUT /api/staff/{staffId}/password`

기능 ACC-002 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `staffId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점원 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `newPassword` | 문자열 | 필수 | 비어 있지 않은 비밀번호 · 새 비밀번호 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 204 | 정수 | 필수 | 처리 완료 · 본문 없음 |
| 응답 본문 | 없음 | — | — | JSON 본문을 반환하지 않는다. |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-staff-me-password"></a>

### `PUT /api/staff/me/password`

기능 ACC-002 · 접근 로그인한 점원 본인.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `currentPassword` | 문자열 | 필수 | 비어 있지 않은 비밀번호 · 현재 비밀번호 |
| 요청 본문 | `newPassword` | 문자열 | 필수 | 비어 있지 않은 비밀번호 · 새 비밀번호 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 204 | 정수 | 필수 | 처리 완료 · 본문 없음 |
| 응답 본문 | 없음 | — | — | JSON 본문을 반환하지 않는다. |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 400 | `CURRENT_PASSWORD_INVALID` | 현재 비밀번호가 저장된 값과 일치하지 않음 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

## 재고와 실사

- 초기 재고는 품목별 기존 변동이 없을 때 한 번 저장한다. 0도 현재고·변동 이력·버전·체크리스트에 반영한다. 입고의 품목 중복 또는 다른 매장 품목은 필드 오류다. 입고의 모든 변경과 이력을 한 트랜잭션에서 반영한다.
- 판매 `amount` 생략·null은 0원이다. 출고 `loss` 생략은 false다. true는 `OTHER_ISSUE`, false는 `CONSUMPTION_ISSUE`로 기록한다. 현재고보다 많은 차감은 `INSUFFICIENT_STOCK`이다.
- 실사 버전 불일치는 `STOCKTAKE_STALE`이며 상태를 유지한다. 변동 조회는 `afterVersion` 초과부터 응답 재고 버전까지를 버전 오름차순으로 반환한다. 현재 버전보다 큰 `afterVersion`은 `VALIDATION_FAILED`다.
- 정정은 직전 유효 수량·금액과의 차이를 기록한다. 입고 취소는 전체 유효 수량을 되돌린다. 취소 이후 변경은 `CONFLICT`, 결과 재고가 음수인 변경은 `INSUFFICIENT_STOCK`이며 일괄 반영을 취소한다. 판매 차이는 정정·취소 월에 합산한다.
- 이력의 기준 시각은 입고 `receivedAt`, 판매 `soldAt`, 실사 `countedAt`이고 정정·취소 후에도 원본 ID와 최초 값을 유지한다.

<a id="get-api-stores-storeid-items-itemid-stock"></a>

### `GET /api/stores/{storeId}/items/{itemId}/stock`

기능 INV-001 · 접근 소유 점주 또는 유효한 이용권의 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-items-itemid-stock-movements"></a>

### `GET /api/stores/{storeId}/items/{itemId}/stock/movements`

기능 INV-004 · 접근 소유 점주 또는 유효한 이용권의 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 쿼리 | `afterVersion` | 정수 | 필수 | 64비트 정수 · 0 이상 · 실사 시작 시 저장한 재고 버전. 이 버전보다 큰 변동을 조회 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.stock` | 객체 | 필수 | 품목의 현재고 정보 |
| 응답 본문 | `data.stock.itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.stock.quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.stock.unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.stock.version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.items[].version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `data.items[].type` | 문자열 | 필수 | `INITIAL_STOCK`, `RECEIPT`, `SALE`, `CONSUMPTION_ISSUE`, `OTHER_ISSUE`, `STOCKTAKE_ADJUSTMENT`, `CORRECTION`, `CANCELLATION` · 재고 변동 또는 알림의 유형 |
| 응답 본문 | `data.items[].occurredAt` | 문자열 | 필수 | 오프셋을 포함한 ISO 8601 시각 · 재고 변동이 일어난 시각 |
| 응답 본문 | `data.items[].quantityDelta` | 정수 | 필수 | 64비트 부호 있는 정수 · 기준 단위의 변동 수량. 감소는 음수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores-storeid-items-itemid-initial-stock"></a>

### `POST /api/stores/{storeId}/items/{itemId}/initial-stock`

기능 INV-001 · STR-004 · 접근 첫 결제 전이거나 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 품목의 최초 수량. 0도 이력에 저장 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · `id`는 초기 재고·판매·출고에서는 변동 ID, 실사에서는 실사 ID다. |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 생성한 재고 변동 식별자 |
| 응답 본문 | `data.stock` | 객체 | 필수 | 품목의 현재고 정보 |
| 응답 본문 | `data.stock.itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.stock.quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.stock.unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.stock.version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `INITIAL_STOCK_ALREADY_STARTED` | 대상 품목에 초기 재고 또는 이후 재고 변동 이력이 이미 있음 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores-storeid-receipts"></a>

### `POST /api/stores/{storeId}/receipts`

기능 INV-002 · 접근 유효한 이용권이 있는 소유 점주 또는 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `receivedAt` | 문자열 | 필수 | 오프셋을 포함한 ISO 8601 시각 · 실제로 받은 시각 |
| 요청 본문 | `items` | 객체 배열 | 필수 | 최소 한 항목 · 이번 입고의 품목별 수량. 같은 품목 중복 불가 |
| 요청 본문 | `items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 요청 본문 | `items[].quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 생성한 실입고 헤더 식별자 |
| 응답 본문 | `data.stocks` | 객체 배열 | 필수 | 이번 작업으로 변경한 품목별 현재고 |
| 응답 본문 | `data.stocks[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.stocks[].quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.stocks[].unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.stocks[].version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores-storeid-sales"></a>

### `POST /api/stores/{storeId}/sales`

기능 INV-003 · 접근 유효한 이용권이 있는 소유 점주 또는 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 요청 본문 | `quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |
| 요청 본문 | `amount` | 정수 | 선택 · null 허용 | 64비트 정수 · 0 이상 · 실제 판매 금액(원). 생략 또는 null이면 0 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · `id`는 초기 재고·판매·출고에서는 변동 ID, 실사에서는 실사 ID다. |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 생성한 재고 변동 식별자 |
| 응답 본문 | `data.stock` | 객체 | 필수 | 품목의 현재고 정보 |
| 응답 본문 | `data.stock.itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.stock.quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.stock.unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.stock.version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `INSUFFICIENT_STOCK` | 요청을 반영하면 재고가 음수가 됨 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores-storeid-issues"></a>

### `POST /api/stores/{storeId}/issues`

기능 INV-003 · 접근 유효한 이용권이 있는 소유 점주 또는 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 요청 본문 | `quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |
| 요청 본문 | `loss` | 불리언 | 선택 | true 또는 false · 폐기·분실이면 true. 생략하면 false |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · `id`는 초기 재고·판매·출고에서는 변동 ID, 실사에서는 실사 ID다. |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 생성한 재고 변동 식별자 |
| 응답 본문 | `data.stock` | 객체 | 필수 | 품목의 현재고 정보 |
| 응답 본문 | `data.stock.itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.stock.quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.stock.unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.stock.version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `INSUFFICIENT_STOCK` | 요청을 반영하면 재고가 음수가 됨 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores-storeid-stocktakes"></a>

### `POST /api/stores/{storeId}/stocktakes`

기능 INV-004 · 접근 유효한 이용권이 있는 소유 점주 또는 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 요청 본문 | `countedQuantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 실제로 센 수량 |
| 요청 본문 | `expectedVersion` | 정수 | 필수 | 64비트 정수 · 0 이상 · 수량 입력을 시작할 때 조회한 재고 버전 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · `id`는 초기 재고·판매·출고에서는 변동 ID, 실사에서는 실사 ID다. |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 생성한 실사 기록 식별자 |
| 응답 본문 | `data.stock` | 객체 | 필수 | 품목의 현재고 정보 |
| 응답 본문 | `data.stock.itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.stock.quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.stock.unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.stock.version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `STOCKTAKE_STALE` | 실사 시작 재고 버전과 저장 시점 버전이 다름 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores-storeid-receipts-receiptid-lines-lineid-corrections"></a>

### `POST /api/stores/{storeId}/receipts/{receiptId}/lines/{lineId}/corrections`

기능 INV-002 · 접근 유효한 이용권이 있는 소유 점주 또는 실입고 정정 권한을 받은 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `receiptId` | 정수 | 필수 | 64비트 양의 정수 · 실입고 기록 식별자 |
| 경로 | `lineId` | 정수 | 필수 | 64비트 양의 정수 · 입고 상세 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `quantity` | 정수 | 필수 | 64비트 양의 정수 · 정정 후 유효 수량 |
| 요청 본문 | `reason` | 문자열 | 필수 | 앞뒤 공백 제거 후 1~255자 · 정정·취소 사유 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.movementIds` | 정수 배열 | 필수 | 64비트 양의 정수 · 이번에 생성한 재고 변동 식별자 목록 |
| 응답 본문 | `data.stocks` | 객체 배열 | 필수 | 이번 작업으로 변경한 품목별 현재고 |
| 응답 본문 | `data.stocks[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.stocks[].quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.stocks[].unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.stocks[].version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `CONFLICT` | 이미 취소된 기록을 정정하거나 다시 취소함 |
| 409 | `INSUFFICIENT_STOCK` | 요청을 반영하면 재고가 음수가 됨 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores-storeid-receipts-receiptid-cancellations"></a>

### `POST /api/stores/{storeId}/receipts/{receiptId}/cancellations`

기능 INV-002 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `receiptId` | 정수 | 필수 | 64비트 양의 정수 · 실입고 기록 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `reason` | 문자열 | 필수 | 앞뒤 공백 제거 후 1~255자 · 정정·취소 사유 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.movementIds` | 정수 배열 | 필수 | 64비트 양의 정수 · 이번에 생성한 재고 변동 식별자 목록 |
| 응답 본문 | `data.stocks` | 객체 배열 | 필수 | 이번 작업으로 변경한 품목별 현재고 |
| 응답 본문 | `data.stocks[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.stocks[].quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.stocks[].unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.stocks[].version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `CONFLICT` | 이미 취소된 기록을 정정하거나 다시 취소함 |
| 409 | `INSUFFICIENT_STOCK` | 요청을 반영하면 재고가 음수가 됨 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores-storeid-sales-saleid-corrections"></a>

### `POST /api/stores/{storeId}/sales/{saleId}/corrections`

기능 INV-003 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `saleId` | 정수 | 필수 | 64비트 양의 정수 · 판매 재고 변동 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `quantity` | 정수 | 필수 | 64비트 양의 정수 · 정정 후 유효 수량 |
| 요청 본문 | `amount` | 정수 | 필수 | 64비트 정수 · 0 이상 · 정정 후 실제 판매 금액(원) |
| 요청 본문 | `reason` | 문자열 | 필수 | 앞뒤 공백 제거 후 1~255자 · 정정·취소 사유 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.movementIds` | 정수 배열 | 필수 | 64비트 양의 정수 · 이번에 생성한 재고 변동 식별자 목록 |
| 응답 본문 | `data.stocks` | 객체 배열 | 필수 | 이번 작업으로 변경한 품목별 현재고 |
| 응답 본문 | `data.stocks[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.stocks[].quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.stocks[].unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.stocks[].version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `CONFLICT` | 이미 취소된 기록을 정정하거나 다시 취소함 |
| 409 | `INSUFFICIENT_STOCK` | 요청을 반영하면 재고가 음수가 됨 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores-storeid-sales-saleid-cancellations"></a>

### `POST /api/stores/{storeId}/sales/{saleId}/cancellations`

기능 INV-003 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `saleId` | 정수 | 필수 | 64비트 양의 정수 · 판매 재고 변동 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `reason` | 문자열 | 필수 | 앞뒤 공백 제거 후 1~255자 · 정정·취소 사유 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.movementIds` | 정수 배열 | 필수 | 64비트 양의 정수 · 이번에 생성한 재고 변동 식별자 목록 |
| 응답 본문 | `data.stocks` | 객체 배열 | 필수 | 이번 작업으로 변경한 품목별 현재고 |
| 응답 본문 | `data.stocks[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.stocks[].quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.stocks[].unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.stocks[].version` | 정수 | 필수 | 64비트 정수 · 0 이상 · 변동 반영 직후의 재고 버전 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `CONFLICT` | 이미 취소된 기록을 정정하거나 다시 취소함 |
| 409 | `INSUFFICIENT_STOCK` | 요청을 반영하면 재고가 음수가 됨 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-receipts"></a>

### `GET /api/stores/{storeId}/receipts`

기능 INV-002 · 접근 소유 점주 또는 유효한 이용권의 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 쿼리 | `page` | 정수 | 선택 | 64비트 정수 · 0 이상 · 기본값 0 |
| 쿼리 | `size` | 정수 | 선택 | 1~100 · 기본값 20 |
| 쿼리 | `fromDate` | 문자열 | 선택 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 시작일. 포함 |
| 쿼리 | `toDate` | 문자열 | 선택 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 종료일. 포함 |
| 쿼리 | `itemId` | 정수 | 선택 | 64비트 양의 정수 · 품목 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.items[].receivedAt` | 문자열 | 필수 | 오프셋을 포함한 ISO 8601 시각 · 실제로 받은 시각 |
| 응답 본문 | `data.items[].cancelled` | 불리언 | 필수 | true 또는 false · 이력이 취소됐는지 여부 |
| 응답 본문 | `data.items[].items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].items[].lineId` | 정수 | 필수 | 64비트 양의 정수 · 입고 상세 식별자 |
| 응답 본문 | `data.items[].items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.items[].items[].quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.items[].items[].effectiveQuantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 정정·취소 반영 후 유효 수량 |
| 응답 본문 | `data.page` | 정수 | 필수 | 64비트 정수 · 0 이상 · 0부터 시작하는 페이지 번호 |
| 응답 본문 | `data.size` | 정수 | 필수 | 64비트 정수 · 0 이상 · 페이지당 항목 수 |
| 응답 본문 | `data.totalElements` | 정수 | 필수 | 64비트 정수 · 0 이상 · 조건에 해당하는 전체 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-receipts-receiptid"></a>

### `GET /api/stores/{storeId}/receipts/{receiptId}`

기능 INV-002 · 접근 소유 점주 또는 유효한 이용권의 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `receiptId` | 정수 | 필수 | 64비트 양의 정수 · 실입고 기록 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.receivedAt` | 문자열 | 필수 | 오프셋을 포함한 ISO 8601 시각 · 실제로 받은 시각 |
| 응답 본문 | `data.cancelled` | 불리언 | 필수 | true 또는 false · 이력이 취소됐는지 여부 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].lineId` | 정수 | 필수 | 64비트 양의 정수 · 입고 상세 식별자 |
| 응답 본문 | `data.items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.items[].quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.items[].effectiveQuantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 정정·취소 반영 후 유효 수량 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-sales"></a>

### `GET /api/stores/{storeId}/sales`

기능 INV-003 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 쿼리 | `page` | 정수 | 선택 | 64비트 정수 · 0 이상 · 기본값 0 |
| 쿼리 | `size` | 정수 | 선택 | 1~100 · 기본값 20 |
| 쿼리 | `fromDate` | 문자열 | 선택 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 시작일. 포함 |
| 쿼리 | `toDate` | 문자열 | 선택 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 종료일. 포함 |
| 쿼리 | `itemId` | 정수 | 선택 | 64비트 양의 정수 · 품목 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.items[].soldAt` | 문자열 | 필수 | 오프셋을 포함한 ISO 8601 시각 · 판매 기록 시각 |
| 응답 본문 | `data.items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.items[].quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.items[].amount` | 정수 | 필수 | 64비트 정수 · 0 이상 · 원 단위 금액 |
| 응답 본문 | `data.items[].effectiveQuantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 정정·취소 반영 후 유효 수량 |
| 응답 본문 | `data.items[].effectiveAmount` | 정수 | 필수 | 64비트 정수 · 0 이상 · 정정·취소 반영 후 실제 판매 금액(원) |
| 응답 본문 | `data.items[].cancelled` | 불리언 | 필수 | true 또는 false · 이력이 취소됐는지 여부 |
| 응답 본문 | `data.page` | 정수 | 필수 | 64비트 정수 · 0 이상 · 0부터 시작하는 페이지 번호 |
| 응답 본문 | `data.size` | 정수 | 필수 | 64비트 정수 · 0 이상 · 페이지당 항목 수 |
| 응답 본문 | `data.totalElements` | 정수 | 필수 | 64비트 정수 · 0 이상 · 조건에 해당하는 전체 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-sales-saleid"></a>

### `GET /api/stores/{storeId}/sales/{saleId}`

기능 INV-003 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `saleId` | 정수 | 필수 | 64비트 양의 정수 · 판매 재고 변동 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.soldAt` | 문자열 | 필수 | 오프셋을 포함한 ISO 8601 시각 · 판매 기록 시각 |
| 응답 본문 | `data.itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.amount` | 정수 | 필수 | 64비트 정수 · 0 이상 · 원 단위 금액 |
| 응답 본문 | `data.effectiveQuantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 정정·취소 반영 후 유효 수량 |
| 응답 본문 | `data.effectiveAmount` | 정수 | 필수 | 64비트 정수 · 0 이상 · 정정·취소 반영 후 실제 판매 금액(원) |
| 응답 본문 | `data.cancelled` | 불리언 | 필수 | true 또는 false · 이력이 취소됐는지 여부 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-stocktakes"></a>

### `GET /api/stores/{storeId}/stocktakes`

기능 INV-004 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 쿼리 | `page` | 정수 | 선택 | 64비트 정수 · 0 이상 · 기본값 0 |
| 쿼리 | `size` | 정수 | 선택 | 1~100 · 기본값 20 |
| 쿼리 | `fromDate` | 문자열 | 선택 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 시작일. 포함 |
| 쿼리 | `toDate` | 문자열 | 선택 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 종료일. 포함 |
| 쿼리 | `itemId` | 정수 | 선택 | 64비트 양의 정수 · 품목 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.items[].countedAt` | 문자열 | 필수 | 오프셋을 포함한 ISO 8601 시각 · 실사 기록 시각 |
| 응답 본문 | `data.items[].countedQuantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 실제로 센 수량 |
| 응답 본문 | `data.items[].expectedVersion` | 정수 | 필수 | 64비트 정수 · 0 이상 · 수량 입력을 시작할 때 조회한 재고 버전 |
| 응답 본문 | `data.page` | 정수 | 필수 | 64비트 정수 · 0 이상 · 0부터 시작하는 페이지 번호 |
| 응답 본문 | `data.size` | 정수 | 필수 | 64비트 정수 · 0 이상 · 페이지당 항목 수 |
| 응답 본문 | `data.totalElements` | 정수 | 필수 | 64비트 정수 · 0 이상 · 조건에 해당하는 전체 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

## 헤더 알림

- 목록은 현재 점주의 헤더 노출 알림을 `notifiedAt`, ID 내림차순으로 반환한다. `unreadCount`는 전체 페이지 기준이며 전체 읽음은 모든 미열람 대상에 적용한다. 반복 요청에서 기존 `readAt`은 유지한다.

<a id="get-api-notifications"></a>

### `GET /api/notifications`

기능 NTF-001 · NTF-002 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 쿼리 | `page` | 정수 | 선택 | 64비트 정수 · 0 이상 · 기본값 0 |
| 쿼리 | `size` | 정수 | 선택 | 1~100 · 기본값 20 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.items[].type` | 문자열 | 필수 | `STOCK_SHORTAGE`, `STOCK_EXCESS`, `ENTITLEMENT_EXPIRY` · 재고 변동 또는 알림의 유형 |
| 응답 본문 | `data.items[].storeId` | 정수 | 필수 · null 허용 | 64비트 양의 정수 · 대상 점포 식별자 |
| 응답 본문 | `data.items[].itemId` | 정수 | 필수 · null 허용 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.items[].notifiedAt` | 문자열 | 필수 | 오프셋을 포함한 ISO 8601 시각 · 알림 발생 시각 |
| 응답 본문 | `data.items[].readAt` | 문자열 | 필수 · null 허용 | 오프셋을 포함한 ISO 8601 시각 · 읽음 시각. 미열람 상태이면 null |
| 응답 본문 | `data.page` | 정수 | 필수 | 64비트 정수 · 0 이상 · 0부터 시작하는 페이지 번호 |
| 응답 본문 | `data.size` | 정수 | 필수 | 64비트 정수 · 0 이상 · 페이지당 항목 수 |
| 응답 본문 | `data.totalElements` | 정수 | 필수 | 64비트 정수 · 0 이상 · 조건에 해당하는 전체 건수 |
| 응답 본문 | `data.unreadCount` | 정수 | 필수 | 64비트 정수 · 0 이상 · 현재 점주의 전체 미열람 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="patch-api-notifications-notificationid-read"></a>

### `PATCH /api/notifications/{notificationId}/read`

기능 NTF-001 · NTF-002 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `notificationId` | 정수 | 필수 | 64비트 양의 정수 · 알림 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.unreadCount` | 정수 | 필수 | 64비트 정수 · 0 이상 · 현재 점주의 전체 미열람 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="patch-api-notifications-read-all"></a>

### `PATCH /api/notifications/read-all`

기능 NTF-001 · NTF-002 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.unreadCount` | 정수 | 필수 | 64비트 정수 · 0 이상 · 현재 점주의 전체 미열람 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

## 발주 추천

- 산출 결과를 저장하면 201, 충분한 데이터가 없어 산출할 수 없으면 200이다. 산출 불가 사유는 `explanation`에 반환한다. AI 설명만 실패해도 수량과 기본 설명을 반환한다. 이력 조회는 저장된 결과를 사용한다.
- 월별 실제 발주는 취소·삭제되지 않은 발주 수량을 한국 업무 월별로 합산하고 빈 월은 0을 반환한다. 월 범위가 미래이거나 역전됐으면 400이다. 권장 수량은 추천 결과의 `targetMonth`와 `recommendedQuantity`를 사용한다.
- 마감 조회는 기록이 없으면 `closed=false`, `closedAt=null`을 반환한다. 점포 등록일보다 이전이거나 한국 기준 미래 업무일이면 `400 VALIDATION_FAILED`다. 마감 해제 시 `closedAt`은 null이다. 같은 상태로 반복 저장해도 마감 시각은 유지한다.

<a id="post-api-stores-storeid-recommendations"></a>

### `POST /api/stores/{storeId}/recommendations`

기능 REC-001 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 요청 본문 | `expectedReceiptOn` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 추천 계산에 사용하는 예정 입고일 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 또는 200 | 정수 | 필수 | 추천을 저장하면 201, 데이터 부족으로 산출하지 못하면 200 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · 산출 불가 시 `id`, `recommendedQuantity`, `calculation`은 null, `sourceType`은 `NONE`, `dayTypeDemands`는 빈 배열. |
| 응답 본문 | `data.id` | 정수 | 필수 · null 허용 | 64비트 양의 정수 · 저장된 추천 식별자. 수량 산출 불가면 null |
| 응답 본문 | `data.itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.calculatedAt` | 문자열 | 필수 | 오프셋을 포함한 ISO 8601 시각 · 추천 산정 시각 |
| 응답 본문 | `data.expectedReceiptOn` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 추천 계산에 사용하는 예정 입고일 |
| 응답 본문 | `data.targetMonth` | 문자열 | 필수 | 한국 업무 월 · `YYYY-MM` · 추천 대상 월 |
| 응답 본문 | `data.recommendedQuantity` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 권장 추가 발주량. 산출 불가이면 null |
| 응답 본문 | `data.unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.sourceType` | 문자열 | 필수 | `STORE_HISTORY`, `AREA_REFERENCE`, `NONE` · 추천에 사용한 데이터 출처 |
| 응답 본문 | `data.dayTypeDemands` | 객체 배열 | 필수 | 다음 달 날짜 유형별 예상 수요 목록 |
| 응답 본문 | `data.dayTypeDemands[].dayType` | 문자열 | 필수 | `WEEKDAY`, `WEEKEND`, `PUBLIC_HOLIDAY` · 한국 달력의 날짜 유형 |
| 응답 본문 | `data.dayTypeDemands[].estimatedQuantity` | 숫자 | 필수 | JSON 숫자 · 그 날짜 유형의 예상 소모량 합계. 0 이상 |
| 응답 본문 | `data.warnings` | 문자열 배열 | 필수 | `AREA_ESTIMATE`, `PRE_RECEIPT_SHORTAGE`, `EXPIRY_RISK` · 해당하는 추천 경고 목록 |
| 응답 본문 | `data.explanation` | 문자열 | 필수 | 비어 있지 않은 문자열 · 기본 설명 또는 산출 불가 사유 |
| 응답 본문 | `data.aiExplanation` | 문자열 | 필수 · null 허용 | 비어 있지 않은 문자열 · AI가 설명한 추천 근거. 생성할 수 없으면 null |
| 응답 본문 | `data.calculation` | 객체 | 필수 · null 허용 | 저장된 추천 계산 근거. 산출 불가이면 null |
| 응답 본문 | `data.calculation.currentStock` | 정수 | 필수 · `data.calculation`이 있는 경우 | 64비트 정수 · 0 이상 · 산정 당시 재고 수량 |
| 응답 본문 | `data.calculation.expectedCoverageConsumption` | 숫자 | 필수 · `data.calculation`이 있는 경우 | JSON 숫자 · 권장 발주 커버 기간의 예상 소모량 |
| 응답 본문 | `data.calculation.expectedAvailableStock` | 숫자 | 필수 · `data.calculation`이 있는 경우 | JSON 숫자 · 예정 입고일 시작의 예상 가용 재고 |
| 응답 본문 | `data.calculation.safetyStock` | 숫자 | 필수 · `data.calculation`이 있는 경우 | JSON 숫자 · 산정에 적용한 안전재고량 |
| 응답 본문 | `data.calculation.observedDays` | 정수 | 필수 · `data.calculation`이 있는 경우 | 64비트 정수 · 0 이상 · 품목 참조 기간의 관측 일수 |
| 응답 본문 | `data.calculation.receiptCount` | 정수 | 필수 · `data.calculation`이 있는 경우 | 64비트 정수 · 0 이상 · 해당 품목의 실입고 횟수 |
| 응답 본문 | `data.calculation.settings` | 객체 | 필수 · `data.calculation`이 있는 경우 | 산정에 적용한 품목 설정 |
| 응답 본문 | `data.calculation.settings.lookbackDays` | 정수 | 필수 · `data.calculation`이 있는 경우 | 1~32767 · 소모량 참조 기간의 일수 |
| 응답 본문 | `data.calculation.settings.coverageDays` | 정수 | 필수 · `data.calculation`이 있는 경우 | 1~32767 · 추가 발주로 확보할 기간의 일수 |
| 응답 본문 | `data.calculation.settings.leadTimeDays` | 정수 | 필수 · null 허용 · `data.calculation`이 있는 경우 | 0~32767 · 납품 소요 기간의 일수. 납품 소요량 기준 안전재고일 때 필수 |
| 응답 본문 | `data.calculation.settings.shelfLifeDays` | 정수 | 필수 · null 허용 · `data.calculation`이 있는 경우 | 1~32767 · 품목의 유통기한 일수 |
| 응답 본문 | `data.calculation.settings.forecastBasis` | 문자열 | 필수 · `data.calculation`이 있는 경우 | `DAILY_AVERAGE`, `MONTHLY_AVERAGE` · 예상 소모량 산정의 평균 단위 |
| 응답 본문 | `data.calculation.settings.safetyStockBasis` | 문자열 | 필수 · `data.calculation`이 있는 경우 | `DAILY_CONSUMPTION_PERCENT`, `LEAD_TIME_CONSUMPTION_PERCENT` · 안전재고를 계산하는 기준 |
| 응답 본문 | `data.calculation.settings.safetyStockRate` | 숫자 | 필수 · `data.calculation`이 있는 경우 | 0~1 · 소수점 최대 4자리 · 안전재고 비율. 25%는 0.25 |
| 응답 본문 | `data.calculation.settings.minimumOrderQuantity` | 정수 | 필수 · `data.calculation`이 있는 경우 | 64비트 양의 정수 · 최소 발주 수량 |
| 응답 본문 | `data.calculation.settings.orderMultiple` | 정수 | 필수 · `data.calculation`이 있는 경우 | 64비트 양의 정수 · 발주 수량을 올림하는 단위 |
| 응답 본문 | `data.calculation.sourceKey` | 문자열 | 필수 · null 허용 · `data.calculation`이 있는 경우 | 1~150자 · 상권 참조 데이터의 출처 키. 매장 이력 기반은 null |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-recommendations"></a>

### `GET /api/stores/{storeId}/recommendations`

기능 REC-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 쿼리 | `page` | 정수 | 선택 | 64비트 정수 · 0 이상 · 기본값 0 |
| 쿼리 | `size` | 정수 | 선택 | 1~100 · 기본값 20 |
| 쿼리 | `fromDate` | 문자열 | 선택 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 시작일. 포함 |
| 쿼리 | `toDate` | 문자열 | 선택 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 종료일. 포함 |
| 쿼리 | `itemId` | 정수 | 선택 | 64비트 양의 정수 · 품목 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].id` | 정수 | 필수 · null 허용 | 64비트 양의 정수 · 저장된 추천 식별자. 수량 산출 불가면 null |
| 응답 본문 | `data.items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.items[].calculatedAt` | 문자열 | 필수 | 오프셋을 포함한 ISO 8601 시각 · 추천 산정 시각 |
| 응답 본문 | `data.items[].expectedReceiptOn` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 추천 계산에 사용하는 예정 입고일 |
| 응답 본문 | `data.items[].targetMonth` | 문자열 | 필수 | 한국 업무 월 · `YYYY-MM` · 추천 대상 월 |
| 응답 본문 | `data.items[].recommendedQuantity` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 권장 추가 발주량. 산출 불가이면 null |
| 응답 본문 | `data.items[].unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.items[].sourceType` | 문자열 | 필수 | `STORE_HISTORY`, `AREA_REFERENCE`, `NONE` · 추천에 사용한 데이터 출처 |
| 응답 본문 | `data.items[].dayTypeDemands` | 객체 배열 | 필수 | 다음 달 날짜 유형별 예상 수요 목록 |
| 응답 본문 | `data.items[].dayTypeDemands[].dayType` | 문자열 | 필수 | `WEEKDAY`, `WEEKEND`, `PUBLIC_HOLIDAY` · 한국 달력의 날짜 유형 |
| 응답 본문 | `data.items[].dayTypeDemands[].estimatedQuantity` | 숫자 | 필수 | JSON 숫자 · 그 날짜 유형의 예상 소모량 합계. 0 이상 |
| 응답 본문 | `data.items[].warnings` | 문자열 배열 | 필수 | `AREA_ESTIMATE`, `PRE_RECEIPT_SHORTAGE`, `EXPIRY_RISK` · 해당하는 추천 경고 목록 |
| 응답 본문 | `data.items[].explanation` | 문자열 | 필수 | 비어 있지 않은 문자열 · 기본 설명 또는 산출 불가 사유 |
| 응답 본문 | `data.items[].aiExplanation` | 문자열 | 필수 · null 허용 | 비어 있지 않은 문자열 · AI가 설명한 추천 근거. 생성할 수 없으면 null |
| 응답 본문 | `data.items[].calculation` | 객체 | 필수 · null 허용 | 저장된 추천 계산 근거. 산출 불가이면 null |
| 응답 본문 | `data.items[].calculation.currentStock` | 정수 | 필수 · `data.items[].calculation`이 있는 경우 | 64비트 정수 · 0 이상 · 산정 당시 재고 수량 |
| 응답 본문 | `data.items[].calculation.expectedCoverageConsumption` | 숫자 | 필수 · `data.items[].calculation`이 있는 경우 | JSON 숫자 · 권장 발주 커버 기간의 예상 소모량 |
| 응답 본문 | `data.items[].calculation.expectedAvailableStock` | 숫자 | 필수 · `data.items[].calculation`이 있는 경우 | JSON 숫자 · 예정 입고일 시작의 예상 가용 재고 |
| 응답 본문 | `data.items[].calculation.safetyStock` | 숫자 | 필수 · `data.items[].calculation`이 있는 경우 | JSON 숫자 · 산정에 적용한 안전재고량 |
| 응답 본문 | `data.items[].calculation.observedDays` | 정수 | 필수 · `data.items[].calculation`이 있는 경우 | 64비트 정수 · 0 이상 · 품목 참조 기간의 관측 일수 |
| 응답 본문 | `data.items[].calculation.receiptCount` | 정수 | 필수 · `data.items[].calculation`이 있는 경우 | 64비트 정수 · 0 이상 · 해당 품목의 실입고 횟수 |
| 응답 본문 | `data.items[].calculation.settings` | 객체 | 필수 · `data.items[].calculation`이 있는 경우 | 산정에 적용한 품목 설정 |
| 응답 본문 | `data.items[].calculation.settings.lookbackDays` | 정수 | 필수 · `data.items[].calculation`이 있는 경우 | 1~32767 · 소모량 참조 기간의 일수 |
| 응답 본문 | `data.items[].calculation.settings.coverageDays` | 정수 | 필수 · `data.items[].calculation`이 있는 경우 | 1~32767 · 추가 발주로 확보할 기간의 일수 |
| 응답 본문 | `data.items[].calculation.settings.leadTimeDays` | 정수 | 필수 · null 허용 · `data.items[].calculation`이 있는 경우 | 0~32767 · 납품 소요 기간의 일수. 납품 소요량 기준 안전재고일 때 필수 |
| 응답 본문 | `data.items[].calculation.settings.shelfLifeDays` | 정수 | 필수 · null 허용 · `data.items[].calculation`이 있는 경우 | 1~32767 · 품목의 유통기한 일수 |
| 응답 본문 | `data.items[].calculation.settings.forecastBasis` | 문자열 | 필수 · `data.items[].calculation`이 있는 경우 | `DAILY_AVERAGE`, `MONTHLY_AVERAGE` · 예상 소모량 산정의 평균 단위 |
| 응답 본문 | `data.items[].calculation.settings.safetyStockBasis` | 문자열 | 필수 · `data.items[].calculation`이 있는 경우 | `DAILY_CONSUMPTION_PERCENT`, `LEAD_TIME_CONSUMPTION_PERCENT` · 안전재고를 계산하는 기준 |
| 응답 본문 | `data.items[].calculation.settings.safetyStockRate` | 숫자 | 필수 · `data.items[].calculation`이 있는 경우 | 0~1 · 소수점 최대 4자리 · 안전재고 비율. 25%는 0.25 |
| 응답 본문 | `data.items[].calculation.settings.minimumOrderQuantity` | 정수 | 필수 · `data.items[].calculation`이 있는 경우 | 64비트 양의 정수 · 최소 발주 수량 |
| 응답 본문 | `data.items[].calculation.settings.orderMultiple` | 정수 | 필수 · `data.items[].calculation`이 있는 경우 | 64비트 양의 정수 · 발주 수량을 올림하는 단위 |
| 응답 본문 | `data.items[].calculation.sourceKey` | 문자열 | 필수 · null 허용 · `data.items[].calculation`이 있는 경우 | 1~150자 · 상권 참조 데이터의 출처 키. 매장 이력 기반은 null |
| 응답 본문 | `data.page` | 정수 | 필수 | 64비트 정수 · 0 이상 · 0부터 시작하는 페이지 번호 |
| 응답 본문 | `data.size` | 정수 | 필수 | 64비트 정수 · 0 이상 · 페이지당 항목 수 |
| 응답 본문 | `data.totalElements` | 정수 | 필수 | 64비트 정수 · 0 이상 · 조건에 해당하는 전체 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-recommendations-recommendationid"></a>

### `GET /api/stores/{storeId}/recommendations/{recommendationId}`

기능 REC-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `recommendationId` | 정수 | 필수 | 64비트 양의 정수 · 저장된 추천 결과 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · 산출 불가 시 `id`, `recommendedQuantity`, `calculation`은 null, `sourceType`은 `NONE`, `dayTypeDemands`는 빈 배열. |
| 응답 본문 | `data.id` | 정수 | 필수 · null 허용 | 64비트 양의 정수 · 저장된 추천 식별자. 수량 산출 불가면 null |
| 응답 본문 | `data.itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.calculatedAt` | 문자열 | 필수 | 오프셋을 포함한 ISO 8601 시각 · 추천 산정 시각 |
| 응답 본문 | `data.expectedReceiptOn` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 추천 계산에 사용하는 예정 입고일 |
| 응답 본문 | `data.targetMonth` | 문자열 | 필수 | 한국 업무 월 · `YYYY-MM` · 추천 대상 월 |
| 응답 본문 | `data.recommendedQuantity` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 권장 추가 발주량. 산출 불가이면 null |
| 응답 본문 | `data.unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.sourceType` | 문자열 | 필수 | `STORE_HISTORY`, `AREA_REFERENCE`, `NONE` · 추천에 사용한 데이터 출처 |
| 응답 본문 | `data.dayTypeDemands` | 객체 배열 | 필수 | 다음 달 날짜 유형별 예상 수요 목록 |
| 응답 본문 | `data.dayTypeDemands[].dayType` | 문자열 | 필수 | `WEEKDAY`, `WEEKEND`, `PUBLIC_HOLIDAY` · 한국 달력의 날짜 유형 |
| 응답 본문 | `data.dayTypeDemands[].estimatedQuantity` | 숫자 | 필수 | JSON 숫자 · 그 날짜 유형의 예상 소모량 합계. 0 이상 |
| 응답 본문 | `data.warnings` | 문자열 배열 | 필수 | `AREA_ESTIMATE`, `PRE_RECEIPT_SHORTAGE`, `EXPIRY_RISK` · 해당하는 추천 경고 목록 |
| 응답 본문 | `data.explanation` | 문자열 | 필수 | 비어 있지 않은 문자열 · 기본 설명 또는 산출 불가 사유 |
| 응답 본문 | `data.aiExplanation` | 문자열 | 필수 · null 허용 | 비어 있지 않은 문자열 · AI가 설명한 추천 근거. 생성할 수 없으면 null |
| 응답 본문 | `data.calculation` | 객체 | 필수 · null 허용 | 저장된 추천 계산 근거. 산출 불가이면 null |
| 응답 본문 | `data.calculation.currentStock` | 정수 | 필수 · `data.calculation`이 있는 경우 | 64비트 정수 · 0 이상 · 산정 당시 재고 수량 |
| 응답 본문 | `data.calculation.expectedCoverageConsumption` | 숫자 | 필수 · `data.calculation`이 있는 경우 | JSON 숫자 · 권장 발주 커버 기간의 예상 소모량 |
| 응답 본문 | `data.calculation.expectedAvailableStock` | 숫자 | 필수 · `data.calculation`이 있는 경우 | JSON 숫자 · 예정 입고일 시작의 예상 가용 재고 |
| 응답 본문 | `data.calculation.safetyStock` | 숫자 | 필수 · `data.calculation`이 있는 경우 | JSON 숫자 · 산정에 적용한 안전재고량 |
| 응답 본문 | `data.calculation.observedDays` | 정수 | 필수 · `data.calculation`이 있는 경우 | 64비트 정수 · 0 이상 · 품목 참조 기간의 관측 일수 |
| 응답 본문 | `data.calculation.receiptCount` | 정수 | 필수 · `data.calculation`이 있는 경우 | 64비트 정수 · 0 이상 · 해당 품목의 실입고 횟수 |
| 응답 본문 | `data.calculation.settings` | 객체 | 필수 · `data.calculation`이 있는 경우 | 산정에 적용한 품목 설정 |
| 응답 본문 | `data.calculation.settings.lookbackDays` | 정수 | 필수 · `data.calculation`이 있는 경우 | 1~32767 · 소모량 참조 기간의 일수 |
| 응답 본문 | `data.calculation.settings.coverageDays` | 정수 | 필수 · `data.calculation`이 있는 경우 | 1~32767 · 추가 발주로 확보할 기간의 일수 |
| 응답 본문 | `data.calculation.settings.leadTimeDays` | 정수 | 필수 · null 허용 · `data.calculation`이 있는 경우 | 0~32767 · 납품 소요 기간의 일수. 납품 소요량 기준 안전재고일 때 필수 |
| 응답 본문 | `data.calculation.settings.shelfLifeDays` | 정수 | 필수 · null 허용 · `data.calculation`이 있는 경우 | 1~32767 · 품목의 유통기한 일수 |
| 응답 본문 | `data.calculation.settings.forecastBasis` | 문자열 | 필수 · `data.calculation`이 있는 경우 | `DAILY_AVERAGE`, `MONTHLY_AVERAGE` · 예상 소모량 산정의 평균 단위 |
| 응답 본문 | `data.calculation.settings.safetyStockBasis` | 문자열 | 필수 · `data.calculation`이 있는 경우 | `DAILY_CONSUMPTION_PERCENT`, `LEAD_TIME_CONSUMPTION_PERCENT` · 안전재고를 계산하는 기준 |
| 응답 본문 | `data.calculation.settings.safetyStockRate` | 숫자 | 필수 · `data.calculation`이 있는 경우 | 0~1 · 소수점 최대 4자리 · 안전재고 비율. 25%는 0.25 |
| 응답 본문 | `data.calculation.settings.minimumOrderQuantity` | 정수 | 필수 · `data.calculation`이 있는 경우 | 64비트 양의 정수 · 최소 발주 수량 |
| 응답 본문 | `data.calculation.settings.orderMultiple` | 정수 | 필수 · `data.calculation`이 있는 경우 | 64비트 양의 정수 · 발주 수량을 올림하는 단위 |
| 응답 본문 | `data.calculation.sourceKey` | 문자열 | 필수 · null 허용 · `data.calculation`이 있는 경우 | 1~150자 · 상권 참조 데이터의 출처 키. 매장 이력 기반은 null |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-items-itemid-order-trend"></a>

### `GET /api/stores/{storeId}/items/{itemId}/order-trend`

기능 REC-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 쿼리 | `fromMonth` | 문자열 | 선택 | 한국 업무 월 · `YYYY-MM` · 한국 업무 월 기준 시작 월. 종료 월과 함께 지정 |
| 쿼리 | `toMonth` | 문자열 | 선택 | 한국 업무 월 · `YYYY-MM` · 한국 업무 월 기준 종료 월. 시작 월과 함께 지정 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.actualOrders` | 객체 배열 | 필수 | 월별 실제 발주 수량 |
| 응답 본문 | `data.actualOrders[].month` | 문자열 | 필수 | 한국 업무 월 · `YYYY-MM` · 한국 업무 기준 집계 월 |
| 응답 본문 | `data.actualOrders[].quantity` | 정수 | 필수 | 64비트 정수 · 0 이상 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-usage-days-businessdate-closure"></a>

### `GET /api/stores/{storeId}/usage-days/{businessDate}/closure`

기능 REC-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `businessDate` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.businessDate` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 |
| 응답 본문 | `data.closed` | 불리언 | 필수 | true 또는 false · 판매·소비 출고 입력 마감 여부 |
| 응답 본문 | `data.closedAt` | 문자열 | 필수 · null 허용 | 오프셋을 포함한 ISO 8601 시각 · 마감 시각. 미마감이면 null |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-stores-storeid-usage-days-businessdate-closure"></a>

### `PUT /api/stores/{storeId}/usage-days/{businessDate}/closure`

기능 REC-001 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `businessDate` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `closed` | 불리언 | 필수 | true 또는 false · 판매·소비 출고 입력 마감 여부 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.businessDate` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 |
| 응답 본문 | `data.closed` | 불리언 | 필수 | true 또는 false · 판매·소비 출고 입력 마감 여부 |
| 응답 본문 | `data.closedAt` | 문자열 | 필수 · null 허용 | 오프셋을 포함한 ISO 8601 시각 · 마감 시각. 미마감이면 null |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

## 테스트 결제와 환불

- 준비 금액을 서버가 설정한다. 승인 시 내부 주문번호·결제사·금액을 결제사 결과와 대조한다. 같은 준비 키를 재전송하면 기존 준비 결과를 반환한다. 같은 승인 요청을 재전송하면 이미 저장된 결과를 반환한다. 같은 키에 다른 결제사를 지정하거나 다른 거래를 승인 건에 연결하면 `CONFLICT`다.
- PG가 확정 거절하면 `FAILED/PAYMENT_DECLINED`를 반환한다. 승인 시도 전 결제 화면 취소는 `FAILED/PAYMENT_CANCELLED`다. 확정 결과는 그대로 재사용한다. 승인 후 내부 저장 실패는 500과 `문의해주세요.`를 반환한다.
- 원결제 PG에서 획득 후 24시간 이내의 최신 미환불 이용권을 전액 환불한다. 자격·순서 위반은 `REFUND_NOT_ELIGIBLE`이다. 결과 미확인은 503이며 같은 키로 조회·재전송한다. 확정 실패 뒤 재시도는 새 키를 사용한다. 성공한 환불만 이용권을 원복한다.
- 결제 목록은 요청 시각과 ID 내림차순이다. `refundable`은 조회 시점의 자격이며 실제 환불 요청 시 서버가 다시 확인한다. 현재 이용권의 최종 만료 시각은 성공적으로 환불된 건을 제외한 적용 기간에서 계산한다. 유효한 이용권이 없으면 `finalExpiresAt`은 null이다.

결제사의 반환 주소는 같은 출처의 React 경로 `/billing/return/{provider}/{paymentId}/{outcome}`이다. `provider`는 `kakaopay` 또는 `toss-payments`, `paymentId`는 서버가 준비한 ID다. 이 경로는 화면 이동만 수행한다. React는 필요한 값을 메모리에 읽은 뒤 결제사 쿼리를 URL에서 제거한다. 인증을 복원한 뒤 아래 API로 결과를 제출한다. 공급자의 메시지나 거래 인증값은 화면 문구, 로그 또는 다음 이동 주소에 복사하지 않는다.

| 제공자·반환 | 읽는 필드 | 앱 처리 |
|---|---|---|
| 카카오페이 `success` | `pg_token` 필수 | `approve`에 `pgToken`으로 전달한다. 서버는 준비 때 저장한 `tid`와 상점 주문번호·주문자를 사용하고 응답의 거래와 금액을 대조한다. |
| 카카오페이 `cancel` / `fail` | 준비 URL의 `paymentId` | 각각 `checkout-cancellation`, `checkout-failure`를 호출한다. [카카오페이 온라인 결제](https://developers.kakaopay.com/docs/payment/online/common) |
| 토스페이먼츠 `success` | `paymentKey`, `orderId`, `amount` 필수 | `approve`에 전달한다. 서버는 주문번호와 금액을 준비 기록과 대조하고 PG 승인 `DONE`을 확인한다. |
| 토스페이먼츠 `fail` | `code`, `message`, 선택 `orderId` | `PAY_PROCESS_CANCELED`는 `checkout-cancellation`, 이외는 `checkout-failure`를 호출한다. `orderId` 생략 시에도 서버가 준비 URL에 넣은 `paymentId`를 사용한다. [토스페이먼츠 결제창 연동](https://docs.tosspayments.com/guides/v2/payment-window/integration) |

`checkout-cancellation`과 `checkout-failure`는 승인 시도가 시작되기 전 준비 건만 각각 `FAILED/PAYMENT_CANCELLED`, `FAILED/PAYMENT_DECLINED`로 갱신한다. 필수 반환 필드가 빠졌으면 오류를 표시하고 결제 상세를 조회한다. 이미 승인 또는 환불된 건은 반환 주소로 상태를 덮어쓰지 않는다. 진행 중인 요청의 결과를 확인할 수 없으면 `503 PAYMENT_RESULT_UNCONFIRMED`다.

| PG 확인 | 성공 판정 | 결과 미확인 시 |
|---|---|---|
| 카카오페이 | 주문 조회의 `SUCCESS_PAYMENT`는 승인이다. `QUIT_PAYMENT`는 결제 화면 중단, `FAIL_AUTH_PASSWORD`·`FAIL_PAYMENT`는 거절이다. `CANCEL_PAYMENT`와 누적 취소액 전액 일치를 확인하면 환불 성공이다. | 저장한 `tid`로 주문을 조회하고 결과 확인 후에만 상태를 반영한다. 성공 여부를 확인하기 전에는 새 취소 요청을 발행하지 않는다. [주문 조회](https://developers.kakaopay.com/docs/payment/online/payment-detail) · [결제 취소](https://developers.kakaopay.com/docs/payment/online/cancellation) |
| 토스페이먼츠 | `DONE`은 승인, `ABORTED`·`EXPIRED`는 거절이다. `CANCELED`이며 잔액이 0이고 전액 취소 내역을 확인하면 환불 성공이다. `PARTIAL_CANCELED`는 전액 환불 성공 조건을 충족하지 않는다. | 저장한 외부 결제 또는 주문 식별자로 상태를 조회한다. 승인·환불 재전송에는 해당 시도와 동일한 공급자 멱등 키를 사용한다. [토스페이먼츠 결제 상태](https://docs.tosspayments.com/reference) · [멱등 요청](https://docs.tosspayments.com/reference/using-api/security-trust) |

<a id="post-api-payments"></a>

### `POST /api/payments`

기능 BIL-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 요청 헤더 | `Idempotency-Key` | 문자열 | 필수 | 1~100자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `provider` | 문자열 | 필수 | `KAKAOPAY`, `TOSS_PAYMENTS` · 사용하는 외부 제공자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 또는 200 | 정수 | 필수 | 새 결제 준비는 201, 같은 요청 키로 준비 결과를 조회하면 200 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |
| 응답 본문 | `data.provider` | 문자열 | 필수 | `KAKAOPAY`, `TOSS_PAYMENTS` · 사용하는 외부 제공자 |
| 응답 본문 | `data.amount` | 정수 | 필수 | 64비트 양의 정수 · 원 단위 금액 |
| 응답 본문 | `data.checkout` | 객체 | 필수 | 결제사별 결제창 호출 정보 |
| 응답 본문 | `data.checkout.redirectUrl` | 문자열 | 필수 · 카카오페이 | HTTPS 절대 주소 · 카카오페이 결제 화면 주소 |
| 응답 본문 | `data.checkout.orderId` | 문자열 | 필수 · 토스페이먼츠 | 영문 대소문자·숫자·`-`·`_`·`=`로 구성된 6~64자 · 발주 또는 결제 주문 식별자 |
| 응답 본문 | `data.checkout.orderName` | 문자열 | 필수 · 토스페이먼츠 | 1~100자 · 토스페이먼츠 결제창에 표시할 상품명 |
| 응답 본문 | `data.checkout.successUrl` | 문자열 | 필수 · 토스페이먼츠 | HTTPS 절대 주소 · 토스페이먼츠 인증 성공 반환 주소 |
| 응답 본문 | `data.checkout.failUrl` | 문자열 | 필수 · 토스페이먼츠 | HTTPS 절대 주소 · 토스페이먼츠 인증 실패 반환 주소 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 409 | `CONFLICT` | 동일 요청 키에 다른 결제사를 지정함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |
| 503 | `PAYMENT_RESULT_UNCONFIRMED` | 결제사 결과를 확정할 수 없어 동일 요청으로 재확인이 필요함 |

---

<a id="post-api-payments-paymentid-approve"></a>

### `POST /api/payments/{paymentId}/approve`

기능 BIL-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `pgToken` | 문자열 | 필수 · 카카오페이 | 비어 있지 않은 토큰 · 카카오페이 인증 반환값 `pg_token` |
| 요청 본문 | `paymentKey` | 문자열 | 필수 · 토스페이먼츠 | 1~200자 · 토스페이먼츠 결제 조회·승인 식별자 |
| 요청 본문 | `orderId` | 문자열 | 필수 · 토스페이먼츠 | 영문 대소문자·숫자·`-`·`_`·`=`로 구성된 6~64자 · 발주 또는 결제 주문 식별자 |
| 요청 본문 | `amount` | 정수 | 필수 · 토스페이먼츠 | 64비트 양의 정수 · 원 단위 금액 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |
| 응답 본문 | `data.provider` | 문자열 | 필수 | `KAKAOPAY`, `TOSS_PAYMENTS` · 사용하는 외부 제공자 |
| 응답 본문 | `data.amount` | 정수 | 필수 | 64비트 양의 정수 · 원 단위 금액 |
| 응답 본문 | `data.status` | 문자열 | 필수 | `PENDING`, `APPROVED`, `FAILED` · 조회 시점에 기록된 도메인 상태 |
| 응답 본문 | `data.failureCode` | 문자열 | 필수 · null 허용 | `PAYMENT_DECLINED`, `PAYMENT_CANCELLED` · 결제 실패·취소 코드. 실패 상태가 아니면 null |
| 응답 본문 | `data.entitlement` | 객체 | 필수 · null 허용 | 이 결제로 부여된 이용권 기간 정보. 미부여 시 null |
| 응답 본문 | `data.entitlement.acquiredAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 획득 시각 |
| 응답 본문 | `data.entitlement.startsAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 적용 시작 시각 |
| 응답 본문 | `data.entitlement.expiresAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 만료 시각 |
| 응답 본문 | `data.refundStatus` | 문자열 | 필수 · null 허용 | `SUCCEEDED`, `FAILED` · 마지막 확정 환불 결과. 없으면 null |
| 응답 본문 | `data.refundable` | 불리언 | 필수 | true 또는 false · 조회 시점의 전액 환불 자격. 실제 요청에서 다시 검사 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `CONFLICT` | 대상 결제에 다른 거래를 연결하려고 함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함. 결제사 승인 후 내부 저장 실패 시 공개 메시지는 `문의해주세요.` |
| 503 | `PAYMENT_RESULT_UNCONFIRMED` | 결제사 결과를 확정할 수 없어 동일 요청으로 재확인이 필요함 |

---

<a id="post-api-payments-paymentid-checkout-cancellation"></a>

### `POST /api/payments/{paymentId}/checkout-cancellation`

기능 BIL-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |
| 응답 본문 | `data.provider` | 문자열 | 필수 | `KAKAOPAY`, `TOSS_PAYMENTS` · 사용하는 외부 제공자 |
| 응답 본문 | `data.amount` | 정수 | 필수 | 64비트 양의 정수 · 원 단위 금액 |
| 응답 본문 | `data.status` | 문자열 | 필수 | `PENDING`, `APPROVED`, `FAILED` · 조회 시점에 기록된 도메인 상태 |
| 응답 본문 | `data.failureCode` | 문자열 | 필수 · null 허용 | `PAYMENT_DECLINED`, `PAYMENT_CANCELLED` · 결제 실패·취소 코드. 실패 상태가 아니면 null |
| 응답 본문 | `data.entitlement` | 객체 | 필수 · null 허용 | 이 결제로 부여된 이용권 기간 정보. 미부여 시 null |
| 응답 본문 | `data.entitlement.acquiredAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 획득 시각 |
| 응답 본문 | `data.entitlement.startsAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 적용 시작 시각 |
| 응답 본문 | `data.entitlement.expiresAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 만료 시각 |
| 응답 본문 | `data.refundStatus` | 문자열 | 필수 · null 허용 | `SUCCEEDED`, `FAILED` · 마지막 확정 환불 결과. 없으면 null |
| 응답 본문 | `data.refundable` | 불리언 | 필수 | true 또는 false · 조회 시점의 전액 환불 자격. 실제 요청에서 다시 검사 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |
| 503 | `PAYMENT_RESULT_UNCONFIRMED` | 결제사 결과를 확정할 수 없어 동일 요청으로 재확인이 필요함 |

---

<a id="post-api-payments-paymentid-checkout-failure"></a>

### `POST /api/payments/{paymentId}/checkout-failure`

기능 BIL-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |
| 응답 본문 | `data.provider` | 문자열 | 필수 | `KAKAOPAY`, `TOSS_PAYMENTS` · 사용하는 외부 제공자 |
| 응답 본문 | `data.amount` | 정수 | 필수 | 64비트 양의 정수 · 원 단위 금액 |
| 응답 본문 | `data.status` | 문자열 | 필수 | `PENDING`, `APPROVED`, `FAILED` · 조회 시점에 기록된 도메인 상태 |
| 응답 본문 | `data.failureCode` | 문자열 | 필수 · null 허용 | `PAYMENT_DECLINED`, `PAYMENT_CANCELLED` · 결제 실패·취소 코드. 실패 상태가 아니면 null |
| 응답 본문 | `data.entitlement` | 객체 | 필수 · null 허용 | 이 결제로 부여된 이용권 기간 정보. 미부여 시 null |
| 응답 본문 | `data.entitlement.acquiredAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 획득 시각 |
| 응답 본문 | `data.entitlement.startsAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 적용 시작 시각 |
| 응답 본문 | `data.entitlement.expiresAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 만료 시각 |
| 응답 본문 | `data.refundStatus` | 문자열 | 필수 · null 허용 | `SUCCEEDED`, `FAILED` · 마지막 확정 환불 결과. 없으면 null |
| 응답 본문 | `data.refundable` | 불리언 | 필수 | true 또는 false · 조회 시점의 전액 환불 자격. 실제 요청에서 다시 검사 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |
| 503 | `PAYMENT_RESULT_UNCONFIRMED` | 결제사 결과를 확정할 수 없어 동일 요청으로 재확인이 필요함 |

---

<a id="get-api-payments"></a>

### `GET /api/payments`

기능 BIL-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 쿼리 | `page` | 정수 | 선택 | 64비트 정수 · 0 이상 · 기본값 0 |
| 쿼리 | `size` | 정수 | 선택 | 1~100 · 기본값 20 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |
| 응답 본문 | `data.items[].provider` | 문자열 | 필수 | `KAKAOPAY`, `TOSS_PAYMENTS` · 사용하는 외부 제공자 |
| 응답 본문 | `data.items[].amount` | 정수 | 필수 | 64비트 양의 정수 · 원 단위 금액 |
| 응답 본문 | `data.items[].status` | 문자열 | 필수 | `PENDING`, `APPROVED`, `FAILED` · 조회 시점에 기록된 도메인 상태 |
| 응답 본문 | `data.items[].failureCode` | 문자열 | 필수 · null 허용 | `PAYMENT_DECLINED`, `PAYMENT_CANCELLED` · 결제 실패·취소 코드. 실패 상태가 아니면 null |
| 응답 본문 | `data.items[].entitlement` | 객체 | 필수 · null 허용 | 이 결제로 부여된 이용권 기간 정보. 미부여 시 null |
| 응답 본문 | `data.items[].entitlement.acquiredAt` | 문자열 | 필수 · `data.items[].entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 획득 시각 |
| 응답 본문 | `data.items[].entitlement.startsAt` | 문자열 | 필수 · `data.items[].entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 적용 시작 시각 |
| 응답 본문 | `data.items[].entitlement.expiresAt` | 문자열 | 필수 · `data.items[].entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 만료 시각 |
| 응답 본문 | `data.items[].refundStatus` | 문자열 | 필수 · null 허용 | `SUCCEEDED`, `FAILED` · 마지막 확정 환불 결과. 없으면 null |
| 응답 본문 | `data.items[].refundable` | 불리언 | 필수 | true 또는 false · 조회 시점의 전액 환불 자격. 실제 요청에서 다시 검사 |
| 응답 본문 | `data.page` | 정수 | 필수 | 64비트 정수 · 0 이상 · 0부터 시작하는 페이지 번호 |
| 응답 본문 | `data.size` | 정수 | 필수 | 64비트 정수 · 0 이상 · 페이지당 항목 수 |
| 응답 본문 | `data.totalElements` | 정수 | 필수 | 64비트 정수 · 0 이상 · 조건에 해당하는 전체 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-payments-paymentid"></a>

### `GET /api/payments/{paymentId}`

기능 BIL-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |
| 응답 본문 | `data.provider` | 문자열 | 필수 | `KAKAOPAY`, `TOSS_PAYMENTS` · 사용하는 외부 제공자 |
| 응답 본문 | `data.amount` | 정수 | 필수 | 64비트 양의 정수 · 원 단위 금액 |
| 응답 본문 | `data.status` | 문자열 | 필수 | `PENDING`, `APPROVED`, `FAILED` · 조회 시점에 기록된 도메인 상태 |
| 응답 본문 | `data.failureCode` | 문자열 | 필수 · null 허용 | `PAYMENT_DECLINED`, `PAYMENT_CANCELLED` · 결제 실패·취소 코드. 실패 상태가 아니면 null |
| 응답 본문 | `data.entitlement` | 객체 | 필수 · null 허용 | 이 결제로 부여된 이용권 기간 정보. 미부여 시 null |
| 응답 본문 | `data.entitlement.acquiredAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 획득 시각 |
| 응답 본문 | `data.entitlement.startsAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 적용 시작 시각 |
| 응답 본문 | `data.entitlement.expiresAt` | 문자열 | 필수 · `data.entitlement`이 있는 경우 | 오프셋을 포함한 ISO 8601 시각 · 이용권 만료 시각 |
| 응답 본문 | `data.refundStatus` | 문자열 | 필수 · null 허용 | `SUCCEEDED`, `FAILED` · 마지막 확정 환불 결과. 없으면 null |
| 응답 본문 | `data.refundable` | 불리언 | 필수 | true 또는 false · 조회 시점의 전액 환불 자격. 실제 요청에서 다시 검사 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-payments-paymentid-refunds"></a>

### `POST /api/payments/{paymentId}/refunds`

기능 BIL-002 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |
| 요청 헤더 | `Idempotency-Key` | 문자열 | 필수 | 1~100자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.refundId` | 정수 | 필수 | 64비트 양의 정수 · 환불 시도 식별자 |
| 응답 본문 | `data.paymentId` | 정수 | 필수 | 64비트 양의 정수 · StockFlow 결제 식별자 |
| 응답 본문 | `data.status` | 문자열 | 필수 | `SUCCEEDED`, `FAILED` · 조회 시점에 기록된 도메인 상태 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `REFUND_NOT_ELIGIBLE` | 최신 이용권 전액 환불 또는 24시간 조건을 충족하지 못함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |
| 503 | `PAYMENT_RESULT_UNCONFIRMED` | 결제사 결과를 확정할 수 없어 동일 요청으로 재확인이 필요함 |

---

<a id="get-api-entitlements-current"></a>

### `GET /api/entitlements/current`

기능 BIL-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.state` | 문자열 | 필수 | `NOT_PURCHASED`, `ACTIVE`, `INACTIVE` · 이용권 상태 또는 OAuth 요청의 일회성 검증값 |
| 응답 본문 | `data.finalExpiresAt` | 문자열 | 필수 · null 허용 | 오프셋을 포함한 ISO 8601 시각 · 유효한 이용권들의 최종 만료 시각. 유효한 이용권이 없으면 null |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

## 대시보드와 매장 설정

- 대시보드는 이번 달을 포함한 최근 6개월을 기본으로 월 오름차순 반환한다. 집계할 기록이 없는 달은 `revenue: 0`, `itemSales: []`다. 조회 범위의 양 끝을 포함한다. 회전율의 산정 불가 값은 null이다.
- 시즌은 유효한 날짜만 허용하며 매장 내 날짜가 겹치면 입력 오류다. 납품 소요량 기준에는 `leadTimeDays`가 필요하다. 회전율 `CUSTOM`에는 `customFormula`를 받는다. 허용 변수는 `NET_SALES`, `CONSUMPTION_ISSUES`, `AVERAGE_CLOSING_STOCK`이다. 문법·변수 오류는 `400 VALIDATION_FAILED`의 `customFormula` 필드 오류, 조회 중 계산 불가는 `200`과 `turnover=null`이다.

<a id="get-api-stores-storeid-dashboard"></a>

### `GET /api/stores/{storeId}/dashboard`

기능 ANA-002 · 접근 소유 점주 또는 유효한 이용권과 대시보드 권한이 있는 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 쿼리 | `fromMonth` | 문자열 | 선택 | 한국 업무 월 · `YYYY-MM` · 한국 업무 월 기준 시작 월. 종료 월과 함께 지정 |
| 쿼리 | `toMonth` | 문자열 | 선택 | 한국 업무 월 · `YYYY-MM` · 한국 업무 월 기준 종료 월. 시작 월과 함께 지정 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.months` | 객체 배열 | 필수 | 월별 운영 집계 목록 |
| 응답 본문 | `data.months[].month` | 문자열 | 필수 | 한국 업무 월 · `YYYY-MM` · 한국 업무 기준 집계 월 |
| 응답 본문 | `data.months[].revenue` | 정수 | 필수 | 64비트 부호 있는 정수 · 월별 매출 합계(원). 조정액은 음수 가능 |
| 응답 본문 | `data.months[].itemSales` | 객체 배열 | 필수 | 품목별 월 순판매량 목록 |
| 응답 본문 | `data.months[].itemSales[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.months[].itemSales[].unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.months[].itemSales[].quantity` | 정수 | 필수 | 64비트 부호 있는 정수 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-items-itemid-turnover"></a>

### `GET /api/stores/{storeId}/items/{itemId}/turnover`

기능 ANA-001 · 접근 소유 점주 또는 유효한 이용권과 대시보드 권한이 있는 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 쿼리 | `fromDate` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 시작일. 포함 |
| 쿼리 | `toDate` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 종료일. 포함 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 · `CUSTOM`에서는 `numerator=null`. 해당 기간에 계산할 재고 데이터가 없으면 `averageClosingStock=null`. |
| 응답 본문 | `data.itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.unit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목의 기준 단위 |
| 응답 본문 | `data.turnover` | 숫자 | 필수 · null 허용 | JSON 숫자 · 회전율. 산출 불가이면 null |
| 응답 본문 | `data.numerator` | 숫자 | 필수 · null 허용 | JSON 숫자 · 기본 수식의 분자. 사용자 수식은 null |
| 응답 본문 | `data.averageClosingStock` | 숫자 | 필수 · null 허용 | JSON 숫자 · 일마감 평균 재고. 계산할 데이터가 없으면 null |
| 응답 본문 | `data.netSales` | 정수 | 필수 | 64비트 부호 있는 정수 · 조회 기간 순판매량 |
| 응답 본문 | `data.consumptionIssues` | 정수 | 필수 | 64비트 부호 있는 정수 · 조회 기간 소비 출고량 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-settings-stock-alerts"></a>

### `GET /api/stores/{storeId}/settings/stock-alerts`

기능 NTF-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.headerEnabled` | 불리언 | 필수 | true 또는 false · 헤더 재고 알림 사용 여부 |
| 응답 본문 | `data.emailEnabled` | 불리언 | 필수 | true 또는 false · 이메일 재고 알림 사용 여부 |
| 응답 본문 | `data.dailySendAt` | 문자열 | 필수 | 한국 업무 시각 · `HH:mm` · 한국 시간 기준 일일 재고 알림 시각 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-stores-storeid-settings-stock-alerts"></a>

### `PUT /api/stores/{storeId}/settings/stock-alerts`

기능 NTF-001 · 접근 첫 결제 전이거나 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `headerEnabled` | 불리언 | 필수 | true 또는 false · 헤더 재고 알림 사용 여부 |
| 요청 본문 | `emailEnabled` | 불리언 | 필수 | true 또는 false · 이메일 재고 알림 사용 여부 |
| 요청 본문 | `dailySendAt` | 문자열 | 필수 | 한국 업무 시각 · `HH:mm` · 한국 시간 기준 일일 재고 알림 시각 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.headerEnabled` | 불리언 | 필수 | true 또는 false · 헤더 재고 알림 사용 여부 |
| 응답 본문 | `data.emailEnabled` | 불리언 | 필수 | true 또는 false · 이메일 재고 알림 사용 여부 |
| 응답 본문 | `data.dailySendAt` | 문자열 | 필수 | 한국 업무 시각 · `HH:mm` · 한국 시간 기준 일일 재고 알림 시각 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-settings-seasons"></a>

### `GET /api/stores/{storeId}/settings/seasons`

기능 STR-003 · REC-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.seasons` | 객체 배열 | 필수 | 설정할 시즌 목록 전체 |
| 응답 본문 | `data.seasons[].name` | 문자열 | 필수 | 1~50자 · 화면 표시 이름 |
| 응답 본문 | `data.seasons[].startMonth` | 정수 | 필수 | 1~12 · 시즌 시작 월 |
| 응답 본문 | `data.seasons[].startDay` | 정수 | 필수 | 1~31 · 시즌 시작 일 |
| 응답 본문 | `data.seasons[].endMonth` | 정수 | 필수 | 1~12 · 시즌 종료 월 |
| 응답 본문 | `data.seasons[].endDay` | 정수 | 필수 | 1~31 · 시즌 종료 일 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-stores-storeid-settings-seasons"></a>

### `PUT /api/stores/{storeId}/settings/seasons`

기능 STR-003 · REC-001 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `seasons` | 객체 배열 | 필수 | 설정할 시즌 목록 전체 |
| 요청 본문 | `seasons[].name` | 문자열 | 필수 | 1~50자 · 화면 표시 이름 |
| 요청 본문 | `seasons[].startMonth` | 정수 | 필수 | 1~12 · 시즌 시작 월 |
| 요청 본문 | `seasons[].startDay` | 정수 | 필수 | 1~31 · 시즌 시작 일 |
| 요청 본문 | `seasons[].endMonth` | 정수 | 필수 | 1~12 · 시즌 종료 월 |
| 요청 본문 | `seasons[].endDay` | 정수 | 필수 | 1~31 · 시즌 종료 일 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.seasons` | 객체 배열 | 필수 | 설정할 시즌 목록 전체 |
| 응답 본문 | `data.seasons[].name` | 문자열 | 필수 | 1~50자 · 화면 표시 이름 |
| 응답 본문 | `data.seasons[].startMonth` | 정수 | 필수 | 1~12 · 시즌 시작 월 |
| 응답 본문 | `data.seasons[].startDay` | 정수 | 필수 | 1~31 · 시즌 시작 일 |
| 응답 본문 | `data.seasons[].endMonth` | 정수 | 필수 | 1~12 · 시즌 종료 월 |
| 응답 본문 | `data.seasons[].endDay` | 정수 | 필수 | 1~31 · 시즌 종료 일 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-items-itemid-reorder-settings"></a>

### `GET /api/stores/{storeId}/items/{itemId}/reorder-settings`

기능 REC-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.lookbackDays` | 정수 | 필수 | 1~32767 · 소모량 참조 기간의 일수 |
| 응답 본문 | `data.coverageDays` | 정수 | 필수 | 1~32767 · 추가 발주로 확보할 기간의 일수 |
| 응답 본문 | `data.leadTimeDays` | 정수 | 필수 · null 허용 | 0~32767 · 납품 소요 기간의 일수. 납품 소요량 기준 안전재고일 때 필수 |
| 응답 본문 | `data.shelfLifeDays` | 정수 | 필수 · null 허용 | 1~32767 · 품목의 유통기한 일수 |
| 응답 본문 | `data.forecastBasis` | 문자열 | 필수 | `DAILY_AVERAGE`, `MONTHLY_AVERAGE` · 예상 소모량 산정의 평균 단위 |
| 응답 본문 | `data.safetyStockBasis` | 문자열 | 필수 | `DAILY_CONSUMPTION_PERCENT`, `LEAD_TIME_CONSUMPTION_PERCENT` · 안전재고를 계산하는 기준 |
| 응답 본문 | `data.safetyStockRate` | 숫자 | 필수 | 0~1 · 소수점 최대 4자리 · 안전재고 비율. 25%는 0.25 |
| 응답 본문 | `data.minimumOrderQuantity` | 정수 | 필수 | 64비트 양의 정수 · 최소 발주 수량 |
| 응답 본문 | `data.orderMultiple` | 정수 | 필수 | 64비트 양의 정수 · 발주 수량을 올림하는 단위 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-stores-storeid-items-itemid-reorder-settings"></a>

### `PUT /api/stores/{storeId}/items/{itemId}/reorder-settings`

기능 REC-001 · 접근 첫 결제 전이거나 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `lookbackDays` | 정수 | 필수 | 1~32767 · 소모량 참조 기간의 일수 |
| 요청 본문 | `coverageDays` | 정수 | 필수 | 1~32767 · 추가 발주로 확보할 기간의 일수 |
| 요청 본문 | `leadTimeDays` | 정수 | 필수 · null 허용 | 0~32767 · 납품 소요 기간의 일수. 납품 소요량 기준 안전재고일 때 필수 |
| 요청 본문 | `shelfLifeDays` | 정수 | 필수 · null 허용 | 1~32767 · 품목의 유통기한 일수 |
| 요청 본문 | `forecastBasis` | 문자열 | 필수 | `DAILY_AVERAGE`, `MONTHLY_AVERAGE` · 예상 소모량 산정의 평균 단위 |
| 요청 본문 | `safetyStockBasis` | 문자열 | 필수 | `DAILY_CONSUMPTION_PERCENT`, `LEAD_TIME_CONSUMPTION_PERCENT` · 안전재고를 계산하는 기준 |
| 요청 본문 | `safetyStockRate` | 숫자 | 필수 | 0~1 · 소수점 최대 4자리 · 안전재고 비율. 25%는 0.25 |
| 요청 본문 | `minimumOrderQuantity` | 정수 | 필수 | 64비트 양의 정수 · 최소 발주 수량 |
| 요청 본문 | `orderMultiple` | 정수 | 필수 | 64비트 양의 정수 · 발주 수량을 올림하는 단위 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.lookbackDays` | 정수 | 필수 | 1~32767 · 소모량 참조 기간의 일수 |
| 응답 본문 | `data.coverageDays` | 정수 | 필수 | 1~32767 · 추가 발주로 확보할 기간의 일수 |
| 응답 본문 | `data.leadTimeDays` | 정수 | 필수 · null 허용 | 0~32767 · 납품 소요 기간의 일수. 납품 소요량 기준 안전재고일 때 필수 |
| 응답 본문 | `data.shelfLifeDays` | 정수 | 필수 · null 허용 | 1~32767 · 품목의 유통기한 일수 |
| 응답 본문 | `data.forecastBasis` | 문자열 | 필수 | `DAILY_AVERAGE`, `MONTHLY_AVERAGE` · 예상 소모량 산정의 평균 단위 |
| 응답 본문 | `data.safetyStockBasis` | 문자열 | 필수 | `DAILY_CONSUMPTION_PERCENT`, `LEAD_TIME_CONSUMPTION_PERCENT` · 안전재고를 계산하는 기준 |
| 응답 본문 | `data.safetyStockRate` | 숫자 | 필수 | 0~1 · 소수점 최대 4자리 · 안전재고 비율. 25%는 0.25 |
| 응답 본문 | `data.minimumOrderQuantity` | 정수 | 필수 | 64비트 양의 정수 · 최소 발주 수량 |
| 응답 본문 | `data.orderMultiple` | 정수 | 필수 | 64비트 양의 정수 · 발주 수량을 올림하는 단위 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-items-itemid-turnover-settings"></a>

### `GET /api/stores/{storeId}/items/{itemId}/turnover-settings`

기능 ANA-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.templateCode` | 문자열 | 필수 | `NET_SALES`, `CONSUMPTION_ISSUES`, `CUSTOM` · 회전율 수식 템플릿 |
| 응답 본문 | `data.customFormula` | 문자열 | 필수 · null 허용 | 1~500자 · 직접 입력한 회전율 수식. `CUSTOM`을 선택하면 필수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-stores-storeid-items-itemid-turnover-settings"></a>

### `PUT /api/stores/{storeId}/items/{itemId}/turnover-settings`

기능 ANA-001 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `templateCode` | 문자열 | 필수 | `NET_SALES`, `CONSUMPTION_ISSUES`, `CUSTOM` · 회전율 수식 템플릿 |
| 요청 본문 | `customFormula` | 문자열 | 필수 · null 허용 | 1~500자 · 직접 입력한 회전율 수식. `CUSTOM`을 선택하면 필수 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.templateCode` | 문자열 | 필수 | `NET_SALES`, `CONSUMPTION_ISSUES`, `CUSTOM` · 회전율 수식 템플릿 |
| 응답 본문 | `data.customFormula` | 문자열 | 필수 · null 허용 | 1~500자 · 직접 입력한 회전율 수식. `CUSTOM`을 선택하면 필수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

## 점포 등록과 첫 설정

- 점포·품목·초기 재고를 처음 저장할 때 대응 단계의 완료 시각을 기록한다. 추천·알림은 기본값 사용 또는 설정 변경 후 확인 요청을 받으면 완료한다. 같은 확인 요청은 완료 시각을 유지한다.
- 점포 목록은 등록 최신순이다. 상권 정보는 선택이며 체크리스트 완료 여부에 영향을 주지 않는다. 첫 결제 전 계정의 허용 범위는 접근 표의 `설정 점주`를 적용한다.

<a id="get-api-stores"></a>

### `GET /api/stores`

기능 STR-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 쿼리 | `page` | 정수 | 선택 | 64비트 정수 · 0 이상 · 기본값 0 |
| 쿼리 | `size` | 정수 | 선택 | 1~100 · 기본값 20 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.items[].name` | 문자열 | 필수 | 1~100자 · 화면 표시 이름 |
| 응답 본문 | `data.items[].areaCode` | 문자열 | 필수 · null 허용 | 1~64자 · 상권 지역 코드 |
| 응답 본문 | `data.items[].salesBand` | 문자열 | 필수 · null 허용 | 1~32자 · 매출 수준 구간 코드 |
| 응답 본문 | `data.items[].sizeBand` | 문자열 | 필수 · null 허용 | 1~32자 · 점포 규모 구간 코드 |
| 응답 본문 | `data.page` | 정수 | 필수 | 64비트 정수 · 0 이상 · 0부터 시작하는 페이지 번호 |
| 응답 본문 | `data.size` | 정수 | 필수 | 64비트 정수 · 0 이상 · 페이지당 항목 수 |
| 응답 본문 | `data.totalElements` | 정수 | 필수 | 64비트 정수 · 0 이상 · 조건에 해당하는 전체 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores"></a>

### `POST /api/stores`

기능 STR-001 · 접근 첫 결제 전이거나 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `name` | 문자열 | 필수 | 1~100자 · 화면 표시 이름 |
| 요청 본문 | `areaCode` | 문자열 | 선택 · null 허용 | 1~64자 · 상권 지역 코드 |
| 요청 본문 | `salesBand` | 문자열 | 선택 · null 허용 | 1~32자 · 매출 수준 구간 코드 |
| 요청 본문 | `sizeBand` | 문자열 | 선택 · null 허용 | 1~32자 · 점포 규모 구간 코드 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.name` | 문자열 | 필수 | 1~100자 · 화면 표시 이름 |
| 응답 본문 | `data.areaCode` | 문자열 | 필수 · null 허용 | 1~64자 · 상권 지역 코드 |
| 응답 본문 | `data.salesBand` | 문자열 | 필수 · null 허용 | 1~32자 · 매출 수준 구간 코드 |
| 응답 본문 | `data.sizeBand` | 문자열 | 필수 · null 허용 | 1~32자 · 점포 규모 구간 코드 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid"></a>

### `GET /api/stores/{storeId}`

기능 STR-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.name` | 문자열 | 필수 | 1~100자 · 화면 표시 이름 |
| 응답 본문 | `data.areaCode` | 문자열 | 필수 · null 허용 | 1~64자 · 상권 지역 코드 |
| 응답 본문 | `data.salesBand` | 문자열 | 필수 · null 허용 | 1~32자 · 매출 수준 구간 코드 |
| 응답 본문 | `data.sizeBand` | 문자열 | 필수 · null 허용 | 1~32자 · 점포 규모 구간 코드 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-stores-storeid"></a>

### `PUT /api/stores/{storeId}`

기능 STR-003 · 접근 첫 결제 전이거나 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `name` | 문자열 | 필수 | 1~100자 · 화면 표시 이름 |
| 요청 본문 | `areaCode` | 문자열 | 선택 · null 허용 | 1~64자 · 상권 지역 코드 |
| 요청 본문 | `salesBand` | 문자열 | 선택 · null 허용 | 1~32자 · 매출 수준 구간 코드 |
| 요청 본문 | `sizeBand` | 문자열 | 선택 · null 허용 | 1~32자 · 점포 규모 구간 코드 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.name` | 문자열 | 필수 | 1~100자 · 화면 표시 이름 |
| 응답 본문 | `data.areaCode` | 문자열 | 필수 · null 허용 | 1~64자 · 상권 지역 코드 |
| 응답 본문 | `data.salesBand` | 문자열 | 필수 · null 허용 | 1~32자 · 매출 수준 구간 코드 |
| 응답 본문 | `data.sizeBand` | 문자열 | 필수 · null 허용 | 1~32자 · 점포 규모 구간 코드 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-onboarding"></a>

### `GET /api/stores/{storeId}/onboarding`

기능 STR-004 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 응답 본문 | `data.steps` | 객체 배열 | 필수 | 점포별 첫 설정 단계 목록 |
| 응답 본문 | `data.steps[].stepCode` | 문자열 | 필수 | `STORE_REGISTRATION`, `ITEM_SETUP`, `INITIAL_STOCK`, `REORDER_SETTINGS`, `ALERT_SETTINGS` · 첫 설정 단계 코드 |
| 응답 본문 | `data.steps[].completedAt` | 문자열 | 필수 · null 허용 | 오프셋을 포함한 ISO 8601 시각 · 해당 단계의 완료 시각. 미완료는 null |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-stores-storeid-onboarding-stepcode-confirmation"></a>

### `PUT /api/stores/{storeId}/onboarding/{stepCode}/confirmation`

기능 STR-004 · 접근 첫 결제 전이거나 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `stepCode` | 문자열 | 필수 | `REORDER_SETTINGS`, `ALERT_SETTINGS` · 첫 설정 단계 코드 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 응답 본문 | `data.steps` | 객체 배열 | 필수 | 점포별 첫 설정 단계 목록 |
| 응답 본문 | `data.steps[].stepCode` | 문자열 | 필수 | `STORE_REGISTRATION`, `ITEM_SETUP`, `INITIAL_STOCK`, `REORDER_SETTINGS`, `ALERT_SETTINGS` · 첫 설정 단계 코드 |
| 응답 본문 | `data.steps[].completedAt` | 문자열 | 필수 · null 허용 | 오프셋을 포함한 ISO 8601 시각 · 해당 단계의 완료 시각. 미완료는 null |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

## 품목·거래처·발주 관리

- 품목·거래처 목록은 활성 행만 ID 내림차순으로 반환한다. 품목명 중복은 `CONFLICT`, 기존 재고 이력의 기준 단위 변경은 `ITEM_UNIT_LOCKED`다. 부족 기준이 과잉 기준을 넘으면 입력 오류다.
- 발주는 `orderedOn`, ID 내림차순이며 새 비활성 거래처·품목은 입력 오류다. 수정 시 기존의 비활성 대상은 유지할 수 있다. 삭제한 대상의 이름은 과거 발주 응답에서도 제공한다. 발주 변경은 실입고나 현재고에 영향을 주지 않는다.

<a id="get-api-stores-storeid-items"></a>

### `GET /api/stores/{storeId}/items`

기능 INV-001 · 접근 소유 점주 또는 유효한 이용권의 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 쿼리 | `page` | 정수 | 선택 | 64비트 정수 · 0 이상 · 기본값 0 |
| 쿼리 | `size` | 정수 | 선택 | 1~100 · 기본값 20 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.items[].name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 응답 본문 | `data.items[].baseUnit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목에 설정하는 기준 단위 |
| 응답 본문 | `data.items[].itemKind` | 문자열 | 필수 | `RETAIL`, `INGREDIENT` · 판매 품목 또는 원재료 구분 |
| 응답 본문 | `data.items[].defaultSaleUnitPrice` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 기본 판매 단가(원) |
| 응답 본문 | `data.items[].shortageThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 부족 상태 판단 수량 |
| 응답 본문 | `data.items[].overstockThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 과잉 상태 판단 수량 |
| 응답 본문 | `data.page` | 정수 | 필수 | 64비트 정수 · 0 이상 · 0부터 시작하는 페이지 번호 |
| 응답 본문 | `data.size` | 정수 | 필수 | 64비트 정수 · 0 이상 · 페이지당 항목 수 |
| 응답 본문 | `data.totalElements` | 정수 | 필수 | 64비트 정수 · 0 이상 · 조건에 해당하는 전체 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores-storeid-items"></a>

### `POST /api/stores/{storeId}/items`

기능 INV-001 · 접근 첫 결제 전이거나 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 요청 본문 | `baseUnit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목에 설정하는 기준 단위 |
| 요청 본문 | `itemKind` | 문자열 | 필수 | `RETAIL`, `INGREDIENT` · 판매 품목 또는 원재료 구분 |
| 요청 본문 | `defaultSaleUnitPrice` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 기본 판매 단가(원) |
| 요청 본문 | `shortageThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 부족 상태 판단 수량 |
| 요청 본문 | `overstockThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 과잉 상태 판단 수량 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 응답 본문 | `data.baseUnit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목에 설정하는 기준 단위 |
| 응답 본문 | `data.itemKind` | 문자열 | 필수 | `RETAIL`, `INGREDIENT` · 판매 품목 또는 원재료 구분 |
| 응답 본문 | `data.defaultSaleUnitPrice` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 기본 판매 단가(원) |
| 응답 본문 | `data.shortageThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 부족 상태 판단 수량 |
| 응답 본문 | `data.overstockThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 과잉 상태 판단 수량 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `CONFLICT` | 같은 점포에 동일한 이름의 활성 품목이 있음 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-items-itemid"></a>

### `GET /api/stores/{storeId}/items/{itemId}`

기능 INV-001 · 접근 소유 점주 또는 유효한 이용권의 소속 점원.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 응답 본문 | `data.baseUnit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목에 설정하는 기준 단위 |
| 응답 본문 | `data.itemKind` | 문자열 | 필수 | `RETAIL`, `INGREDIENT` · 판매 품목 또는 원재료 구분 |
| 응답 본문 | `data.defaultSaleUnitPrice` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 기본 판매 단가(원) |
| 응답 본문 | `data.shortageThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 부족 상태 판단 수량 |
| 응답 본문 | `data.overstockThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 과잉 상태 판단 수량 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-stores-storeid-items-itemid"></a>

### `PUT /api/stores/{storeId}/items/{itemId}`

기능 INV-001 · 접근 첫 결제 전이거나 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 요청 본문 | `baseUnit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목에 설정하는 기준 단위 |
| 요청 본문 | `itemKind` | 문자열 | 필수 | `RETAIL`, `INGREDIENT` · 판매 품목 또는 원재료 구분 |
| 요청 본문 | `defaultSaleUnitPrice` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 기본 판매 단가(원) |
| 요청 본문 | `shortageThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 부족 상태 판단 수량 |
| 요청 본문 | `overstockThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 과잉 상태 판단 수량 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 응답 본문 | `data.baseUnit` | 문자열 | 필수 | `EA`, `G`, `ML` · 품목에 설정하는 기준 단위 |
| 응답 본문 | `data.itemKind` | 문자열 | 필수 | `RETAIL`, `INGREDIENT` · 판매 품목 또는 원재료 구분 |
| 응답 본문 | `data.defaultSaleUnitPrice` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 기본 판매 단가(원) |
| 응답 본문 | `data.shortageThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 부족 상태 판단 수량 |
| 응답 본문 | `data.overstockThreshold` | 정수 | 필수 · null 허용 | 64비트 정수 · 0 이상 · 과잉 상태 판단 수량 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 409 | `ITEM_UNIT_LOCKED` | 재고 이력이 있어 기준 단위를 변경할 수 없음 |
| 409 | `CONFLICT` | 같은 점포에 동일한 이름의 활성 품목이 있음 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="delete-api-stores-storeid-items-itemid"></a>

### `DELETE /api/stores/{storeId}/items/{itemId}`

기능 INV-001 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 204 | 정수 | 필수 | 처리 완료 · 본문 없음 |
| 응답 본문 | 없음 | — | — | JSON 본문을 반환하지 않는다. |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-suppliers"></a>

### `GET /api/suppliers`

기능 PUR-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 쿼리 | `page` | 정수 | 선택 | 64비트 정수 · 0 이상 · 기본값 0 |
| 쿼리 | `size` | 정수 | 선택 | 1~100 · 기본값 20 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.items[].name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 응답 본문 | `data.items[].contact` | 문자열 | 필수 · null 허용 | 1~255자 · 거래처 연락처 |
| 응답 본문 | `data.page` | 정수 | 필수 | 64비트 정수 · 0 이상 · 0부터 시작하는 페이지 번호 |
| 응답 본문 | `data.size` | 정수 | 필수 | 64비트 정수 · 0 이상 · 페이지당 항목 수 |
| 응답 본문 | `data.totalElements` | 정수 | 필수 | 64비트 정수 · 0 이상 · 조건에 해당하는 전체 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-suppliers"></a>

### `POST /api/suppliers`

기능 PUR-001 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 요청 본문 | `contact` | 문자열 | 필수 · null 허용 | 1~255자 · 거래처 연락처 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 응답 본문 | `data.contact` | 문자열 | 필수 · null 허용 | 1~255자 · 거래처 연락처 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-suppliers-supplierid"></a>

### `GET /api/suppliers/{supplierId}`

기능 PUR-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `supplierId` | 정수 | 필수 | 64비트 양의 정수 · 거래처 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 응답 본문 | `data.contact` | 문자열 | 필수 · null 허용 | 1~255자 · 거래처 연락처 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-suppliers-supplierid"></a>

### `PUT /api/suppliers/{supplierId}`

기능 PUR-001 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `supplierId` | 정수 | 필수 | 64비트 양의 정수 · 거래처 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 요청 본문 | `contact` | 문자열 | 필수 · null 허용 | 1~255자 · 거래처 연락처 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.name` | 문자열 | 필수 | 1~150자 · 화면 표시 이름 |
| 응답 본문 | `data.contact` | 문자열 | 필수 · null 허용 | 1~255자 · 거래처 연락처 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="delete-api-suppliers-supplierid"></a>

### `DELETE /api/suppliers/{supplierId}`

기능 PUR-001 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `supplierId` | 정수 | 필수 | 64비트 양의 정수 · 거래처 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 204 | 정수 | 필수 | 처리 완료 · 본문 없음 |
| 응답 본문 | 없음 | — | — | JSON 본문을 반환하지 않는다. |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-orders"></a>

### `GET /api/stores/{storeId}/orders`

기능 PUR-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 쿼리 | `page` | 정수 | 선택 | 64비트 정수 · 0 이상 · 기본값 0 |
| 쿼리 | `size` | 정수 | 선택 | 1~100 · 기본값 20 |
| 쿼리 | `fromDate` | 문자열 | 선택 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 시작일. 포함 |
| 쿼리 | `toDate` | 문자열 | 선택 | 한국 업무일 · `YYYY-MM-DD` · 한국 업무일 기준 조회 종료일. 포함 |
| 쿼리 | `itemId` | 정수 | 선택 | 64비트 양의 정수 · 품목 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.items[].supplierId` | 정수 | 필수 | 64비트 양의 정수 · 거래처 식별자 |
| 응답 본문 | `data.items[].supplierName` | 문자열 | 필수 | 1~150자 · 거래처 표시 이름 |
| 응답 본문 | `data.items[].orderedOn` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 실제로 발주한 한국 업무일 |
| 응답 본문 | `data.items[].items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.items[].items[].itemName` | 문자열 | 필수 | 1~150자 · 발주 품목의 표시 이름 |
| 응답 본문 | `data.items[].items[].quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `data.page` | 정수 | 필수 | 64비트 정수 · 0 이상 · 0부터 시작하는 페이지 번호 |
| 응답 본문 | `data.size` | 정수 | 필수 | 64비트 정수 · 0 이상 · 페이지당 항목 수 |
| 응답 본문 | `data.totalElements` | 정수 | 필수 | 64비트 정수 · 0 이상 · 조건에 해당하는 전체 건수 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="get-api-stores-storeid-orders-orderid"></a>

### `GET /api/stores/{storeId}/orders/{orderId}`

기능 PUR-001 · 접근 계정의 소유 데이터에 접근하는 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `orderId` | 정수 | 필수 | 64비트 양의 정수 · 발주 또는 결제 주문 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.supplierId` | 정수 | 필수 | 64비트 양의 정수 · 거래처 식별자 |
| 응답 본문 | `data.supplierName` | 문자열 | 필수 | 1~150자 · 거래처 표시 이름 |
| 응답 본문 | `data.orderedOn` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 실제로 발주한 한국 업무일 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.items[].itemName` | 문자열 | 필수 | 1~150자 · 발주 품목의 표시 이름 |
| 응답 본문 | `data.items[].quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="post-api-stores-storeid-orders"></a>

### `POST /api/stores/{storeId}/orders`

기능 PUR-001 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `supplierId` | 정수 | 필수 | 64비트 양의 정수 · 거래처 식별자 |
| 요청 본문 | `orderedOn` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 실제로 발주한 한국 업무일 |
| 요청 본문 | `items` | 객체 배열 | 필수 | 최소 한 항목 · 발주할 품목별 수량. 같은 품목 중복 불가 |
| 요청 본문 | `items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 요청 본문 | `items[].quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 201 | 정수 | 필수 | 생성 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.supplierId` | 정수 | 필수 | 64비트 양의 정수 · 거래처 식별자 |
| 응답 본문 | `data.supplierName` | 문자열 | 필수 | 1~150자 · 거래처 표시 이름 |
| 응답 본문 | `data.orderedOn` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 실제로 발주한 한국 업무일 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.items[].itemName` | 문자열 | 필수 | 1~150자 · 발주 품목의 표시 이름 |
| 응답 본문 | `data.items[].quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="put-api-stores-storeid-orders-orderid"></a>

### `PUT /api/stores/{storeId}/orders/{orderId}`

기능 PUR-001 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `orderId` | 정수 | 필수 | 64비트 양의 정수 · 발주 또는 결제 주문 식별자 |
| 요청 헤더 | `Content-Type` | 문자열 | 필수 | `application/json` |
| 요청 본문 | `supplierId` | 정수 | 필수 | 64비트 양의 정수 · 거래처 식별자 |
| 요청 본문 | `orderedOn` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 실제로 발주한 한국 업무일 |
| 요청 본문 | `items` | 객체 배열 | 필수 | 최소 한 항목 · 발주할 품목별 수량. 같은 품목 중복 불가 |
| 요청 본문 | `items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 요청 본문 | `items[].quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 200 | 정수 | 필수 | 정상 조회 또는 처리 완료 |
| 응답 본문 | `status` | 정수 | 필수 | 실제 HTTP 상태와 동일 |
| 응답 본문 | `code` | 문자열 | 필수 | `SUCCESS` |
| 응답 본문 | `message` | 문자열 | 필수 | 공개 성공 메시지 |
| 응답 본문 | `data` | 객체 | 필수 | 이 요청의 결과 |
| 응답 본문 | `data.id` | 정수 | 필수 | 64비트 양의 정수 · 이 작업이 조회하거나 생성한 레코드 식별자 |
| 응답 본문 | `data.supplierId` | 정수 | 필수 | 64비트 양의 정수 · 거래처 식별자 |
| 응답 본문 | `data.supplierName` | 문자열 | 필수 | 1~150자 · 거래처 표시 이름 |
| 응답 본문 | `data.orderedOn` | 문자열 | 필수 | 한국 업무일 · `YYYY-MM-DD` · 실제로 발주한 한국 업무일 |
| 응답 본문 | `data.items` | 객체 배열 | 필수 | 조회 결과 또는 등록할 항목 목록 |
| 응답 본문 | `data.items[].itemId` | 정수 | 필수 | 64비트 양의 정수 · 품목 식별자 |
| 응답 본문 | `data.items[].itemName` | 문자열 | 필수 | 1~150자 · 발주 품목의 표시 이름 |
| 응답 본문 | `data.items[].quantity` | 정수 | 필수 | 64비트 양의 정수 · 해당 품목의 기준 단위 수량 |
| 응답 본문 | `errors` | 배열 | 필수 | 성공 응답은 빈 배열 |
| 응답 본문 | `traceId` | 문자열 | 필수 | 서버 요청 추적 식별자 |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

<a id="delete-api-stores-storeid-orders-orderid"></a>

### `DELETE /api/stores/{storeId}/orders/{orderId}`

기능 PUR-001 · 접근 유효한 이용권이 있는 소유 점주.

#### 요청 필드

| 위치 | 필드 | 타입 | 입력 조건 | 제약과 의미 |
|---|---|---|---|---|
| 요청 헤더 | `Authorization` | 문자열 | 필수 | `Bearer <accessToken>` |
| 경로 | `storeId` | 정수 | 필수 | 64비트 양의 정수 · 대상 점포 식별자 |
| 경로 | `orderId` | 정수 | 필수 | 64비트 양의 정수 · 발주 또는 결제 주문 식별자 |

#### 응답 필드

| 위치 | 필드 | 타입 | 반환 조건 | 값과 의미 |
|---|---|---|---|---|
| 응답 상태 | 204 | 정수 | 필수 | 처리 완료 · 본문 없음 |
| 응답 본문 | 없음 | — | — | JSON 본문을 반환하지 않는다. |

#### 실패 코드

| HTTP 상태 | 공개 코드 | 발생 조건 |
|---|---|---|
| 400 | `INVALID_REQUEST` | JSON이나 요청 형식을 해석할 수 없거나 입력 타입이 맞지 않음 |
| 400 | `VALIDATION_FAILED` | 필수 필드·허용 범위·업무 입력 제약을 위반함 |
| 401 | `UNAUTHENTICATED` | 필요한 인증 정보가 없거나 만료·무효임 |
| 403 | `ACCESS_DENIED` | 계정의 역할·권한·요청 출처가 요구 규칙을 충족하지 못함 |
| 403 | `ENTITLEMENT_REQUIRED` | 유효한 이용권이 필요한 기능을 활성 이용권 없이 요청함 |
| 404 | `RESOURCE_NOT_FOUND` | 경로 또는 리소스가 없거나 현재 계정의 소유 범위를 벗어남 |
| 500 | `INTERNAL_ERROR` | 서버 내부에서 예상하지 못한 오류가 발생함 |

---

## 오류 코드의 기본 메시지

| 코드 | HTTP · 기본 메시지 |
|---|---|
| `INVALID_REQUEST` | 400 · 요청 형식이 올바르지 않습니다. |
| `VALIDATION_FAILED` | 400 · 입력값을 확인해 주세요. |
| `UNAUTHENTICATED` | 401 · 로그인이 필요합니다. |
| `ACCESS_DENIED` | 403 · 접근 권한이 없습니다. |
| `ENTITLEMENT_REQUIRED` | 403 · 이용권을 확인해 주세요. |
| `RESOURCE_NOT_FOUND` | 404 · 요청한 대상을 찾을 수 없습니다. |
| `CONFLICT` | 409 · 현재 상태에서 요청을 처리할 수 없습니다. |
| `INTERNAL_ERROR` | 500 · 요청을 처리하는 중 오류가 발생했습니다. |
| `EMAIL_VERIFICATION_COOLDOWN` | 429 · 잠시 뒤 인증 코드를 다시 요청해 주세요. |
| `EMAIL_VERIFICATION_INVALID` | 400 · 인증 코드 또는 이메일 확인 상태를 확인해 주세요. |
| `OWNER_EMAIL_DUPLICATE` | 409 · 이미 직접 가입한 이메일입니다. |
| `INVALID_CREDENTIALS` | 401 · 로그인 정보를 확인해 주세요. |
| `STAFF_LOGIN_ID_DUPLICATE` | 409 · 이미 사용 중인 점원 로그인 ID입니다. |
| `CURRENT_PASSWORD_INVALID` | 400 · 현재 비밀번호를 확인해 주세요. |
| `INITIAL_STOCK_ALREADY_STARTED` | 409 · 이미 재고 기록이 있습니다. 실사로 수량을 확인해 주세요. |
| `INSUFFICIENT_STOCK` | 409 · 현재고가 부족합니다. |
| `STOCKTAKE_STALE` | 409 · 실사 중 재고가 변경되었습니다. 수량을 다시 확인해 주세요. |
| `PAYMENT_RESULT_UNCONFIRMED` | 503 · 결제사 결과를 확인할 수 없습니다. 같은 요청으로 다시 확인해 주세요. |
| `REFUND_NOT_ELIGIBLE` | 409 · 이 결제는 현재 환불 조건을 충족하지 않습니다. |
| `ITEM_UNIT_LOCKED` | 409 · 재고 이력이 있는 품목의 기준 단위는 변경할 수 없습니다. |
