# 코드 컨벤션

이 문서는 팀원들이 **일관된 방식으로 코드를 작성하고, 서로의 코드를 쉽게 이해하고 수정할 수 있도록** 작성되었습니다.

처음부터 모든 규칙을 외울 필요는 없습니다. 개발하다가 구현 방법이 고민될 때 해당 항목을 찾아보세요.

코드 컨벤션은 팀원을 평가하거나 실수를 지적하기 위한 문서가 아닙니다. 서로 다른 개발 습관 때문에 발생하는 혼란을 줄이기 위한 공통 약속입니다.

# 공통 규칙

## 코드 문서화와 주석

### 언어별 표준 문서화 주석 작성 (필수)

팀이 직접 작성한 주요 클래스, 모듈, 메서드와 함수에는 해당 언어의 표준 문서화 형식으로 주석을 작성합니다.

| 언어 | 문서화 형식 |
|---|---|
| Java | Javadoc |
| JavaScript·TypeScript | JSDoc |
| Python | docstring |
| CSS | 구역과 공통 스타일의 목적을 설명하는 블록 주석 |
| HTML | 구조나 공통 컴포넌트의 의도를 설명하는 HTML 주석 |

문서화 주석에는 다음 내용을 필요한 범위에서 작성합니다.

- 코드의 역할과 작성 목적
- 주요 처리 과정과 업무 규칙
- 입력값과 반환값
- 호출자가 알아야 하는 예외와 부작용
- 사용 시 주의사항

Java에서 입력값, 반환값이나 호출자가 알아야 하는 예외가 있다면 `@param`, `@return`, `@throws`를 작성합니다.

자동 생성 코드, 단순 Getter·Setter, 의미가 자명한 위임 메서드와 Override는 문서화 대상에서 제외할 수 있습니다.

### 내부 로직 주석 작성 (권장)

복잡한 조건, 업무 규칙, 우회 처리와 외부 시스템 연동처럼 코드만으로 의도를 이해하기 어려운 부분에는 인라인 주석을 작성합니다.

주석은 코드가 무엇을 하는지 반복하지 않고, **해당 방식으로 구현한 이유와 주의할 점**을 설명합니다.

좋은 예:

```java
// 삭제된 회원의 이메일은 재가입에 사용할 수 없으므로
// 탈퇴 여부와 관계없이 중복 여부를 확인합니다.
```

불필요한 예:

```java
// 회원을 조회합니다.
User user = userRepository.findById(id).orElseThrow();
```

코드를 변경하여 주석과 구현이 달라지면 같은 작업에서 함께 수정합니다.

# 1. 백엔드 (Spring Boot)

## 1.1. 로깅

**프로그램의 실행 상태를 확인할 때는 `System.out.println()` 대신 로거를 사용합니다.**

로깅은 SLF4J를 기준으로 작성하며, 프로젝트에서 Lombok을 사용하는 경우 `@Slf4j`를 활용해도 좋습니다.

| 레벨 | 사용 목적 | 사용 빈도 |
|---|---|---|
| DEBUG | 개발 중 실행 흐름, 변수값, 조회 결과 등을 확인 | 개발 중 자유롭게 사용 |
| INFO | 주요 작업의 정상적인 완료, 시스템 상태 변화 | 중요한 이벤트에만 사용 |
| WARN | 요청 거절, 예상 가능한 비정상 상황 중 확인이 필요한 경우 | 필요한 경우 사용 |
| ERROR | 예상하지 못한 오류, 정상적인 처리가 불가능한 장애 | 실제 오류 발생 시 사용 |

### 로그 작성 규칙

- 임시 디버깅 로그는 자유롭게 작성하되 PR 전에 제거해주세요.
- 장애 원인 분석에 지속적으로 도움이 되는 DEBUG 로그는 남겨도 됩니다.
- 문자열을 `+`로 연결하지 않고 SLF4J의 `{}` 자리표시자를 사용합니다.
- 운영에서는 DEBUG 로그를 비활성화합니다.
- 비밀번호, 인증 토큰, 세션 ID, 이메일, 전화번호, 요청 본문 등 민감한 정보와 개인정보는 로그에 기록하지 않습니다.
- 예외 처리는 중앙에서 담당하고, 동일한 오류의 로그를 여러 계층에서 중복으로 기록하지 않습니다.

## 1.2. 패키지 구조

최상위는 도메인별로 구성하고, 도메인 내부는 역할별로 나눕니다. Controller, Service, Repository는 같은 도메인 아래에서 찾을 수 있습니다.

```text
com.stockflow.stockflow
├── _core
│   ├── config
│   └── error
├── account
│   ├── controller   AuthApiController
│   ├── service      AccountService, EmailVerification
│   ├── repository   OwnerRepository, StaffRepository
│   ├── entity       Owner, Staff, StaffAssignment
│   ├── enums        SignupMethod, ActorType
│   ├── security     AccessTokens, LoginSessions, AccountPrincipal
│   └── dto          CurrentAccount, TokenResponse
└── inventory
    ├── entity       Item, StockBalance
    ├── enums        InventoryUnit, BusinessDayType
    └── repository   ItemRepository, StockBalanceRepository
```

업무 상태나 기준 단위로 쓰는 enum은 해당 도메인의 `enums`에 둡니다. 인증 역할이나 공통 오류 코드처럼 특정 기능에 속한 enum은 해당 `security` 또는 `error` 패키지에 둡니다. 여러 클래스가 공유하는 요청·응답 타입은 `dto`에 두고, 컨트롤러 한 곳에서만 사용하는 작은 DTO는 컨트롤러 안에 둘 수 있습니다. 클래스가 있는 하위 패키지만 만듭니다.

### 공통 기능은 `_core`에 배치합니다.

`_core`에는 여러 도메인에서 공통으로 사용하는 기술적인 코드를 배치합니다.

- `config`: Spring 설정
- `error`: 공통 예외 및 예외 처리기
- `interceptor`: 요청 처리 공통 기능
- `util`: 범용 유틸리티

예를 들어 회원 등급을 계산하는 로직은 `user` 도메인에 두는 것이 적절합니다.

## 1.3. 계층 구조

**Controller, Service, Repository는 서로 다른 책임을 담당합니다.**

기본적인 처리 흐름은 다음과 같습니다.

```text
Client
   ↓
Controller
   ↓
Service
   ↓
Repository
   ↓
Database
```

### 클래스 명명 규칙

| 역할 | 규칙 | 예시 |
|---|---|---|
| Entity | 도메인명 | `Board` |
| API Controller | 도메인명 + ApiController | `BoardApiController` |
| Service | 도메인명 + Service | `BoardService` |
| Repository | 도메인명 + Repository | `BoardRepository` |
| 요청 DTO | 도메인명 + Request | `BoardRequest` |
| 응답 DTO | 도메인명 + Response | `BoardResponse` |

DTO 수가 적은 경우에는 `BoardRequest.CreateDto`, `BoardRequest.UpdateDto`와 같은 내부 정적 클래스로 정리할 수 있습니다. 도메인의 규모가 커지면 기능에 따라 `BoardCreateRequest`, `BoardUpdateRequest`처럼 클래스를 나누는 방식도 있습니다.

### Java 타입 선언

- Java 코드에서 `var`를 사용하지 않습니다. 지역 변수와 반복문 변수의 타입은 명시합니다.

### Controller

Controller가 담당하는 작업:

- URL과 HTTP Method 매핑
- 요청값 수신 및 형식 검증
- 인증된 사용자 정보 전달
- 트랜잭션 외부에서 진행할 입력값 검증(validation)
- Service 호출
- 응답 DTO 반환

Controller에서 하지 않을 작업:

- Repository 직접 호출
- 업무 규칙 및 복잡한 계산 처리
- 트랜잭션 관리
- Entity를 요청이나 응답으로 직접 사용

애플리케이션의 Controller는 `/api/**` 경로의 REST 계약을 담당합니다. 화면은 React에서 렌더링합니다.

### Service

예를 들어 다음과 같은 규칙은 Service가 담당합니다.

- 회원은 자신의 게시글만 수정할 수 있습니다.
- 재고가 부족하면 주문할 수 없습니다.
- 직접 가입 이메일의 중복은 [가입 API](api-design.md#가입인증)의 규칙을 적용합니다.

Service에서는 필요한 Repository를 호출하고, 트랜잭션 범위를 관리합니다.

HTTP 요청 객체인 `HttpServletRequest`, `HttpSession` 등에 의존하지 않도록 작성해주세요. 업무에 필요한 사용자 ID 등의 값은 Controller에서 전달하는 방식을 권장합니다.

### Repository

- Entity 조회, 저장, 삭제
- 조건 검색
- 정렬, 페이징, 집계
- 필요한 경우 사용자 정의 쿼리 작성

Repository에 업무 규칙을 작성하지 않습니다.

예를 들어 `findByEmail()`은 Repository가 담당하지만, 해당 이메일로 가입할 수 있는지를 최종 판단하는 작업은 Service가 담당합니다.

### Entity

Entity에는 데이터뿐만 아니라 자신과 밀접한 상태 변경 로직을 포함할 수 있습니다.

예를 들어 게시글 제목 변경은 다음과 같은 메서드로 표현할 수 있습니다.

Entity는 Setter 메서드를 작성하지 않는 것을 원칙으로 합니다.

```java
board.updateTitle(newTitle);
```

모든 필드에 setter를 공개하기보다는 의미 있는 상태 변경 메서드를 만드는 방식을 권장합니다.

단, Entity에 HTTP 요청 처리나 외부 API 호출 등의 역할을 추가하지 않습니다.

## 1.4. DTO와 입력값 검증

Entity를 직접 노출하면 내부 데이터 구조가 API와 강하게 결합되고, 의도하지 않은 필드가 노출될 수 있습니다.

### DTO 작성 규칙

- 요청과 응답 DTO를 구분합니다.
- 필요한 필드만 선언합니다.
- 불변 데이터 전달에는 Java `record` 사용을 권장합니다.
- Entity와 DTO 사이의 변환은 단순한 경우 명시적으로 작성합니다.

## 1.5. REST API 구현

개별 엔드포인트와 요청·응답 명세는 `api-design.md`를 기준으로 하고, 소스 코드에서는 다음 공통 규칙을 적용합니다.

- URL은 자원을 나타내는 명사를 중심으로 작성합니다.
- 조회, 생성, 수정, 삭제 의도에 맞는 HTTP Method와 상태 코드를 사용합니다.
- 요청값은 DTO로 받고 `@Valid`와 Bean Validation으로 형식을 검증합니다.
- 입력 형식 검증은 Controller 경계에서, 업무 규칙 검증은 Service에서 처리합니다.
- Entity를 직접 반환하지 않고 응답 DTO로 변환합니다.
- JSON REST 응답은 `ApiResponse<T>` 제네릭 Java `record`로 반환합니다. 필드, HTTP 상태와 적용 예외는 [공통 응답 계약](api-design.md#공통-응답)을 따릅니다.
- 목록 조회에 페이징이 필요하면 페이지 번호, 크기, 정렬 기준을 API 설계 문서에 명시합니다.
- 날짜와 시간의 표현 방식과 타임존은 프로젝트 전체에서 통일합니다.

## 1.6. 예외 처리

### 패키지와 처리 책임

| 패키지 | 책임 |
|---|---|
| `_core.web` | 공통 응답 record `ApiResponse<T>`, 필드 오류 record `ApiFieldError`, 응답 생성과 요청 추적 처리 |
| `_core.error` | `ErrorCode` enum, `BusinessException`, REST 중앙 예외 처리기 |
| `_core.security` | Spring Security 인증·인가 실패를 공통 응답으로 쓰는 처리기 |

- Controller는 입력 형식을 검증하고 Service 결과를 응답 DTO로 변환합니다. 응답 생성 시 선택한 HTTP 상태를 한 곳에서 전달해 HTTP 상태와 본문을 함께 설정합니다.
- Service는 HTTP 응답을 만들지 않습니다. 예상 가능한 업무 규칙 위반은 `BusinessException`에 `ErrorCode`를 담아 전달합니다.
- `@RestControllerAdvice`는 업무 예외, 입력 검증 오류와 예상하지 못한 예외를 공통 응답으로 변환합니다. Spring Security의 인증·인가 실패는 보안 계층의 처리기가 같은 응답 생성 규칙을 사용합니다.
- `ErrorCode`는 공개 코드, HTTP 상태, 기본 공개 메시지를 보유합니다. 코드는 `UPPER_SNAKE_CASE`로 작성하고, 의미가 같은 코드를 재사용합니다. 새 코드의 상태와 발생 조건은 API 설계서에 등록합니다. 이미 공개한 코드를 다른 의미로 재사용하지 않습니다.
- 요청 추적 ID는 보안 처리 전에 서버에서 부여합니다. MDC 또는 같은 역할의 요청 컨텍스트를 통해 응답과 오류 로그에 같은 ID를 사용하고 요청 종료 시 스레드에 남은 값을 정리합니다. 내부 SQL, 스택 트레이스, 인증 정보, 검증에서 거절된 원본 값은 응답에 포함하지 않습니다.

### Controller와 Service 예시

```java
// Controller: 공통 성공 응답 생성기에 HTTP 상태를 한 번만 전달합니다.
return apiResponses.success(HttpStatus.CREATED, "상품을 등록했습니다.", productService.create(request));

// Service: 처리할 수 없는 업무 상태를 중앙 예외 처리기에 전달합니다.
throw new BusinessException(ErrorCode.CONFLICT);
```

## 1.7. 인증과 인가

Spring Security에서 JWT와 로그인 상태를 검증합니다. Controller는 인증된 계정을 Service에 전달하고 Service는 최신 점포 배정과 업무 권한을 검사합니다. 공개 동작은 [REST API 계약](api-design.md#인증과-요청-보호)을 따릅니다.

| 영역 | 구현 기준 |
|---|---|
| 비밀번호 | [새 비밀번호 규칙](api-design.md#가입인증)을 적용한 뒤 `BCryptPasswordEncoder`로 저장합니다. 로그인과 현재 비밀번호 변경 확인은 같은 인코더로 검증합니다. |
| 이메일 확인 | Redis에 정규화 이메일, 확인 코드의 서버 비밀키 기반 검증값, 남은 시도 횟수와 만료 시각을 저장합니다. 재발송 제한·기존 코드 폐기, 코드 검증·횟수 차감, 성공한 코드 폐기·확인 토큰 발급을 각각 원자적으로 처리합니다. |
| 가입 제출 | Redis에서 이메일과 일치하는 확인 토큰을 요청 하나에 원자적으로 할당합니다. DB 커밋 후 소모하고, 롤백이 확인되면 남은 유효 시간 안에서만 할당을 해제합니다. 결과 미확정 시 할당은 만료까지 유지합니다. 중복 계정은 [DB 고유 제약](database-design.md#owner--점주)으로 방지합니다. |
| 메일 발송 | 개인 개발·CI는 테스트 메일함을 쓰고, 공용 개발·시연·운영은 `JavaMailSender`와 STARTTLS SMTP를 사용합니다. `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`은 환경 설정으로 주입합니다. 발송기 접수가 실패하면 코드와 재발송 제한을 해제하고 서버 오류를 반환합니다. [Spring Boot 메일 설정](https://docs.spring.io/spring-boot/reference/io/email.html) |
| 로그인 상태 | 액세스 JWT의 `sid`로 공유 Redis 상태를 찾고, 계정 ID·유형을 토큰과 대조합니다. Redis에는 계정 ID·유형, 갱신 토큰 해시·버전, 마지막 활동 시각을 저장합니다. 실제 사용자 요청만 마지막 활동과 만료를 함께 갱신합니다. 로그아웃이나 만료 후에는 액세스·갱신 요청을 거절합니다. |
| 갱신 경쟁 | Redis에서 현재 토큰 해시 비교·교체와 버전 증가를 한 연산으로 처리합니다. 같은 토큰의 후속 요청은 거절하며 먼저 성공한 로그인 상태는 유지합니다. 브라우저 동기화 구현은 [두 탭 검증](technical-validation/redis-jwt.md#33-브라우저-두-탭-동기화)을 참고합니다. |

### 프로파일과 환경변수

| 프로파일 | 연결 및 출처 |
|---|---|
| `local`, `ci` | 각각 Docker MySQL 8.4와 Redis를 사용합니다. 로컬 브라우저는 HTTPS Vite 개발 서버에서 같은 출처의 `/api` 프록시를 사용합니다. CI에는 테스트 전용 환경값을 주입합니다. |
| `dev`, `demo`, `prod` | 환경마다 분리된 RDS MySQL과 Redis를 사용합니다. 같은 환경의 애플리케이션 서버는 Redis와 JWT 검증 키를 공유합니다. 웹과 API는 환경별 HTTPS 출처 하나를 사용합니다. |

| 설정 | 환경변수 |
|---|---|
| 프로파일과 접속 | `SPRING_PROFILES_ACTIVE`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `REDIS_URL`, `APP_ORIGIN` |
| 인증 | `JWT_SIGNING_KEY_BASE64`와 선택적인 `JWT_PREVIOUS_SIGNING_KEY_BASE64`에 HS256용 32바이트 이상 키를 사용합니다. 이메일 확인 코드는 별도 `EMAIL_VERIFICATION_KEY_BASE64`로 검증합니다. |
| 액세스 JWT 유효 시간 | `local`만 활성화한 경우 `JWT_ACCESS_TOKEN_TTL`을 사용하며 기본값은 `12h`입니다. 양의 정수 초로 환산되는 Duration 값을 받습니다. 다른 프로파일이 활성화되거나 활성 프로파일을 지정하지 않으면 15분으로 발급합니다. 이 15분 정책은 `stockflow.auth.access-token-ttl`에 직접 값을 주입해도 유지됩니다. |

`.env.example`에는 이름과 예시만 적습니다. 메일 설정은 위 발송 환경을 따릅니다.

### 인터셉터

인터셉터는 프로젝트에서 선택한 인증·인가 구조에 맞춰 공통 HTTP 요청 처리가 필요할 때 사용합니다.

- 요청 처리 흐름과 관련된 부가 기능
- Spring Security 등 선택한 기술과 충돌하지 않는 범위의 공통 권한 확인

## 1.8. JPA와 데이터베이스 접근

**JPA는 Spring Data JPA의 Repository 인터페이스를 기본으로 사용합니다.**

### 기본 CRUD

Repository는 일반적으로 `JpaRepository<Entity, ID>`를 확장하여 작성합니다.

이를 통해 기본적인 저장, 조회, 삭제, 페이징 기능을 사용할 수 있습니다.

### 조건 검색

조건 검색은 다음 기준으로 작성해주세요.

1. 간단한 조건 검색은 메서드 이름 기반 쿼리를 사용합니다.
2. 명시적 조회 쿼리는 `@Query`와 JPQL을 우선 사용합니다.

Native SQL은 JPQL로 필요한 기능을 표현하기 어렵거나 실행 계획·측정 결과로 필요성이 확인된 경우에만 사용합니다. 사용 사유를 PR에 기록하고 MySQL 8.4에서 결과를 검증합니다. 스키마 변경과 초기 데이터 적재 SQL은 이 조회 규칙의 적용 범위 밖입니다.

### 영속성 컨텍스트와 변경 감지

**영속 상태의 Entity를 수정할 때는 변경 감지를 활용합니다.**

Service의 트랜잭션 안에서 조회한 Entity의 상태를 변경하면 JPA가 변경 사항을 감지하여 DB에 반영할 수 있습니다.

다만 조회한 Entity가 영속 상태인지, 트랜잭션이 정상적으로 적용되는지 확인해야 합니다.

### 연관관계와 조회 성능

**연관관계는 기본적으로 LAZY 로딩을 권장합니다.**

필요한 데이터를 조회하는 시점에 로딩 전략을 검토해주세요.

- N+1 문제가 발생하지 않는지 확인합니다.
- 필요한 경우 `JOIN FETCH` 등을 활용합니다.
- 모든 연관관계를 무조건 한 번에 조회하지 않습니다.

## 1.9. 트랜잭션 관리

**트랜잭션은 기본적으로 Service 계층에서 관리합니다.**

트랜잭션은 여러 데이터 변경 작업을 하나의 작업 단위로 묶어 데이터의 일관성을 유지하기 위해 사용합니다.

### 기본 규칙

- 데이터 변경 작업에는 `@Transactional`을 사용합니다.
- 조회 전용 Service 메서드에는 `@Transactional(readOnly = true)` 사용을 권장합니다.
- 여러 Repository를 호출하는 작업은 필요한 범위 전체를 하나의 트랜잭션으로 처리합니다.
- Controller에서 트랜잭션을 관리하지 않습니다.

### 주의사항

- 불필요하게 긴 트랜잭션을 만들지 않습니다.
- 외부 API 호출이나 시간이 오래 걸리는 작업을 DB 트랜잭션 안에 넣을 때에는 신중하게 검토합니다.

특히 여러 데이터의 변경이 함께 성공하거나 실패해야 하는 경우에는 트랜잭션 범위를 먼저 설계해주세요.

## 1.10. 공통 코드와 재사용

**공통화는 중복된 코드의 양이 아니라, 동일한 책임을 공유하는지를 기준으로 판단합니다.**

여러 곳에서 비슷한 코드가 등장했다고 해서 무조건 하나의 메서드로 합칠 필요는 없습니다.

예를 들어 다음과 같이 판단해주세요.

- 여러 Controller에서 반복되는 HTTP 요청 공통 처리는 별도 공통 구성요소를 검토합니다.
- 특정 도메인에서만 사용하는 업무 규칙은 해당 Service나 Entity에 둡니다.

### 공통 기반 구현 전 확정할 계약

- 여러 도메인에서 같은 의미로 공유하는 enum은 한 곳에서 정의합니다. 개별 도메인의 상태는 해당 도메인이 소유합니다. 기반 구현에 포함할 공유 enum은 이름·값·사용 범위와 DB 저장값·API 공개값을 사용하는 경우 그 값을 구현 전에 확정합니다.
- 공통 예외 처리, 공개 오류 코드와 기본 메시지는 기능 구현 전에 확정합니다. 예외의 처리 책임은 [예외 처리](#16-예외-처리), 공개 응답과 메시지는 [REST API 계약](api-design.md#공통-응답)을 따릅니다. 같은 오류에 기능별 코드나 메시지를 중복해서 만들지 않습니다.

| 공유 enum | 값 | 사용 범위 |
|---|---|---|
| `InventoryUnit` | `EA`, `G`, `ML` | 재고·발주·추천의 기준 단위 |
| `BusinessDayType` | `WEEKDAY`, `WEEKEND`, `PUBLIC_HOLIDAY` | 판매 집계·추천의 날짜 유형 |

DB와 API에서는 위 값을 문자열 코드로 사용합니다. 결제·환불·이메일 상태는 각 도메인에서 정의하고 [DB 상태 코드](database-design.md#상태-코드)를 따릅니다.

### 공통 기반 구현 범위

| 영역 | 완료 기준 |
|---|---|
| 데이터 접근 | [DB 설계서의 모든 애플리케이션 테이블](database-design.md#컬럼과-제약)을 JPA 엔티티로 매핑하고 각 엔티티의 Spring Data JPA Repository를 작성합니다. |
| enum과 메시지 | DB·API·이 문서에서 확정한 enum을 전부 구현합니다. 성공 응답, 필드 검증, 업무 예외, 인증·인가 실패는 [공통 응답 계약](api-design.md#공통-응답)의 코드와 메시지를 사용합니다. |
| 점주 직접 가입 | 이메일 확인 코드 발송과 검증, 가입 제출, 비밀번호 해시 저장을 구현합니다. 가입한 점주가 로그인하고 `/api/auth/me`에서 본인 정보를 받는 흐름을 검증합니다. |
| 프런트엔드 공통 컴포넌트 | React와 Tailwind CSS로 공통 레이아웃, 헤더·메뉴, 폼 입력·버튼, 필드와 공통 오류 메시지 컴포넌트를 마련합니다. 직접 가입 화면에서 공통 폼과 메시지의 연결을 검증합니다. |

## 1.11. 테스트

| 대상 | 개발·CI 기준 |
|---|---|
| 백엔드 | Java 21과 Gradle Wrapper를 사용합니다. CI에서 MySQL 8.4와 Redis를 기동한 뒤 `./gradlew clean build`를 실행합니다. |
| 프런트엔드 | Node.js 24.22.1, npm, React 19, Vite 8, Tailwind CSS 4의 Vite 플러그인을 사용합니다. `package-lock.json`을 커밋하고 CI에서 `npm ci`, `npm run build`를 실행합니다. |
| 가입 검증 | 발송기 접수부터 코드 확인, 중복 사용 거절, 가입·로그인·현재 사용자 조회까지 테스트 메일함과 CI의 MySQL·Redis로 검증합니다. |

- LLM을 활용해 주요 업무 규칙의 단위 테스트를 작성할 수 있지만, 생성된 코드와 검증 범위를 사람이 확인하고 직접 실행합니다.
- 화면, 사용자 흐름과 실행 환경에 의존하는 기능은 사전에 작성한 체크리스트를 기준으로 수동 테스트합니다.
- 검증 시나리오에는 동일 재고의 동시 차감, 결제 승인 후 저장 실패, 소유 범위 밖 리소스 접근, 요청 급증을 고려합니다. 서버 간 통신·무중단 배포·구버전과 신버전의 공존·서버 종료는 해당 운영 구조가 채택된 경우 검증합니다.

### 통합 검증 기준

| 검증 | 기대 결과 |
|---|---|
| AWS 애플리케이션 서버 2대에서 JWT 인증 | 첫 서버가 발급한 토큰으로 두 번째 서버의 보호 API를 호출할 수 있다. 점원 권한 회수 뒤에는 어느 서버에 요청해도 회수된 기능에 접근할 수 없다. |
| 두 탭에서 JWT 동시 갱신 | 같은 브라우저의 두 탭에서 토큰 만료 직후 보호 API를 동시에 호출한다. 갱신은 한 번 발생하고 각 탭의 보호 API 호출이 완료된다. |
| 결제 승인·환불 재전송 자동 테스트 | 카카오페이와 토스페이먼츠의 동일 요청을 반복해도 결제 건당 이용권 부여와 환불 성공 반영이 각각 한 번만 발생한다. |
| 실사 충돌 | 같은 품목의 재고가 실사 중 변경되면 기존 입력값과 최신 재고·변동을 표시하고 재확인 뒤 저장한다. |
- AI가 작성한 구현과 테스트는 확정 계약과 대조합니다. 실패해야 할 입력에 테스트가 실제로 실패하는지 확인하고, 발견된 차이는 재현 조건과 함께 기록합니다.

# 2. 프론트엔드 (React·Vite·Tailwind CSS)

## 2.1. React 컴포넌트

- 공통 헤더와 탐색 메뉴는 React 컴포넌트로 분리합니다.
- 점포 선택 화면과 점원 전용 화면은 Three.js 표시 컴포넌트를 공유합니다. 선택·권한 확인·이동 결정은 호출하는 화면이 담당합니다.
- 화면은 REST API에서 받은 데이터를 표시합니다. 재고 차감, 권한 판단과 발주량 산식은 백엔드가 담당합니다.

## 2.2. HTML 폼 검증

- 입력값의 종류에 맞는 `type`을 사용하고, 필요한 항목에는 `required`를 지정합니다.
- 입력 규칙에 맞춰 `minlength`, `maxlength`, `min`, `max`, `step`, `pattern`, `accept` 등 HTML 폼 검증 속성을 사용합니다.
- `placeholder`는 입력 예시나 힌트로만 사용하고 `label`을 대신하지 않습니다.
- 브라우저의 폼 검증은 사용자 편의를 위한 1차 검증이며, 서버의 DTO·Bean Validation을 대체하지 않습니다.
- HTML과 서버의 검증 조건은 서로 모순되지 않도록 길이, 범위와 필수 여부를 동일하게 유지합니다.
- `novalidate`, `formnovalidate`는 브라우저 검증을 의도적으로 끄는 이유가 있을 때만 사용합니다.
- 기본 HTML 속성으로 표현하기 어려운 검증만 JavaScript로 보완하고, 오류 이유를 사용자가 확인할 수 있게 표시합니다.

## 2.3. JavaScript

- 화면, 재사용 컴포넌트와 API 모듈의 책임을 구분합니다.
- 함수와 모듈은 하나의 명확한 책임을 갖도록 작성합니다.
- 화면 이벤트는 React 이벤트 핸들러로 처리합니다.

### 공통 API 호출

- 공통 API 클라이언트에서 HTTP 상태와 Content-Type을 확인한 뒤 해당 응답 규격으로 처리합니다. 공통 JSON 응답이면 성공 시 `data`를 반환하고, 실패 시 HTTP 상태와 공개 `code`로 분기합니다.
- `VALIDATION_FAILED`의 `errors[].field`를 입력 요소에 연결해 오류를 표시합니다. 입력 요소에 연결할 수 없는 오류는 해당 폼의 공통 오류 영역에 표시합니다.
- 보호 API에서 `401 UNAUTHENTICATED`를 받으면 인증 갱신 결과에 따라 다시 로그인할 수 있게 안내합니다. `403`·`ACCESS_DENIED`는 현재 요청이 거절됐음을 표시합니다.
- 본문이 없는 응답에 JSON 파싱을 시도하지 않습니다. 네트워크 실패나 예상 형식이 아닌 응답은 안전한 공통 오류 메시지로 처리합니다. 추적 ID가 제공된 경우 문의에 사용할 수 있게 합니다.

## 2.4. CSS

- Tailwind CSS로 화면을 구성하고 반복되는 스타일은 공통 컴포넌트로 추출합니다.
- 클래스 이름은 스타일의 모양보다 요소의 역할을 알 수 있도록 작성합니다.
- `!important`는 기존 스타일 충돌을 피하기 위해 반복적으로 사용하지 않습니다.
- 화면 크기가 달라져도 주요 기능을 사용할 수 있는지 확인합니다.
- 버튼, 입력 필드, 링크의 focus 표시를 임의로 제거하지 않습니다.
