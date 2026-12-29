# 📖 StockFlow 기술과 아키텍처 해설

**쿠키가 8개 남은 매장에 12개가 도착했습니다.** 점원이 실입고를 저장한 직후 연결이 끊깁니다. 다시 확인하는 순간에는 배포가 진행 중이라 다른 서버가 응답합니다. 그 서버는 어떻게 점원을 알아보고, 같은 입고를 한 번만 반영해 재고를 **20개**로 유지할까요?

[화면이 기억한 요청 번호](#receipt), [Redis가 공유하는 로그인 상태](#redis), [MySQL에 함께 저장한 입고와 결과](#consistency)가 각자 답의 일부를 갖고 있습니다. [배포 절차](#rollout)는 그 사이에도 요청을 받을 백엔드를 남겨 둡니다.

<a id="contents"></a>

## 🧭 목차

<table>
<tr>
<td width="50%" valign="top">
<strong>🖥️ 화면과 로그인</strong><br>
<sub>다른 서버가 나를 어떻게 알아볼까?</sub><br><br>
01　<a href="#overview">전체 구조와 기술 선택</a><br>
02　<a href="#frontend">React·Vite와 브라우저</a><br>
03　<a href="#security">인증과 점포별 권한</a><br>
04　<a href="#redis"><strong>Redis와 계정·세션 검증</strong></a>
</td>
<td width="50%" valign="top">
<strong>📦 데이터와 동시성</strong><br>
<sub>두 사람이 마지막 한 개를 팔면?</sub><br><br>
05　<a href="#receipt">실입고 요청·수량 경고와 Spring MVC</a><br>
06　<a href="#consistency"><strong>트랜잭션·잠금·멱등성</strong></a><br>
07　<a href="#mysql">MySQL·JPA·인덱스</a><br>
08　<a href="#notification">알림·스케줄러·메일</a>
</td>
</tr>
<tr>
<td valign="top">
<strong>🧮 외부 서비스와 실행 환경</strong><br>
<sub>외부 응답이 늦을 때 무엇을 확정할까?</sub><br><br>
09　<a href="#payment">PortOne 결제·환불과 복구</a><br>
10　<a href="#forecast">수요 예측에서 발주 초안까지</a><br>
11　<a href="#ai">Spring AI와 Gemini</a><br>
12　<a href="#docker"><strong>Docker와 Compose</strong></a>
</td>
<td valign="top">
<strong>☁️ 운영과 검증</strong><br>
<sub>점원이 일하는 중에 새 버전을 올리려면?</sub><br><br>
13　<a href="#balancing"><strong>복수 서버와 로드 밸런싱</strong></a><br>
14　<a href="#rollout"><strong>무중단 배포와 실패 복구</strong></a><br>
15　<a href="#pipeline">CI/CD와 운영 점검</a><br>
16　<a href="#lab">직접 해 보는 실습과 예상 질문</a>
</td>
</tr>
</table>

<a id="overview"></a>

## 🗺️ 01. 전체 구조와 기술 선택

### 🏪 한 매장의 두 가지 요청

점원이 주소창에 `/stores/3/receipts`를 입력하면 브라우저는 화면을 그릴 파일을 먼저 받습니다. **어떤 페이지를 보여 줄지**는 React가 정합니다. 그 페이지에서 저장을 누르면 브라우저가 `POST /api/stores/3/receipts`를 보냅니다. **누가 어느 매장에 몇 개를 입고했는지**는 서버와 DB가 확인하고 기록합니다. 화면과 API의 주소가 비슷해도 응답은 각각 HTML과 JSON입니다.

```mermaid
flowchart TB
    U["점원의 브라우저"] -->|"HTTPS"| N["서버 A의 Nginx"]
    N -->|"HTML · JS · CSS"| U
    N -->|"/api/ 요청"| LB["내부 ALB"]
    LB -->|"처리 가능한 대상 하나"| A["서버 A · Spring Boot"]
    LB --> B["서버 B · Spring Boot"]
    A --> R[("서버 A · Redis")]
    B --> R
    A --> D[("RDS · MySQL")]
    B --> D
    A -.-> X["외부 연동 · 메일 / 결제 / AI"]
    B -.-> X
```

실선은 시연 환경에서 화면과 API가 오가는 경로입니다. 점선은 필요한 업무에만 쓰는 외부 연동입니다. 쿠키 입고를 확정하려고 결제사나 AI를 호출할 필요는 없습니다. ALB가 하나의 요청을 A와 B에 복제해 두 번 저장하지도 않습니다.

| 궁금한 점 | 답을 가진 곳 | 그렇게 나눈 이유와 한계 |
|---|---|---|
| 입력 중인 12개와 선택한 품목은 어디에 있나요? | React 상태와 탭 저장소 | 입력 즉시 화면을 바꿀 수 있습니다. 탭이 사라지면 임시 기록도 잃을 수 있습니다. |
| 로그인한 사람은 누구인가요? | Spring Security와 공용 Redis | 어느 서버든 같은 로그인 상태를 확인합니다. Redis에 닿을 수 없을 때 보호 요청 처리가 제한됩니다. |
| 이 사람이 지금도 이 매장에 쓸 수 있나요? | 점포 접근 검사와 MySQL | 배정 회수와 이용권 상태를 요청 시점에 반영합니다. 메뉴를 숨기는 것만으로 접근을 막을 수 없습니다. |
| 실제로 저장됐나요? | RDS MySQL의 입고·재고·요청 기록 | 서버가 교체돼도 처리 결과가 남습니다. 모든 쓰기가 같은 재고 규칙을 지켜야 합니다. |
| 화면이 열리면 업무도 정상인가요? | Nginx, ALB 대상 상태, 실제 업무 응답 | 정적 파일만 받아도 첫 화면은 보일 수 있습니다. 로그인과 API 응답은 따로 확인합니다. |

### 🧱 한 프로젝트 안의 기술 조합

| 계층 | 실제 선택 | 코드를 읽을 때 살필 경계 |
|---|---|---|
| 브라우저 | React 19, Vite 8, Tailwind CSS 4, Chart.js, Three.js | 입력 상태와 서버에서 확정한 값, 이전 점포와 새 점포의 요청 구분 |
| 서버 | Java 21, Spring Boot 4.1.1, Spring MVC, Bean Validation | HTTP 형식, 권한, 업무 규칙을 각각 어느 지점에서 판단하는가 |
| 저장 | MySQL 8.4, Spring Data JPA, Hibernate, JdbcTemplate | 객체 변경을 DB에 반영하는 지점과 동시 요청을 제어하는 SQL |
| 인증 | Spring Security, OAuth 2.0 Client, JWT, Redis 7.4 | 토큰의 유효성, 로그인 유지, 점포별 권한의 차이 |
| 외부 연동 | PortOne V2, Spring Mail, Spring AI 2.0.3과 Gemini | 결제의 사실 확인, 알림 전달, 설명 생성의 실패를 다르게 취급하는 이유 |
| 빌드와 운영 | Gradle, npm, GitHub Actions, Docker, AWS | 테스트한 커밋, 서버에서 실행하는 이미지, 실제 요청을 받는 대상의 구분 |

버전과 직접 의존성은 [서버 빌드](https://github.com/heebaek200/stockflow/blob/main/build.gradle)와 [웹 패키지](https://github.com/heebaek200/stockflow/blob/main/frontend/package.json), 3D 장면의 로딩 방식은 [점포 선택 컴포넌트](https://github.com/heebaek200/stockflow/blob/main/frontend/src/components/three/ThreeStorePicker.jsx)에서 확인할 수 있습니다.

### 🔍 강의와 프로젝트에서 배운 개념을 매장 업무에 적용하기

강의나 각자의 프로젝트에서 접한 개념을 매장 상황에 대입해 봅시다. 예를 들어 로그인 기능을 서버 두 대에서 운영한다면, 한 서버에서 로그아웃한 사실을 다른 서버는 어떻게 알 수 있을까요?

| 기초 개념 | 매장에서 생기는 질문 | StockFlow의 구현과 주의점 |
|---|---|---|
| 비동기 요청 | 본점에서 2호점으로 전환한 뒤 본점의 재고가 뒤늦게 도착하면요? | [React 화면](#frontend)에서 이전 조회를 취소하고, 늦게 도착한 응답은 요청 순번을 확인해 버립니다. |
| 로그인 세션 | 서버 A에서 로그아웃한 점원이 서버 B에 다시 요청하면요? | [두 서버가 공유하는 Redis](#redis)에서 로그인 기록을 삭제합니다. B는 JWT의 만료 시각이 남아 있어도 해당 요청을 거절합니다. |
| 동시성 제어 | 점주가 재고를 세는 동안 점원이 물건을 팔면요? | [실사 저장](#consistency) 시 시작 버전과 최신 버전을 비교합니다. 달라졌다면 점주가 그사이의 변동을 확인한 뒤 수량을 다시 판단합니다. |
| 외부 API 연동 | 결제창을 닫고도 승인 여부를 모르면요? | [결제사에 기존 거래를 다시 조회](#payment)합니다. 승인 여부를 확인할 때까지 결제 결과가 미확정 상태로 남을 수 있습니다. |
| AI 응답 검증 | AI 설명이 늦어져도 발주량을 볼 수 있나요? | 서버가 발주량을 먼저 확정합니다. [AI는 설명 항목과 순서를 제안](#ai)하고 서버가 숫자와 단위를 채웁니다. 설명 생성에 실패해도 수량과 기본 근거는 남습니다. |

### 💡 서버를 두 대 두면 저장도 두 배 빨라지나요?

동시에 받을 수 있는 HTTP 요청은 늘어날 수 있습니다. 하지만 마지막 쿠키 한 개를 두 사람이 사겠다고 할 때는 한 요청의 결과를 다른 요청이 확인해야 합니다. 두 서버가 같은 재고 행과 DB 연결 자원을 사용하기 때문에 **어디에서 기다리는지**를 먼저 측정해야 합니다. [재고 잠금](#consistency)과 [조회 비용](#mysql)을 구분해서 살펴봅니다.

[↑ 목차](#contents) · [다음 장 ― 02 브라우저 →](#frontend)

<a id="frontend"></a>

## 🖥️ 02. React·Vite와 브라우저 흐름

**점포 목록은 떴는데 3D 건물은 아직 보이지 않습니다. 지금 카드로 점포를 열어도 될까요?** 가능합니다. 서버에서 받아 온 점포 데이터, 사용자가 고른 점포, 3D 장면의 준비 여부를 화면에서 따로 관리하기 때문입니다. 이 예를 따라가면 React가 무엇을 그리고 Vite와 API 서버가 각각 무엇을 전달하는지 구분할 수 있습니다.

### 🧩 주소 하나를 화면으로 바꾸는 과정

**CSR**(Client-Side Rendering)은 브라우저가 자바스크립트와 API 응답을 받아 화면을 만드는 방식입니다. React는 화면을 작은 단위인 **컴포넌트**로 구성합니다. 부모가 내려준 값과 동작은 `props`, 조회나 클릭으로 바뀌는 값은 상태라고 부릅니다. 점포 카드 여러 개가 선택 상태를 공유하려면 상위 화면이 선택한 점포 ID를 보관하고 각 카드에 자신이 선택됐는지를 알려 줍니다.

| 브라우저에서 한 일 | 관련 코드 | 확인할 동작 |
|---|---|---|
| 화면 주소 열기 | [main.jsx](https://github.com/heebaek200/stockflow/blob/main/frontend/src/main.jsx) | HTML의 `root` 안에 React 앱을 그립니다. 소셜 로그인에서 돌아온 경우 주소의 결과를 먼저 처리하기 시작합니다. |
| 로그인 상태 확인 | [App.jsx](https://github.com/heebaek200/stockflow/blob/main/frontend/src/app/App.jsx) | `useSyncExternalStore`로 세션 모듈의 변경을 구독합니다. 계정 확인 중에는 보호된 업무 화면을 바로 열지 않습니다. |
| 점포와 업무 구분 | [routes.js](https://github.com/heebaek200/stockflow/blob/main/frontend/src/app/routes.js) | `/stores/3/receipts`를 점포 ID `"3"`과 화면 이름 `receipts`로 나눕니다. 점원과 점주의 첫 화면도 구분합니다. |
| 점포 선택 | [StoresPage.jsx](https://github.com/heebaek200/stockflow/blob/main/frontend/src/pages/stores/StoresPage.jsx) | 카드와 3D 장면이 같은 선택 동작을 호출합니다. 읽어 온 점포 정보와 현재 초점을 기준으로 화면을 다시 그립니다. |
| 선택한 점포 열기 | [storeSelectionNavigation.js](https://github.com/heebaek200/stockflow/blob/main/frontend/src/pages/stores/storeSelectionNavigation.js) | 점주가 이미 한 점포에서 첫 설정을 마쳤다면 대시보드로 이동합니다. 그렇지 않으면 선택한 점포의 체크리스트로 진입 경로를 정합니다. |

`openStoreSelection`의 순서를 읽어 보세요. 서버 확인이 실패하면 첫 줄의 `await`에서 예외가 전달됩니다. 선택 기록과 주소가 먼저 바뀌는 일을 막습니다.

```js
const path = await resolveStoreSelectionPath(storeId, loadChecklist)
markSelected(accountId, storeId)
navigate(path)
return path
```

**CSR과 SPA는 서로 다른 질문에 답합니다.** CSR은 HTML 화면을 어디에서 조립하는지, SPA는 문서를 새로 받지 않고 한 페이지 안에서 화면을 교체하는지를 설명합니다. StockFlow의 점포 열기는 `window.location.assign(path)`로 새 주소를 엽니다. 개발자 도구의 Network 탭에서 로그 보존을 켜고 이동하면 문서 요청과 뒤이은 API 요청을 따로 볼 수 있습니다. `App`에서 경로만 바로잡을 때는 `history.replaceState`도 사용합니다.

### 🧰 Vite 개발 서버, 프록시와 모의 응답

Vite는 개발 중 소스를 브라우저가 실행할 모듈로 제공하고 배포할 때는 정적 파일로 빌드합니다. [Vite 설정](https://github.com/heebaek200/stockflow/blob/main/frontend/vite.config.js)과 [실행 명령](https://github.com/heebaek200/stockflow/blob/main/frontend/package.json)은 화면 개발에 두 가지 경로를 제공합니다.

| 작업 | 화면 요청 | `/api` 처리 | 확인할 수 있는 범위 |
|---|---|---|---|
| `npm run dev` | Vite의 로컬 HTTPS | Vite가 로컬 Spring Boot에 전달 | API 응답, 로그인 쿠키, 연결된 DB의 실제 변화 |
| `npm run dev:mock` | 같은 개발 서버의 mock 모드 | [모의 API 플러그인](https://github.com/heebaek200/stockflow/blob/main/frontend/mocks/mockApiPlugin.js)이 지원하는 요청을 처리 | 백엔드를 기다리지 않고 표본 데이터로 입력·이동·오류 화면 확인 |
| `npm run build` 후 시연 배포 | Nginx가 빌드된 파일을 제공 | 내부 로드 밸런서를 거쳐 두 백엔드 중 하나로 전달 | 실제 배포 주소의 동작과 [서버 교체 중 요청 처리](#rollout) |

세 명령은 `frontend` 폴더에서 실행합니다. 빌드 명령은 배포용 파일을 만듭니다. 배포는 별도 작업입니다. [개발 서버 설정](https://github.com/heebaek200/stockflow/blob/main/frontend/vite.config.js)의 다음 두 줄이 실제 API를 호출할지 결정합니다.

```js
const usingMocks = command === 'serve' && mode === 'mock'
```

```js
proxy: usingMocks ? undefined : { '/api': 'http://127.0.0.1:8080' },
```

프록시는 브라우저가 보낸 요청을 안쪽의 다른 서버에 전달합니다. 브라우저는 화면과 같은 주소에 `/api/auth/me`를 요청하므로 안쪽 서버 주소를 알 필요가 없습니다. 같은 화면이 떠도 mock에서는 MySQL에 기록이 남는지, 두 서버가 같은 세션을 보는지 판단할 수 없습니다.

### 📬 Fetch 한 번으로 끝나지 않는 응답 처리

[http.js](https://github.com/heebaek200/stockflow/blob/main/frontend/src/api/http.js)의 공통 `request`가 HTTP 통신 형식을 맡고 각 업무 모듈은 경로와 요청 데이터를 정합니다. `fetch`는 서버가 403이나 500을 응답해도 응답 객체를 돌려줄 수 있습니다. 수신 여부, 상태 코드, 본문 형식을 차례로 확인해야 합니다.

| 관찰한 응답 | 화면 코드에 전달되는 값 | 사용자가 볼 결과 |
|---|---|---|
| 200이고 JSON에 `data`가 있음 | `envelope.data` | 목록이나 상세 데이터를 그립니다. `data: null`도 필드 자체가 존재합니다. |
| 204 또는 비어 있는 성공 본문 | `undefined` | 본문이 없는 로그아웃도 정상 종료합니다. |
| 필드별 입력 오류가 있는 JSON | HTTP 상태와 `code`, `message`, `errors`를 담은 `ApiError` | 폼의 잘못된 입력에 안내를 붙일 수 있습니다. |
| 프록시가 HTML 오류 페이지를 보냄 | `INVALID_RESPONSE` | 예상한 API 형태를 읽지 못한 경우로 처리합니다. |
| 사용자가 다른 점포로 이동해 조회 취소 | `REQUEST_ABORTED` | 이미 떠난 화면의 조회를 중단합니다. |

품목 ID나 재고 버전을 받을 때는 숫자의 크기도 중요합니다. 예를 들어 `9007199254740993`을 자바스크립트 `Number`로 변환하면 `9007199254740992`가 됩니다. [inventoryJson.js](https://github.com/heebaek200/stockflow/blob/main/frontend/src/api/inventoryJson.js)는 안전한 정수 범위를 벗어난 값에 대해 JSON 원문인 `context.source`를 사용합니다. 전송할 때도 정확한 문자열을 `JSON.rawJSON`으로 정수 위치에 씁니다. 브라우저가 해당 기능을 지원하지 않으면 오류로 알려 잘못된 ID를 보내는 일을 막습니다.

### ⏳ 먼저 보낸 조회가 나중에 도착하면

추천 이력에서 ‘원두’를 검색하고 바로 ‘우유’로 바꿨습니다. 첫 요청이 늦으면 잠시 우유가 보인 뒤 원두로 돌아갈 수 있습니다. [createLatestRequest](https://github.com/heebaek200/stockflow/blob/main/frontend/src/async/createLatestRequest.js)는 이전 요청의 `AbortController`에 취소를 알리고, 각 요청에 별도의 순번을 붙입니다. 다음은 결과를 반영하기 직전의 실제 검사입니다.

```js
const result = await fetchData(...args, activeController.signal)
if (current !== generation || activeController.signal.aborted) return
const data = mapData(result)
const status = isEmpty(data) ? 'empty' : 'success'
```

| 시점 | 현재 순번 | 화면의 판단 |
|---|---:|---|
| 원두 조회 시작 | 1 | 첫 요청이 끝나기를 기다립니다. |
| 우유 조회 시작 | 2 | 1번에 취소를 알리고 2번을 기다립니다. |
| 2번 응답 도착 | 2 | 우유 목록을 표시합니다. |
| 1번의 결과나 오류가 뒤늦게 도착 | 2 | 이미 순번이 달라졌으므로 현재 결과와 오류를 그대로 둡니다. |

취소는 불필요한 작업을 줄이고, 순번은 취소를 무시한 응답까지 구분합니다. **화면에서 대기를 취소해도 이미 서버에 도착한 저장 요청은 완료될 수 있습니다.** 그래서 실입고에서는 [저장 요청의 동일성](#receipt)을 별도로 확인합니다.

[페이지 조회 모듈](https://github.com/heebaek200/stockflow/blob/main/frontend/src/async/createPageRequest.js)도 이 규칙을 재사용합니다. 한 페이지에 20개씩 표시할 때 거래처가 21개라면 마지막 한 곳은 화면 2페이지, API `page=1`에 있습니다. 이 항목을 삭제한 뒤 다시 조회해 목록이 비고 전체 건수가 20으로 돌아오면 `page=0`을 한 번 더 읽습니다. 그 사이에도 삭제가 이어져 범위를 벗어나면 사용자가 다시 조회하도록 안내합니다. [페이지 계산](https://github.com/heebaek200/stockflow/blob/main/frontend/src/utils/pagination.js)은 전체 건수를 `BigInt`로 다루고, 이동할 수 있는 마지막 위치에는 [서버의 공통 상한](api-design.md#공통-페이지-조회)을 적용합니다.

### 🏪 점포 등록 요청의 결과를 세 가지로 나누는 이유

점주가 등록을 눌렀는데 응답이 늦습니다. 여기서 화면의 대기를 취소해도 서버는 이미 점포를 저장했을 수 있습니다. [점포 등록 화면의 회귀 시험](contributions/heebaek200.md#case-store-create-uncertain)에서는 HTTP 상태와 본문을 함께 바꿔 봤습니다.

| 응답 예시 | 화면에서 할 일 |
|---|---|
| 정상 등록과 유효한 점포 ID | 해당 점포의 첫 설정으로 이동합니다. |
| 계약에 맞는 입력 오류 | 기존 값을 남겨 잘못된 항목을 고칠 수 있게 합니다. |
| HTML이 돌아온 408 또는 점포 ID가 없는 201 | 등록 여부를 확정할 수 없습니다. 자동 재제출을 멈추고 목록에서 확인하도록 안내합니다. |

반대로 점포를 **삭제**할 때는 화면의 정보가 오래됐을 수 있습니다. 목록에서 `deletable=true`를 받았더라도 그 뒤에 점원이 배정됐다면 삭제할 수 없습니다. 서버는 [점포를 잠그고 이력을 다시 확인](contributions/heebaek200.md#case-store-deletion)합니다. 이미 회수한 배정이나 논리 삭제된 품목도 이력에 포함합니다.

### 🏪 Tailwind CSS와 Three.js가 맡는 표현

[공통 스타일](https://github.com/heebaek200/stockflow/blob/main/frontend/src/style.css)은 Tailwind의 유틸리티와 테마 색상을 불러오고, 입력 폼과 대시보드처럼 구조가 다른 화면의 CSS를 함께 구성합니다. 예를 들어 버튼처럼 DOM 요소로 표현하는 작업과 캔버스에 직접 그리는 차트도 같은 의미의 색상을 참조할 수 있습니다.

[ThreeStorePicker](https://github.com/heebaek200/stockflow/blob/main/frontend/src/components/three/ThreeStorePicker.jsx)는 필요한 시점에 고정 버전의 Three.js 모듈을 CDN에서 불러와 점포 모형을 그립니다. 카드 목록은 이 작업을 기다리지 않습니다. WebGL을 초기화할 수 없을 때도 목록에서 점포를 열 수 있습니다. 사용자가 떠날 때 장면 자원과 렌더러를 `dispose()`로 정리합니다. React가 화면에서 캔버스를 제거해도 GPU가 쓰던 그래픽 자원을 해제하는 처리는 따로 필요합니다.

[점포 7개로 실행한 독립 실험](technical-validation/threejs-store-selection.md)에서 데스크톱 화면의 목록은 140ms에 선택할 수 있었고 첫 3D 프레임은 309ms에 표시됐습니다. 목록을 먼저 쓸 수 있다는 점을 확인한 단일 실행값입니다. 실제 점포 API의 응답 시간과 다양한 모바일 기기의 성능은 이 측정 범위에 들어가지 않습니다.

### 💡 직접 설명해 보기

**페이지를 열자마자 빈 목록이 보이면 데이터가 0건일까요?** 조회가 시작됐는지, 응답이 도착했는지부터 봅니다. [조회 상태 테스트](https://github.com/heebaek200/stockflow/blob/main/frontend/test/asyncRequest.test.js)는 초기·로딩·성공·빈 결과·실패·취소를 구분합니다. [페이지 보정 테스트](https://github.com/heebaek200/stockflow/blob/main/frontend/test/pageRequest.test.js)는 빈 페이지를 다시 읽어야 하는 경우까지 확인합니다.

**3D 화면에서 점포를 열면 카드와 다른 곳으로 갈까요?** 두 경로 모두 같은 함수를 사용합니다. 이미 한 곳에서 첫 설정을 마친 점주는 다른 점포의 대시보드도 바로 열 수 있습니다. 아직 마치지 않았다면 선택한 점포의 체크리스트를 확인합니다. [점포 진입 테스트](https://github.com/heebaek200/stockflow/blob/a2dd0ae47a4693f2e0ae6ea0d752a7855e002f15/frontend/test/storeSelectionNavigation.test.js)에서 조회 실패 시 이동하지 않는 조건을, [정보창 검증](contributions/life-random.md#case-store-focus-panel)에서 3D 로딩 중 초점을 옮긴 경우를 확인할 수 있습니다.

[↑ 목차](#contents) · [다음 장 ― 03 인증과 인가 →](#security)

<a id="security"></a>

## 🔐 03. 인증과 점포별 인가

**로그인한 점원이 오늘 받은 물건을 등록할 수 있습니다. 어제 등록한 수량도 고칠 수 있을까요?** 새 입고를 등록하는 권한과 지난 입고를 정정하는 권한을 따로 확인합니다. 계정의 신원을 확인하는 과정을 **인증**, 그 계정이 특정 자원에 대해 요청한 작업을 허용할지 판단하는 과정을 **인가**라고 합니다.

### ✉️ 이메일 확인과 회원가입 사이에 한 단계가 더 있는 이유

점주가 이메일로 받은 숫자 6자리를 확인하면 서버는 해당 이메일의 **일회용 가입 확인 토큰**을 돌려줍니다. 코드 확인과 가입이 서로 다른 요청이기 때문에 최종 가입 요청에서 어떤 이메일을 확인했는지 이어 줄 증거가 필요합니다.

| [인증 API](api-design.md#가입인증)에서 거치는 단계 | 서버가 보관하거나 확인하는 것 | 반복 요청에 대한 처리 |
|---|---|---|
| 발송 요청 · 202 | Redis에 발송 시도 ID, 이메일, 코드 검증값과 남은 시도 횟수를 5분 동안 보관 | 같은 이메일의 재발송은 60초간 제한합니다. |
| 코드 확인 · 200 | 같은 발송 시도인지 확인합니다. 성공하면 코드를 소모하고 10분짜리 가입 증명을 발급합니다. | 코드가 다르면 남은 횟수를 줄이고 다섯 번 틀리면 해당 확인 정보를 삭제합니다. |
| 직접 가입 · 201 | 제출한 이메일이 증명과 일치하면 이 요청이 증명을 먼저 예약합니다. MySQL에 계정을 만들고 성공한 증명을 소모합니다. | 동시에 온 요청이 같은 증명을 예약할 수 없습니다. 중복 이메일처럼 가입이 거절되면 자기 예약을 해제합니다. |
| 점주 로그인 · 200 | 이메일과 비밀번호를 확인하고 로그인 상태를 생성합니다. | 로그인마다 별도의 세션 ID를 발급합니다. |

[EmailVerification](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/service/EmailVerification.java)의 `HSETNX`는 예약 필드가 비어 있을 때만 값을 씁니다. [AccountService.signup](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/service/AccountService.java)은 이 예약을 확보한 뒤 DB 트랜잭션에서 계정을 만듭니다. **두 저장소에서 처리하는 일이 다릅니다.** Redis 예약은 같은 증명의 동시 사용을 제어하고 MySQL은 계정의 중복 생성을 막습니다. DB 커밋 후 증명 정리에 실패할 수도 있으므로 두 작업이 항상 함께 취소된다고 가정할 수 없습니다.

### 🔑 Google·네이버 로그인에서 돌아온 요청은 누가 시작했을까?

OAuth 2.0의 인가 코드 흐름에서 브라우저는 외부 서비스로 이동하고, 사용자의 동의 뒤 StockFlow의 콜백 주소로 돌아옵니다. Google은 신원 확인을 위한 OpenID Connect(OIDC)를 사용하고 네이버는 OAuth 2.0 사용자 정보 응답을 읽습니다. [Spring Security 연동 코드](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/security/social/SocialLoginConfiguration.java)가 외부 인증 절차를, StockFlow가 내부 점주 계정과 로그인 상태 생성을 맡습니다.

1. **출발** · `/api/auth/social/{provider}/start`에서 브라우저를 구분할 쿠키를 발급합니다. [SocialAuthorizationRequests](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/security/social/SocialAuthorizationRequests.java)는 요청별 확인값인 `state`와 공급자, 인증 요청 정보를 Redis에 저장합니다. 시작 기록의 유효 시간은 10분입니다.
2. **복귀** · 콜백을 받은 서버가 쿠키로 시작 기록을 찾습니다. [SocialFlows](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/security/social/SocialFlows.java)는 공급자·`state`·진행 단계를 대조하고 인증 요청을 한 번만 꺼냅니다. A가 시작한 흐름을 B가 이어받을 수 있습니다.
3. **신원 확인** · [SocialProfile](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/security/social/SocialProfile.java)은 Google의 검증된 ID 토큰에서 사용자를 식별하고 이메일 확인 여부를 봅니다. 네이버는 성공 코드와 사용자 정보 안의 ID를 확인합니다. 기존 가입자를 찾을 때 [SocialAccounts](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/service/SocialAccounts.java)가 쓰는 기준은 공급자와 그 공급자가 부여한 사용자 식별자의 조합입니다.
4. **가입 또는 로그인** · 새 계정을 만들 이메일이 부족하면 20분간 추가 확인 단계를 둡니다. 가입을 마치거나 기존 계정을 확인하면 StockFlow의 갱신 쿠키를 발급합니다. 브라우저는 URL의 성공 표시만으로 계정을 확정하지 않습니다. 진행 중인 탭과 로그인 상태를 확인하고 `GET /api/auth/me`로 실제 계정을 읽습니다.

외부 공급자가 확인한 신원과 StockFlow에서 할 수 있는 업무는 구분해야 합니다. 점포 소유자나 점원의 정정 권한은 StockFlow의 데이터에 있습니다. [소셜 로그인 통합 테스트](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/account/security/social/SocialLoginIntegrationTest.java)와 [인증 흐름 테스트](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/account/security/social/SocialFlowsTest.java)를 함께 보면 콜백 처리와 일회성 상태 관리를 나눠 확인할 수 있습니다.

### 🛡️ Spring Security가 먼저 확인하는 것

[SecurityConfiguration](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/_core/config/SecurityConfiguration.java)의 설정 일부입니다. 필터는 요청이 컨트롤러에 도달하기 전 검사합니다. 먼저 맞는 경로 규칙이 적용되므로 공개 경로 목록이 `/api/**`보다 앞에 옵니다.

```java
.authorizeHttpRequests(registry -> registry
        .requestMatchers(PUBLIC_AUTH_PATHS.toArray(String[]::new)).permitAll()
        .requestMatchers("/api/**").authenticated()
        .anyRequest().permitAll())
```

로그인 전에는 가입과 로그인을 시작할 수 있어야 합니다. 갱신과 로그아웃도 기존 액세스 토큰이 만료된 상태에서 호출할 수 있습니다. 이 경로들은 액세스 필터를 통과한 뒤 [인증 컨트롤러](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/controller/AuthApiController.java)에서 각 요청에 요구되는 자격 정보와 출처를 확인합니다.

보호 API에는 `Authorization` 헤더로 액세스 JWT를 보냅니다. JWT는 발급자와 계정, 역할, 로그인 세션 ID, 발급·만료 시각을 담은 서명된 토큰입니다. [AccessTokens.parse](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/security/AccessTokens.java)가 서명·발급자·시각·용도를 확인한 뒤 필터가 DB의 현재 계정과 Redis 세션을 대조합니다. 필터가 현재 요청에 인증된 사용자를 등록해야 업무 코드에서 계정 ID와 역할을 읽을 수 있습니다.

### 🍪 브라우저가 자동으로 보내는 쿠키와 출처 검사

| 관점 | 이 프로젝트의 처리 |
|---|---|
| 같은 출처와 CORS | 출처는 스킴·호스트·포트의 조합입니다. CORS는 브라우저가 다른 출처의 응답을 스크립트에 공개할 수 있는지 다룹니다. 화면은 상대 경로로 API를 요청하고, 개발 환경에서는 Vite가, 시연 환경에서는 Nginx가 요청을 전달합니다. 공통 Fetch는 `credentials: 'same-origin'`을 씁니다. |
| CSRF | 브라우저가 쿠키를 자동 전송하므로 다른 사이트에서 의도치 않은 요청을 만들 가능성도 고려합니다. 이 앱은 Spring의 기본 CSRF 필터를 끄고, 일반 보호 API에 명시적인 Bearer 토큰을 요구합니다. 갱신·로그아웃·소셜 가입 완료는 서버에서 `Origin`이 설정한 HTTPS 출처와 일치하는지 검사합니다. |
| 갱신 쿠키 | [RefreshCookies](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/security/RefreshCookies.java)는 `HttpOnly`로 자바스크립트의 직접 읽기를 막고 `Secure`로 HTTPS 전송을 요구합니다. `SameSite=Strict`와 `Path=/api/auth`로 전송 조건을 좁힙니다. |
| 소셜 인증 시작 쿠키 | 외부 사이트에서 돌아오는 최상위 GET 이동에 필요한 [시작 쿠키](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/security/social/SocialCookies.java)는 `Lax`입니다. 추가 가입을 제출할 때 쓰는 쿠키는 `Strict`입니다. |

### 🏪 점포와 작업 단위로 다시 확인하는 이유

점주가 점원에게 부여한 실입고 정정 권한을 회수했습니다. 화면에 버튼이 남아 있고 같은 JWT를 보내도 [StoreAuthorization](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/service/StoreAuthorization.java)은 최근 커밋된 배정 정보를 별도 읽기 트랜잭션으로 확인합니다. 아래 예시는 점포가 존재하고 이용권이 유효한 경우입니다.

| 요청 상황 | 서버의 판단 |
|---|---|
| 만료된 액세스 JWT로 보호 API 호출 | 인증 단계에서 401 `UNAUTHENTICATED` |
| 배정된 점포에 새 실입고 등록 | `STORE_WRITE` 검사 통과 후 품목과 수량 등 업무 조건 검사 |
| 같은 점포의 과거 실입고 정정 | `RECEIPT_CORRECTION`에 필요한 개별 권한이 없으므로 403 `ACCESS_DENIED` |
| 다른 점포의 ID를 지정 | 점포 범위를 벗어나므로 404 `RESOURCE_NOT_FOUND` |

[권한 통합 테스트](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/account/StoreAuthorizationIntegrationTest.java)는 같은 JWT로 권한 회수와 복원 전후를 비교합니다. 대시보드 조회와 실입고 정정은 독립적인 권한입니다. 이용권 만료와 배정 해제처럼 조건이 달라질 때의 응답은 [매장별 권한](business-rules.md#매장별-권한)과 해당 API에서 확인할 수 있습니다.

### 💡 직접 설명해 보기

**403을 받으면 토큰을 다시 받으면 될까요?** 이미 계정이 확인된 점원에게 정정 권한이 없다면 토큰을 갱신해도 거절됩니다. 화면은 해당 작업의 권한이나 이용 조건을 확인하도록 안내해야 합니다.

예를 들어 품목 편집 중 이용권이 끝나면 서버가 저장을 거절합니다. 점주는 만료를 확인한 뒤 결제 화면으로 갈 수 있고, 점원은 점주에게 확인을 요청합니다. [입력 중 만료 시험](contributions/yunah111111.md#case-entitlement-during-edit)에서는 입력값을 남기고 재제출을 막는지, 일반 권한 거절에도 결제를 안내하는 실수가 없는지 확인했습니다.

**브라우저가 시작 결과를 기억하다가 다른 서버로 이동하면 로그인 절차가 사라질까요?** 두 서버가 같은 Redis의 시작 기록을 확인합니다. 단, 기록이 만료됐거나 뒤에 시작한 다른 인증 흐름으로 교체됐다면 이전 콜백은 진행할 수 없습니다.

[↑ 목차](#contents) · [다음 장 ― 04 Redis →](#redis)

<a id="redis"></a>

## 🧠 04. Redis와 두 서버의 로그인 상태

**서버 A에서 로그인하고 B에서 재고를 조회한 뒤 A에서 로그아웃했습니다. B가 다시 같은 JWT를 받으면 어떻게 될까요?** 서명과 만료 시각이 유효해도 B는 401을 반환합니다. 로그아웃할 때 두 서버가 공유하는 Redis에서 해당 로그인 기록을 지웠기 때문입니다.

### 🗂️ 두 프로세스가 같은 세션을 보는 방법

A와 B는 각각 독립된 자바 프로세스입니다. A의 메모리에서 만든 객체는 B에서 바로 읽을 수 없습니다. Redis는 여러 프로세스가 네트워크로 접근해 **키로 값을 찾고 만료 시간도 지정할 수 있는 메모리 기반 저장소**입니다. StockFlow는 점포·재고·발주처럼 오래 보존할 기록은 MySQL에, 로그인과 이메일 확인처럼 유효 시간이 있는 상태는 Redis에 둡니다.

`SessionCreationPolicy.STATELESS`는 Spring Security가 이전 요청의 인증 정보를 서버의 HTTP 세션에서 복원하지 않도록 합니다. StockFlow는 요청마다 JWT를 확인하고 [LoginSessions](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/security/LoginSessions.java)가 Redis에서 해당 로그인 상태를 직접 읽습니다. 어느 서버가 요청을 받든 같은 기준으로 로그아웃과 유효 시간을 판단할 수 있습니다.

```mermaid
sequenceDiagram
    participant C as 브라우저
    participant A as 서버 A
    participant B as 서버 B
    participant R as 공유 Redis
    participant D as MySQL
    C->>A: 로그인
    A->>R: 새 세션과 만료 시간 등록
    A-->>C: 액세스 JWT와 갱신 쿠키
    C->>B: 재고 조회와 JWT
    B->>D: 역할과 계정 ID로 현재 계정 확인
    D-->>B: 계정 UUID와 인증 버전
    B->>R: 세션의 계정과 인증 버전 대조
    R-->>B: 유효
    B-->>C: 점포 권한 확인 후 재고 응답
    C->>A: 로그아웃
    A->>R: 현재 세션 삭제
    A-->>C: 204와 쿠키 만료
    C->>B: 이전 JWT를 사용한 지연 요청
    B->>D: 현재 계정 확인
    D-->>B: 계정 UUID와 인증 버전
    B->>R: 같은 세션 조회
    R-->>B: 기록 없음
    B-->>C: 401
```

위 순서도는 요청이 서로 다른 서버에 도착한 한 가지 예입니다. [로드 밸런서](#balancing)가 항상 A와 B를 번갈아 선택한다고 가정할 필요는 없습니다.

### ⏱️ 만료 시간 세 가지 읽기

**TTL**(Time To Live)은 값이 자동으로 사라질 때까지 남은 시간입니다. 브라우저가 갖고 있는 두 가지 자격 정보와 Redis의 로그인 기록은 각각 수명이 다릅니다.

| 대상 | 보관 위치와 기본 시간 | 시간이 지나면 |
|---|---|---|
| [액세스 JWT](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/_core/config/AuthSettings.java) | 각 탭의 메모리. 일반 환경 15분, `local` 프로필만 켰을 때 기본 12시간 | 현재 세션이 유효하면 새 액세스 토큰을 요청할 수 있습니다. |
| [갱신 쿠키](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/security/RefreshCookies.java) | 브라우저 쿠키 저장소. 발급할 때마다 `Max-Age` 7일 | 브라우저가 갱신에 사용할 쿠키를 더 이상 보내지 않습니다. |
| [로그인 기록](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/security/LoginSessions.java) | 공유 Redis. 미활동 3시간 | 이전 JWT와 쿠키가 브라우저에 남아 있어도 이 로그인은 사용할 수 없습니다. |

예를 들어 오전 9시에 로그인하고 11시에 재고 목록을 열었다면 인증 검사에서 미활동 만료 시각을 오후 2시로 연장합니다. 그 뒤 토큰 교체와 `GET /api/notifications` 요청만 이어지면 오후 2시에 세션이 만료됩니다. [인증 필터](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/_core/config/SecurityConfiguration.java)는 이 알림 조회 경로를 자동 요청으로 분류합니다. 반면 `GET /api/auth/me`는 인증을 통과하면 미활동 시간을 연장합니다. 화면에 변화가 없어도 어떤 요청이 전송됐는지가 중요합니다.

### 🔎 로그인 한 건에 저장하는 정보

Redis의 해시(Hash)는 하나의 키 아래 여러 필드를 보관하는 자료구조입니다. 로그인마다 `stockflow:login:{sid}` 형태의 키를 만들고 JWT의 `sid`로 찾습니다.

| 필드 | 확인하는 질문 |
|---|---|
| `id` · `role` | 토큰에 적힌 계정과 역할이 이 로그인에 해당하나요? |
| `hash` | 제출된 갱신 쿠키 안의 비밀값이 현재 유효한 값과 일치하나요? 비교용 해시를 저장합니다. |
| `version` | 이 세션의 갱신 토큰을 몇 번 교체했나요? 처음은 0입니다. |
| `activity` | 마지막으로 활동으로 인정한 요청이 언제였나요? |
| `accountUuid` | 로그인한 계정의 UUID가 현재 DB 계정과 같나요? |
| `authVersion` | 로그인 당시의 인증 버전이 [현재 점주 또는 점원의 인증 버전](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/account/security/AccountAuthentication.java)과 같나요? |

### 🪪 계정 번호가 같은데 왜 로그인을 거절할까요?

| 달라진 상황 | 비교할 값 | 이전 로그인에 미치는 영향 |
|---|---|---|
| 시연 DB를 다시 채워 계정 번호 7이 다른 사람에게 배정됨 | `accountUuid` | 새 계정의 UUID가 다르므로 Redis에 남은 이전 세션을 거절합니다. |
| 같은 점주가 비밀번호를 변경함 | `authVersion` | 계정의 인증 버전이 올라가 이전 로그인으로는 인증할 수 없습니다. |
| 한 탭에서 갱신 쿠키를 교체함 | `version` | 그 세션의 갱신 횟수만 늘어납니다. 같은 계정의 다른 로그인까지 무효화하지 않습니다. |

[계정 번호 재사용 시험](contributions/heebaek200.md#case-account-identity)에서는 예전 JWT로 업무 API에 접근하는 경로와 쿠키로 새 토큰을 받는 경로를 따로 검사했습니다. 인증을 통과한 뒤에도 [점포별 작업 권한](#security)은 다시 확인합니다.

### 🔄 두 탭에서 동시에 만료를 알아채면

갱신할 때마다 새 갱신 토큰으로 교체하고 직전 값을 다시 쓸 수 없게 하는 방식을 **회전**(Rotation)이라고 합니다. 두 탭이 같은 쿠키를 공유하기 때문에 각 탭이 독립적으로 갱신하면 한쪽이 정상 로그인 중에도 실패할 수 있습니다. 브라우저와 서버가 서로 다른 범위에서 이 문제를 처리합니다.

**브라우저에서는 갱신 요청을 모읍니다.** [session.js](https://github.com/heebaek200/stockflow/blob/main/frontend/src/auth/session.js)의 흐름입니다.

1. 먼저 `navigator.locks.request`로 같은 출처에서 쿠키를 바꾸는 작업을 한 번에 하나씩 진행합니다.
2. 기다리던 탭은 잠금을 얻은 뒤 다른 탭이 갱신을 마쳤는지 다시 확인합니다. `BroadcastChannel`로 현재 토큰을 전달받으면 재사용합니다. `localStorage`에는 로그인 세대, 버전, 진행 상태를 둡니다. 액세스 토큰 자체는 메모리에 둡니다.
3. 같은 로그인에서 갱신하면 `version`이 늘고 다른 계정으로 로그인하면 `generation`이 바뀝니다. 로그인 세대가 바뀌면 이전 계정으로 시작한 요청을 새 계정의 권한으로 다시 보내지 않습니다.
4. 공통 요청 함수는 `401 UNAUTHENTICATED`인 경우에 갱신을 거쳐 한 번만 재시도합니다. [화면 범위](https://github.com/heebaek200/stockflow/blob/main/frontend/src/auth/requestScope.js)가 바뀌거나 요청이 취소됐으면 재시도를 멈춥니다. 403이나 서버 장애도 이 갱신 조건에 해당하지 않습니다.

[점주 비밀번호 변경](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/auth/session.js)은 예외입니다. 401을 받으면 쿠키 잠금을 먼저 풀고 인증을 복구합니다. 응답이 사라졌을 때도 ‘다시 확인’은 인증 상태만 확인합니다. 이미 비밀번호가 바뀌었다면 예전 비밀번호로 변경 요청을 반복해도 같은 결과를 얻을 수 없기 때문입니다. [두 로그인으로 확인한 결과](contributions/life-random.md#case-owner-password-recovery)

**Redis에서는 한 갱신 값이 한 번만 쓰이게 합니다.** 두 서버가 모두 교체 전 값을 읽었더라도 실제 변경 순간에 한 번 더 대조해야 합니다. [LoginSessions의 ROTATE](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/account/security/LoginSessions.java)는 비교와 변경을 Redis가 실행하는 Lua 스크립트 한 번으로 묶습니다. 중간에 다른 명령이 끼어들 수 없는 성질을 여기서 **원자성**이라고 합니다.

```lua
if redis.call('HGET', KEYS[1], 'hash') ~= ARGV[1] then return nil end
if redis.call('HGET', KEYS[1], 'id') ~= ARGV[3]
    or redis.call('HGET', KEYS[1], 'role') ~= ARGV[4] then return nil end
if redis.call('HGET', KEYS[1], 'accountUuid') ~= ARGV[6] then return nil end
local version = redis.call('HGET', KEYS[1], 'authVersion')
if ARGV[4] == 'OWNER' and (not version or version == '') then version = '0' end
if version ~= ARGV[5] then return nil end
redis.call('HSET', KEYS[1], 'hash', ARGV[2])
redis.call('HINCRBY', KEYS[1], 'version', 1)
```

`KEYS[1]`은 해당 로그인 키입니다. `ARGV[1]`은 제출한 값의 해시, `ARGV[2]`는 다음 값의 해시입니다. A의 교체가 끝나고 B가 이전 값을 제출하면 첫 줄의 비교가 실패합니다. B는 401을 받고 A가 갱신한 세션은 유지됩니다. 이 스크립트에는 미활동 시간을 다시 설정하는 `EXPIRE`가 없습니다.

여기서 Lua의 지역 변수 `version`은 `authVersion`을 읽습니다. 기존 점주 세션에 인증 버전만 없으면 초기값 0으로 비교합니다. 반면 계정 UUID가 없으면 누구의 세션인지 구분할 수 없어 갱신을 거절합니다. 마지막 줄에서 증가시킨 Redis 필드 `version`은 갱신 횟수입니다.

### 🧪 정상·경합·장애를 나눠서 검증하기

| 확인한 질문 | 실험 조건과 관찰 | 해석 범위 |
|---|---|---|
| 같은 쿠키로 두 서버에 동시에 갱신하면? | [독립 인증 실험 5.2절](technical-validation/redis-jwt.md)에서 매회 2개씩 30회 요청해 성공 30건, 거절 30건을 기록했습니다. | 서버가 회차마다 한 건만 처리했습니다. |
| 탭 두 개가 함께 만료를 감지하면? | [같은 실험 5.3절](technical-validation/redis-jwt.md)에서 만료 요청 40건, 갱신 20건, 재시도 성공 40건을 확인했습니다. | 두 탭의 갱신이 매회 하나로 모였습니다. 실험의 짧은 만료 시간과 오류 코드는 당시 검증용 구현 기준입니다. |
| 실제 화면에서 계정을 바꾸면? | [계정 QA 04a](qa/account.md)에서 로그인 변경과 로그아웃이 다른 탭에도 곧바로 반영됐습니다. | 화면 확인은 계정 변경의 전파까지 다뤘습니다. [세션 테스트](https://github.com/heebaek200/stockflow/blob/main/frontend/test/session.test.js)는 계정 변경과 늦은 응답을 별도 조건으로 다룹니다. |
| Redis가 응답하지 않으면? | [격리 환경 재검증](qa/infrastructure.md)에서 같은 토큰으로 계정 조회를 반복했습니다. 정상 200·118ms, 정지 중 500·5,031ms, 같은 Redis 재시작 후 200·3,257ms였습니다. | 서버가 세션을 확인할 수 없는 동안 보호 요청을 거절했습니다. 측정 범위는 로컬 백엔드와 격리한 Redis 7.4입니다. |

[Redis 연결 설정](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/application.yaml)은 연결 대기 3초, 명령 대기 5초입니다. 이전 실험의 60초 대기와 비교하면 장애를 더 빨리 알 수 있습니다. 두 설정은 각각의 단계에 적용되므로 모든 HTTP 요청이 정확히 5초 안에 끝난다는 보장은 없습니다. 같은 세션으로 재접속한 결과도 그 실험에서 기록이 유지됐을 때의 결과입니다.

### 💡 직접 설명해 보기

**왜 Redis 장애를 인증 만료와 다르게 처리할까요?** 만료된 로그인은 새로 인증하면 됩니다. 상태 저장소 자체에 연결할 수 없을 때는 토큰을 거듭 갱신해도 검증할 수 없습니다. 현재 앱의 보호 API는 이 경우 500 `INTERNAL_ERROR`를 반환합니다.

**백엔드를 두 대 운영하면 Redis도 자동으로 두 대가 되나요?** 시연 서버 B도 A에 있는 Redis를 사용합니다. 백엔드 프로세스를 하나씩 교체하는 동안 세션을 공유할 수 있지만, A 인스턴스 전체가 중단되면 Redis도 영향을 받습니다. [두 서버의 배치](#balancing)와 [무중단 배포의 검증 범위](#rollout)를 구분해서 보세요.

[↑ 목차](#contents) · [다음 장 ― 05 실입고 요청 →](#receipt)

<a id="receipt"></a>

## 🧾 05. 실입고 요청과 Spring MVC

**React가 만든 JSON이 어떻게 재고 기록이 될까요?** 처음에 쿠키 8개가 있던 3번 점포로 돌아가겠습니다. 점원은 7번 품목을 12개 받았습니다. 주문한 수량, 받은 수량, 저장 후의 현재고는 서로 다른 값입니다. 이 요청에는 **이번에 받은 수량**만 보냅니다.

### 📮 주소와 본문, 헤더가 전달하는 정보

```http
POST /api/stores/3/receipts HTTP/1.1
Content-Type: application/json
Idempotency-Key: 30d13375-2003-4721-8760-78951ae3524d
```

```json
{
  "receivedAt": "2026-12-21T09:00:00+09:00",
  "items": [
    { "itemId": 7, "quantity": 12 }
  ]
}
```

설명용 요청에서 인증 정보는 생략했습니다. 주소의 `3`은 작업할 점포, 본문의 `7`은 대상 품목입니다. 헤더의 UUID는 브라우저가 **이번 저장 동작**에 붙인 번호입니다. 누가 요청했는지는 서버가 로그인 정보에서 확인합니다. 클라이언트가 화면을 연 뒤에 판매가 일어났을 수도 있으므로 현재고는 저장 순간 서버가 다시 읽습니다.

| 구간 | 코드에서 찾을 이름 | 어떤 값이 다음 단계로 넘어갈까요? |
|---|---|---|
| 폼 | [ReceiptCreateForm](https://github.com/heebaek200/stockflow/blob/main/frontend/src/pages/receipts/ReceiptCreateForm.jsx) | 입고 시각과 품목별 입력값을 모으고, 입력에 문제가 있으면 해당 줄을 알려 줍니다. |
| 화면 | [ReceiptsPage](https://github.com/heebaek200/stockflow/blob/main/frontend/src/pages/receipts/ReceiptsPage.jsx) | 새 저장에 `crypto.randomUUID()`로 키를 만들고 본문과 묶어 현재 탭에 보관합니다. |
| API 모듈 | [createReceipt](https://github.com/heebaek200/stockflow/blob/main/frontend/src/api/receiptApi.js) | 화면의 숫자 입력을 JSON 정수로 변환하고 요청 키를 헤더에 넣습니다. |
| 인증과 라우팅 | [Spring Security 설정](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/_core/config/SecurityConfiguration.java) · [StockReceiptApiController](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/controller/StockReceiptApiController.java) | 인증한 계정, URL의 점포 번호, 헤더, 본문을 컨트롤러 메서드의 인자로 전달합니다. |
| 업무 처리 | [StockReceiptService.create](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/inventory/service/StockReceiptService.java) | 점포 쓰기 권한을 확인합니다. 새 요청이면 입고와 품목별 상세를 만듭니다. |
| 중복 확인 | [StockAttemptService.execute](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/inventory/service/StockAttemptService.java) | 키와 본문이 같은 요청의 성공 기록이 있으면 최초 응답을 돌려줍니다. |
| 재고 처리 | [StockChangeService](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/service/StockChangeService.java) | 최신 수량에 입고량을 더합니다. 수량·버전과 변동 사유를 함께 기록하고 알림 조건을 판단합니다. |
| 응답 | [StockReceiptResponse.Created](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/dto/StockReceiptResponse.java) · [공통 요청 함수](https://github.com/heebaek200/stockflow/blob/main/frontend/src/api/http.js) | 저장된 입고 번호와 반영 직후 품목별 재고를 반환합니다. 클라이언트는 공통 응답의 `data`를 꺼내 사용합니다. |

### 🧩 컨트롤러와 서비스가 나누는 일

Spring MVC는 요청 경로, HTTP 메서드, 데이터 형식에 맞는 메서드를 찾습니다. 컨트롤러의 `@PathVariable`은 주소 조각을, `@RequestHeader`는 요청 헤더를, `@RequestBody`는 JSON 본문을 읽습니다. `@AuthenticationPrincipal`은 인증 처리에서 확인한 사용자입니다. DTO는 이 경계에서 전달할 필드를 묶은 객체입니다.

[실입고 컨트롤러](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/controller/StockReceiptApiController.java)의 저장 메서드에서 요청과 응답이 바뀌는 지점입니다.

```java
StockReceiptResponse.Created created = receipts.create(principal, storeId, StockRequestKey.parse(requestKey),
        request.validated());
```

```java
return ResponseEntity.status(201).body(ApiResponse.success(201, created));
```

`request.validated()`가 실패하면 서비스 메서드가 시작되지 않습니다. 반면 7번 품목이 현재 점포의 활성 품목인지 판단하려면 DB가 필요합니다. 형식이 맞아도 점포가 다르거나 저장 직전에 품목이 삭제됐다면 등록할 수 없습니다. [입력 DTO](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/dto/StockReceiptRequest.java)와 [점포 권한 검사](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/account/service/StoreAuthorization.java)를 나누어 읽으면 그 차이가 보입니다.

### 🧪 같은 12를 숫자와 문자열로 보내면

| JSON의 입력 조각 | 서버가 확인하는 사실 | 결과 |
|---|---|---|
| `"quantity": 12` | 정수이고 양수입니다. | 나머지 권한·업무 검사를 계속합니다. |
| `"quantity": "12"` 또는 `12.0` | 문자열이나 소수 형식입니다. | 400 · `INVALID_REQUEST` |
| `"quantity": 0` | 정수지만 실입고 한 줄의 최소값 1에 못 미칩니다. | 400 · `VALIDATION_FAILED`와 필드 코드 `OUT_OF_RANGE` |
| 같은 `itemId`가 두 줄 | 한 입고 안에 같은 품목이 반복됩니다. | 뒤에 나온 줄의 `items[1].itemId`에 오류를 연결합니다. |
| `receivedAt`에 시간대 없음 | 어느 시각인지 단일 시점으로 바꿀 수 없습니다. | `receivedAt`의 `INVALID_FORMAT` |

[JsonInput](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/_core/validation/JsonInput.java)은 정수 여부와 64비트 범위를 따로 확인합니다. 화면에서도 같은 문제가 있습니다. 예를 들어 JavaScript에서 `9007199254740993`을 일반 `Number`로 바꾸면 끝자리가 바뀔 수 있습니다. [재고 JSON 변환기](https://github.com/heebaek200/stockflow/blob/main/frontend/src/api/inventoryJson.js)는 안전 범위를 넘는 정수의 원래 숫자 토큰을 보존합니다. 큰 값을 정확히 전송할 수 없는 브라우저에서는 전송을 중단합니다. 품목 ID나 버전을 잘못 반올림하면 다른 대상을 읽거나 충돌 판단을 틀릴 수 있기 때문입니다.

### ⚠️ 수량을 확인하는 요청도 POST인데 재고가 바뀔까요?

`POST /api/stores/{storeId}/receipts/quantity-check`와 `POST /api/stores/{storeId}/sales/quantity-check`는 입력과 이력을 비교해 경고를 보여 줍니다. 수량을 담은 본문을 보내지만 이 단계에서는 재고를 변경하거나 예약하지 않습니다.

예를 들어 최근 판매량을 작은 순서로 놓으면 **1, 2, 2, 3, 4, 5개**입니다. 가운데 두 값의 평균인 2.5개가 중앙값입니다. 판정 전에 3개로 반올림하면 13개 판매를 놓치게 됩니다.

| 업무 | 계산 방법 | 경고가 시작되는 입력 |
|---|---|---|
| 개수 단위 판매 | 10개 이상이면서 중앙값의 5배 이상 | 2.5 × 5 = 12.5이므로 13개 |
| 실입고 | 입고 이력의 중앙값이 똑같이 2.5라면 3배 이상 | 2.5 × 3 = 7.5이므로 8단위 |
| 폐기·분실 | 현재고의 절반 이상 | 현재고 20개라면 10개. 20개는 전량 소진으로 구분 |

[이력 조회](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/inventory/repository/StockMovementRepository.java)는 취소를 제외하고 정정한 수량을 반영해 품목별로 최근 10건까지 고릅니다. [중앙값 비교](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/inventory/service/QuantityWarning.java)는 유효한 이력이 5건 이상일 때 적용합니다. 판매를 입력하는 점원에게는 [경고 여부만 전달](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/inventory/service/QuantityCheckService.java)합니다.

**경고와 저장 거절은 어떻게 다를까요?** 수량이 평소보다 많아도 확인 후 저장할 수 있습니다. 하지만 확인창을 열어 둔 동안 다른 점원이 먼저 판매할 수 있습니다. [두 사람이 각각 70개를 판매한 시험](contributions/a67286268-oss.md#case-quantity-warning)에서 뒤에 저장한 요청은 최신 재고 30개를 기준으로 거절됐습니다.

### 📬 성공 응답과 문의 ID 읽기

7번 품목의 단위가 개(`EA`), 저장 전 재고 버전이 4였다고 가정합니다. 아래 입고 번호와 추적 번호는 설명용입니다.

```json
{
  "status": 201,
  "code": "SUCCESS",
  "message": "요청을 처리했습니다.",
  "data": {
    "id": 81,
    "stocks": [{ "itemId": 7, "quantity": 20, "unit": "EA", "version": 5 }]
  },
  "errors": [],
  "traceId": "8b8e17a1-2713-4ad5-9ae1-fd98589f8084"
}
```

| 식별자 | 무엇을 찾을 때 쓰나요? | 같은 저장을 다시 보내면 |
|---|---|---|
| `Idempotency-Key` | 사용자가 시도한 한 번의 저장 | 같은 번호를 사용합니다. |
| `data.id` | DB에서 확정된 실입고 한 건 | 처음 성공한 입고 번호 81을 받습니다. |
| `data.stocks[0].version` | 그 품목의 변경 순서 | 최초 성공 순간의 버전 5를 돌려줍니다. 이후 판매가 있었다면 현재 버전은 더 클 수 있습니다. |
| `traceId` | 서버가 처리한 HTTP 요청 한 번 | 요청이 새로 들어올 때마다 새 추적 번호를 만듭니다. |

[TraceIdFilter](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/_core/config/TraceIdFilter.java)가 요청 단위 값을 로깅 문맥에 넣습니다. [ApiResponse](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/_core/error/ApiResponse.java)는 성공 응답에도 오류 응답에도 이 값을 담습니다. [공통 예외 처리기](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/_core/error/ApiExceptionHandler.java)는 입력 오류를 `errors`에 넣어 돌려줍니다. 개발자 도구의 **네트워크 → receipts → 응답**에서 `items[0].quantity`가 보인다면 첫 줄 수량 입력부터 살펴보세요.

**확인 질문 · 입고 번호가 있는데 요청 번호가 왜 필요할까요?** 통신이 끊기면 DB에서는 81번이 생겼어도 브라우저는 그 번호를 모릅니다. 저장 전에 브라우저가 만든 번호라야 첫 응답을 받지 못한 상태에서도 같은 작업을 가리킬 수 있습니다.

[↑ 목차](#contents) · [다음 장 ― 06 잠금과 멱등성 →](#consistency)

<a id="consistency"></a>

## 🔁 06. 트랜잭션·잠금·멱등성

세 상황을 나눠 봅시다. **같은 입고를 두 번 전송**하면 중복을 막아야 합니다. **서로 다른 두 판매**는 모두 유효할 수도 있고 재고가 부족할 수도 있습니다. **재고를 세는 사이 다른 사람이 판매**했다면 어느 시점의 수량인지부터 다시 확인해야 합니다.

### 🧾 한 입고에 딸린 다섯 기록

| 질문 | 실제 테이블 | 쿠키 예시에서 남는 사실 |
|---|---|---|
| 누가 언제 받았나요? | `stock_receipt` | 81번 입고, 점포, 작업자와 입고 시각 |
| 무엇을 받았나요? | `stock_receipt_line` | 7번 품목 12개. 품목이 추가되면 상세 행도 늘어납니다. |
| 지금 몇 개인가요? | `stock_balance` | 해당 점포의 7번 품목은 20개, 버전 5 |
| 왜 바뀌었나요? | `stock_movement` | 이전 8, 증감 +12, 결과 20. 입고 상세를 참조하는 `RECEIPT` 이력 |
| 같은 요청을 또 받으면요? | `stock_receipt_request` | 요청 키가 있을 때 본문 비교값과 입고 번호, 최초 성공 결과를 저장 |

[실입고 서비스](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/service/StockReceiptService.java)의 `@Transactional(isolation = Isolation.READ_COMMITTED)`가 이 작업의 경계를 만듭니다. **커밋**은 변경을 확정하고 **롤백**은 이번 처리 중의 변경을 취소합니다. 두 번째 품목을 처리하다 수량 범위를 넘으면 첫 번째 품목의 재고와 먼저 만든 입고 기록도 남아서는 안 됩니다.

재고 변경 메서드의 `Propagation.MANDATORY`는 이미 열린 트랜잭션을 요구합니다. 입고나 판매와 떨어져 재고만 따로 확정되는 일을 막습니다. `READ_COMMITTED`에서는 다른 트랜잭션이 확정한 데이터를 읽을 수 있습니다. 두 쓰기가 같은 값을 읽고 덮어쓰는 문제를 해결하기 위해 별도의 잠금과 조건 검사도 사용합니다.

### 🔑 서버 A에서 저장하고 B에서 다시 확인하기

```mermaid
sequenceDiagram
    participant UI as 점원 화면
    participant A as 서버 A
    participant DB as 공용 MySQL
    participant B as 서버 B
    UI->>A: 키 K · 쿠키 12개
    A->>DB: K 선점과 품목 잠금
    A->>DB: 입고 81 · 재고 20 · 최초 결과 저장
    DB-->>A: 커밋
    A--xUI: 201 응답 유실
    UI->>B: 같은 K · 같은 본문
    B->>DB: K 잠금 조회와 저장 결과 확인
    DB-->>B: 입고 81 · 당시 재고 20
    B-->>UI: 기존 결과로 201
```

이 그림은 요청이 다른 백엔드로 갈 수 있는 상황을 설명합니다. 실제 배포 시험에서 그 순간 특정 입고를 A와 B에 차례로 보냈다는 측정 기록은 아닙니다.

1. 화면은 점포·역할·계정별로 `sessionStorage`에 키와 본문을 보관합니다. 같은 탭에서 새로고침해도 보류된 시도를 찾을 수 있습니다. 탭을 닫거나 브라우저 저장소를 지우면 이 단서는 사라질 수 있습니다.
2. 서버는 먼저 현재 쓰기 권한을 확인합니다. 그 뒤 점포·역할·계정·요청 키 네 값을 [복합 기본키](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/schema.sql)로 사용합니다. 다른 점포나 다른 사람의 요청과 구분할 수 있습니다.
3. [요청 저장소](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/repository/StockReceiptAttemptRepository.java)는 MySQL의 `INSERT ... ON DUPLICATE KEY UPDATE`로 동일 키를 선점한 뒤 `SELECT ... FOR UPDATE`로 읽습니다. 먼저 조회하고 빈 결과를 본 두 서버가 동시에 새 입고를 만드는 문제를 막습니다.
4. 서비스는 마이크로초 단위로 맞춘 입고 시각, **요청 순서대로** 나열한 품목과 수량으로 비교값을 만듭니다. 같은 키의 내용이 다르면 `409 CONFLICT`, 같고 성공 기록이 있으면 저장한 결과를 읽습니다.
5. 처음 처리하는 키라면 입고, 재고, 최초 결과를 같은 트랜잭션 안에서 확정합니다. 먼저 처리하던 쪽이 롤백하면 미완료 입고와 선점 행도 함께 취소됩니다.

```java
StoredAttempt prior = repository.lock(key, hash);
if (!MessageDigest.isEqual(hash, prior.requestHash())) {
    throw new BusinessException(ErrorCode.CONFLICT);
}
if (prior.responseBody() != null) {
    return json.readValue(prior.responseBody(), responseType);
}
```

위 [처리 분기](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/inventory/service/StockAttemptService.java)에서 말하는 **멱등성**은 같은 작업을 여러 차례 요청해도 업무 결과가 한 번만 반영되는 성질입니다. 같은 상품을 같은 시각에 한 번 더 받았을 때는 새 키를 발급합니다.

| 20개가 된 직후의 행동 | 저장 결과 | 재고 |
|---|---|---:|
| ‘같은 요청 다시 확인’으로 키 K와 12개 재전송 | 기존 입고 81의 성공 결과 재사용 | 20 |
| 키 K를 유지하며 13개로 변경 | 충돌로 거절. 실수로 입력했다면 정정 절차 이용 | 20 |
| 실제 두 번째 배송 12개를 새 키로 등록 | 별도 입고 한 건 추가 | 32 |

**현재 경계** · API 자체는 요청 키를 생략한 호출도 받습니다. 이 경우 같은 키로 재확인하는 보호가 없습니다. 또한 성공 응답을 다시 돌려받은 뒤 매장의 최신 수량이 궁금하면 현재고를 다시 조회해야 합니다.

### 🔑 같은 키로 판매와 출고를 요청하면 어떻게 될까요?

실입고·판매·출고가 [공통 중복 처리](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/inventory/service/StockAttemptService.java)를 사용합니다. 각 업무가 **같은 시도**를 판단하는 범위는 저장소에서 정합니다.

| 저장소 | 점포·역할·계정·요청 키가 모두 같은 경우 |
|---|---|
| `stock_receipt_request` | 실입고끼리 비교합니다. |
| `stock_deduction_request` | [판매와 출고](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/inventory/service/StockDeductionService.java)를 `api_type`으로 구분합니다. 판매는 `SALES`, 소비 출고와 폐기·분실은 `ISSUES`입니다. |

현재고 100개에서 같은 키로 10개 판매를 두 번 보내면 변동은 한 건이고 90개가 남습니다. 같은 키를 출고에 썼다면 판매와 별도로 처리합니다. 반면 같은 출고 키로 소비 출고를 폐기·분실로 바꾸면 요청 본문이 달라져 충돌합니다.

`Propagation.MANDATORY`는 호출한 업무가 이미 트랜잭션을 시작했어야 한다는 뜻입니다. 최초 결과를 저장하지 못했다면 요청 선점, 재고 변경, 변동 이력을 함께 되돌립니다. 성공한 요청을 다시 보낼 때도 **현재 권한을 먼저 확인**하므로 권한을 회수한 계정에 과거 응답을 돌려주지 않습니다.

### ⚖️ 마지막 쿠키 한 개를 동시에 판매하면

두 서버가 모두 재고 1을 읽고 각각 판매 1건을 기록한 뒤 재고를 0으로 바꾸면 최종 수량만 봐서는 잘못을 알기 어렵습니다. 판매는 두 건인데 물건은 한 개였습니다. 그래서 **현재고와 변동 이력 양쪽**을 검사합니다.

| 순서 | 먼저 잠근 요청 | 뒤에 온 요청 |
|---|---|---|
| 1 | 품목과 현재고 행의 쓰기 잠금을 얻고 최신 수량 1을 읽습니다. | 같은 품목의 잠금을 기다립니다. |
| 2 | 재고 0과 판매 이력 한 건을 확정합니다. | 잠금을 얻고 갱신된 재고 0을 읽습니다. |
| 3 | 성공합니다. | 0에서 1을 더 빼면 음수가 되므로 `409 INSUFFICIENT_STOCK`으로 거절됩니다. |

충돌할 수 있는 행을 수정 전에 잠그는 방식을 **비관적 잠금**이라고 합니다. [StockChangeService.lockBalance](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/service/StockChangeService.java)는 품목과 재고를 잠근 뒤 영속성 문맥의 값도 새로 읽습니다. [동시 판매 테스트](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java)의 `allowsOnlyOneConcurrentDeductionOfTheLastUnit`에서 두 요청을 함께 확인할 수 있습니다.

여러 품목을 다루면 잠금 순서도 중요합니다. 첫 요청이 7번을 잡고 9번을 기다리는데 다른 요청이 9번을 잡고 7번을 기다리면 **교착 상태**가 됩니다. 실입고는 품목 ID 오름차순으로 처리합니다. 화면의 입력 순서가 9, 7이더라도 잠금은 7, 9이고 응답은 다시 9, 7입니다. 같은 두 품목의 역순 대기를 줄이는 규칙이며 모든 종류의 교착을 제거한다는 보장은 없습니다.

### 📏 재고를 세는 동안에는 잠그지 않는 이유

직원이 창고를 돌아보는 동안 다른 직원의 판매까지 멈출 수는 없습니다. 실사 시작에 읽은 버전과 저장 직전 버전을 비교해 사이에 변화가 있었는지 판단합니다. 저장 시점에는 같은 재고 쓰기 잠금도 사용합니다. 다음은 [실사 처리 코드](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/service/StockChangeService.java)의 일부입니다.

```java
if (balance.getVersion() != expectedVersion) {
    throw new BusinessException(ErrorCode.STOCKTAKE_STALE);
}
```

[수동 검증 05a·05b](qa/inventory.md)에서는 서로 다른 두 계정으로 다음 순서를 확인했습니다.

| 시점 | 점주가 센 양 | DB 현재고 | 저장 동작 |
|---|---:|---:|---|
| 점주가 실사 시작 | 97g | 100g | 화면에 실사 시작 버전을 보관 |
| 점원이 원두 2g 소비 출고 | 97g | 98g | 재고 버전 증가 |
| 점주가 원래 화면에서 저장 | 97g | 98g | 충돌 안내와 최신 변동 표시. 새 실사 변동 없음 |
| 최신 재고와 실측값을 확인하고 재저장 | 97g | 97g | 최신 98g에서 **−1g** 조정 한 건 기록 |

수량이 원래 값으로 돌아와도 도중에 판매와 입고가 있었다면 버전은 달라집니다. `0`을 실측한 것과 수량을 입력하지 않은 것도 다릅니다. [화면 테스트](https://github.com/heebaek200/stockflow/blob/main/frontend/test/inventoryStocktakeScreen.test.js)는 기존 입력 보존, 빈칸 거절, 명시적 0의 재저장을 구분합니다.

### 📝 잘못 기록한 12개를 9개로 정정하면

그사이 3개를 판매했다면 현재고는 17개입니다. 실입고의 새 유효 수량 9개와 직전 수량 12개의 차이 **−3개**를 현재고에 적용해 14개가 됩니다. 이어서 10개로 다시 정정하면 직전 유효 수량 9개를 기준으로 **+1개**를 반영해 15개가 됩니다. 원래의 12개는 최초 기록에 남습니다.

[정정 서비스](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/service/StockRevisionService.java)와 [공통 재고 변경](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/service/StockChangeService.java)은 잠금을 얻은 뒤 최신 유효 수량을 기준으로 증감량을 계산합니다. 정정 사유와 원본 변동을 연결합니다. 이미 소비한 재고까지 취소해 음수가 된다면 변경을 거절합니다. 여러 품목의 입고 전체를 취소하다 한 줄에서 실패하면 다른 줄도 함께 되돌립니다.

**확인 질문 · 잠금이 있는데 요청 키는 왜 필요할까요?** 잠금은 두 작업이 최신 수량을 기준으로 순서대로 실행되게 합니다. 두 번째 작업이 같은 배송의 재전송인지는 요청 키가 알려 줍니다. 키가 다르면 순서대로 두 번 더하는 것이 올바른 처리일 수도 있습니다.

[↑ 목차](#contents) · [다음 장 ― 07 MySQL →](#mysql)

<a id="mysql"></a>

## 🗄️ 07. MySQL·JPA·인덱스

Spring Data JPA는 자바 객체를 통해 데이터를 다루는 저장소 인터페이스를 제공합니다. Hibernate가 JPA 구현체로 객체와 테이블의 매핑을 처리하고 SQL을 실행합니다. MySQL의 InnoDB는 행을 저장하고 잠금·트랜잭션과 제약을 적용합니다. 여기서 가장 중요한 질문은 **자바 객체의 값과 DB에 확정된 값이 언제 달라질 수 있을까**입니다.

### 🧱 테이블 하나를 세 가지 관점으로 보기

| 관점 | 어디를 보면 될까요? | 재고 20개의 의미 |
|---|---|---|
| Java 객체 | [StockBalance](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/entity/StockBalance.java) | `quantity`와 `version`을 함께 읽고 점포·품목 관계를 따라갈 수 있습니다. |
| 조회와 변경 | [StockBalanceRepository](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/repository/StockBalanceRepository.java) | 점포와 품목으로 행을 찾거나, 알고 있는 버전과 일치할 때만 갱신합니다. |
| 저장 규칙 | [schema.sql](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/schema.sql) | 같은 점포와 품목의 현재고 행이 두 개 생기는 일을 유일 제약으로 막습니다. |

**영속성 문맥**은 한 작업 중에 JPA가 읽어 둔 엔티티와 변경을 관리하는 공간입니다. 같은 행을 이미 읽었다면 자바 메모리 속 값이 남아 있을 수 있습니다. 재고 변경 전에는 `entityManager.refresh(balance, LockModeType.PESSIMISTIC_WRITE)`로 잠금과 최신값 확인을 함께 처리합니다.

일반적인 객체 수정은 JPA가 변경을 추적하지만, `advanceVersion`은 여러 필드를 한 번에 갱신하는 JPQL을 직접 실행합니다. JPQL은 테이블명 대신 엔티티와 속성으로 쓰는 질의입니다. 다음은 [저장소 메서드](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/repository/StockBalanceRepository.java)의 조건을 읽기 쉽게 정렬한 것입니다.

```sql
UPDATE StockBalance b
   SET b.quantity = :quantity
     , b.version = b.version + 1
     , b.updatedAt = :updatedAt
 WHERE b.id = :id
   AND b.version = :expectedVersion
```

변경한 행이 한 개여야 다음 단계로 갑니다. 코드의 `@Version` 선언을 보고 모든 변경을 Hibernate가 자동으로 처리한다고 가정하면 이 부분을 놓치게 됩니다. **초기 재고를 0개로 확정**한 경우도 수량만 보면 처음과 같습니다. 버전을 올려야 기록이 없는 상태와 0개를 확인한 상태를 구분할 수 있습니다. 이 갱신 뒤에는 `refresh`로 객체를 다시 읽어 새 버전을 변동 이력에 연결합니다.

### 🧷 기본키·외래 키·유일 제약의 역할

```mermaid
erDiagram
    STOCK_RECEIPT ||--|{ STOCK_RECEIPT_LINE : contains
    STOCK_RECEIPT ||--o| STOCK_RECEIPT_REQUEST : identifies
    STOCK_BALANCE ||--o{ STOCK_MOVEMENT : records
    STOCK_RECEIPT_LINE o|--o{ STOCK_MOVEMENT : source
```

위 그림은 저장이 완료된 입고의 연결만 보여 줍니다. `stock_movement`에는 실입고 외에 판매·출고·실사도 들어갑니다. 특정 재고 변동이 가리키는 원본을 확인하면 현재 수량만으로는 알 수 없는 변경 사유를 추적할 수 있습니다.

| 제약 | 조합 또는 참조 | 막는 문제 |
|---|---|---|
| 기본키 | `stock_receipt_request`의 점포, 역할, 계정, 요청 키 | 같은 사람이 같은 점포에서 같은 요청을 동시에 선점하는 문제 |
| 복합 기본키 | [`stock_deduction_request`](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/resources/db/schema.sql#L215-L227)의 점포, 역할, 계정, API 종류, 요청 키 | 판매와 출고가 서로의 성공 응답을 돌려주는 문제 |
| 유일 제약 | `stock_balance`의 점포와 품목 | 한 품목의 현재고가 두 행으로 갈라지는 문제 |
| 유일 제약 | `stock_movement`의 현재고 ID와 변경 버전 | 같은 재고 버전에 변동 이력이 두 개 생기는 문제 |
| 외래 키 | `stock_receipt_request.receipt_id` → `stock_receipt.id` | 성공한 요청 기록이 존재하지 않는 입고를 가리키는 문제 |
| 유일 제약·외래 키 | `stock_deduction_request.movement_id` → `stock_movement.id` | 성공한 차감이 없는 변동을 가리키거나 두 요청이 하나의 변동을 공유하는 문제 |

복합키는 여러 열을 묶어 한 대상을 구분합니다. 관계를 보장하는 제약이 있어도 누가 정정할 수 있는지, 어떤 시각을 영업일로 볼지는 업무 코드가 판단해야 합니다. 전체 관계와 열의 정확한 형식은 [데이터베이스 설계서](database-design.md#핵심-erd)에서 확인하세요.

### 🕘 12월 21일을 조회했는데 UTC로는 20일인 이유

한국 시간 12월 21일 00시 30분에 입고했다면 UTC 시각은 12월 20일 15시 30분입니다. DB의 UTC 날짜만 21일인지 확인하면 이 입고가 하루 전 목록으로 넘어갑니다.

[입고 이력 서비스](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/service/StockReceiptService.java)는 한국 시간의 하루를 UTC 범위로 바꾸고 [저장소](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/repository/StockReceiptRepository.java)는 다음 조건을 적용합니다.

| 비교 | 한국 시간 | UTC |
|---|---|---|
| 포함하는 시작점 | 12월 21일 00:00 | 12월 20일 15:00 |
| 포함하지 않는 끝점 | 12월 22일 00:00 | 12월 21일 15:00 |

시작은 `>=`, 끝은 `<`입니다. 하루의 마지막 순간을 23시 59분 59초로 잡으면 그 뒤 소수점 이하 시각의 데이터가 빠집니다. 다음 날 0시를 제외하는 방식은 두 날짜를 이어 조회해도 정확히 자정에 일어난 입고를 한 번만 포함합니다. [재고 변동 기록](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/service/StockChangeService.java)은 실제 발생 시각과 한국 업무 날짜를 함께 계산합니다.

### 🗂️ 게시글 30만 건에서 20개를 찾는 비용

인덱스는 열의 값을 일정한 순서로 정리해 놓은 탐색 구조입니다. 점주 게시판에서 최신 글 20개를 표시할 때, 필요한 것은 글 목록과 전체 건수, 그리고 화면에 나온 작성자 이름입니다. [목록 저장소](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/board/repository/OwnerPostRepository.java)는 글 목록과 건수를 따로 조회하고, 페이지에 필요한 작성자들을 묶어서 가져올 수 있도록 쿼리를 나눴습니다.

```sql
SELECT id
     , owner_id
     , created_at
     , title
  FROM owner_post
 WHERE deleted_at IS NULL
 ORDER BY created_at DESC
        , id DESC
 LIMIT 20 OFFSET 0
```

이 예는 실제 조회에서 정렬과 필터만 남겨 단순화했습니다. 작성 시각이 같은 글에도 ID를 두 번째 정렬 기준으로 두면 같은 데이터의 순서를 결정할 수 있습니다. [인덱스 정의](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/migration/V008__owner_post_indexes.sql)를 보면 다음 세 가지 질문에 각각 다른 열이 앞에 옵니다.

- **전체 최신 글**은 `(deleted_at, created_at, id)`에서 삭제되지 않은 범위를 역순으로 읽습니다.
- **작성자별 최신 글**은 `(owner_id, deleted_at, created_at, id)`로 작성자를 먼저 좁힙니다. 동명이인은 여러 작성자의 결과를 다시 정렬해야 합니다.
- **제목에 ‘교대’가 포함된 글**은 `(deleted_at, title)`도 활용합니다. `%교대%`는 앞부분을 몰라 제목의 시작 위치를 한 번에 찾을 수 없습니다. 필요한 열을 인덱스에서 읽더라도 많은 값을 검사합니다.

[측정 조건](qa/board-performance.md)은 격리 DB의 글 30만 건, 이 중 미삭제 27만 건입니다. 아래 숫자는 **단일 클라이언트에서 전체 목록 첫 페이지를 호출한 API 응답 시간**입니다.

| 단계 | 중앙값 | 비교할 때 주의할 점 |
|---|---:|---|
| 최초 쿼리와 기본 인덱스 | 964.33ms | 기준값 |
| 쿼리 구조 변경, 기본 인덱스 유지 | 365.80ms | 쿼리를 바꾼 효과만 먼저 확인 |
| 변경된 쿼리와 최종 인덱스 | 46.05ms | p95는 49.70ms. 전체 건수 조회 비용도 포함 |

중앙값은 관측값을 정렬했을 때 가운데 값이고 p95는 약 95%가 그 시간 이내였다는 뜻입니다. 목록 20개를 빨리 읽어도 `COUNT(*)`가 검사할 행이 많을 수 있습니다. 1000페이지에서는 `OFFSET`으로 앞의 20,000개를 건너뛰어야 합니다. 또한 인덱스가 늘면 새 글을 쓸 때 갱신해야 할 구조도 늘어납니다. [측정 결과와 실행 계획](contributions/JinwooLeeDev.md#board-result)은 동시 접속 처리량이나 쓰기 비용까지 측정한 결과로 확대할 수 없습니다.

### 🔧 새 DB와 이미 데이터가 있는 DB는 어떻게 맞출까요?

새 테이블을 만드는 일과 기존 결제·재고 이력을 보존하면서 제약을 바꾸는 일은 위험이 다릅니다. [스키마 운영 문서](deployment/db-schema-operations.md)에서 기존 DB 전환 순서와 공통 제약 검사 범위를 구별하세요.

| 위치 | 다루는 변경 | 예 |
|---|---|---|
| [초기 스키마](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/schema.sql) | 신규 DB에 필요한 테이블, 키와 인덱스 | 실입고 요청 테이블의 복합 기본키 |
| [기존 DB 변경 예](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/migration/V005__stock_receipt_request.sql) | 이미 사용 중인 DB에 새 구조를 적용 | 기존 실입고 데이터에 요청 이력 테이블 추가 |
| [버전별 공통 제약](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/constraints/V001__common_constraints.sql) | 지원하는 제약과 열 정의를 공통으로 확인 | 누락 여부와 정의의 일치 여부를 검사 |

[CommonSchema](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/_core/config/CommonSchema.java)는 실행 프로필에 따라 적용 범위를 구분합니다. `local`과 `ci`에서는 공통 제약을 적용할 수 있습니다. `dev`는 성공한 버전과 파일명, 내용의 체크섬을 `common_schema_history`에 남겨 기존 파일이 바뀌었는지 검사합니다. `demo`와 `prod`에서는 미리 반영된 정의를 검증합니다. 임의의 누락을 앱 시작 시 모두 고쳐 주는 방식으로 운영하지 않습니다.

두 서버가 같은 순간 시작할 수도 있습니다. [스키마 잠금](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/_core/config/PortOneSchema.java)은 같은 DB 연결에서 이름이 있는 MySQL 잠금을 획득하고 작업 뒤 해제합니다. 이 잠금은 스키마 검사를 순서대로 진행하기 위한 것입니다. 판매 요청마다 품목 행을 잠그는 것과 보호 대상이 다릅니다.

예를 들어 이미 재고가 있는 DB에 판매·출고 재시도를 도입하려면 [V013](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/resources/db/migration/V013__stock_deduction_request.sql)으로 요청 테이블을 만들고 [공통 제약 V007](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/resources/db/constraints/V007__stock_deduction_request_checks.sql)에서 `api_type`을 `SALES`와 `ISSUES`로 제한합니다. 두 파일의 번호는 각각 이관과 공통 제약의 순서입니다. [기존 DB 적용 절차](deployment/db-schema-operations.md)에서 대상에 맞는 파일을 구분합니다.

**확인 질문 · 배포 실패로 이전 앱 이미지를 실행하면 테이블도 돌아오나요?** RDS의 데이터와 구조는 컨테이너 수명과 독립적입니다. 이전 버전과 새 버전이 모두 읽을 수 있게 먼저 확장하고, 전환을 검증한 뒤 불필요한 제약을 정리할 수 있는지 확인해야 합니다. [버전이 섞이는 배포 단계](#rollout)에서 이 조건이 중요해집니다.

[↑ 목차](#contents) · [다음 장 ― 08 재고 알림 →](#notification)

<a id="notification"></a>

## 🔔 08. 재고 알림·스케줄러·메일

**부족 기준이 5개인 쿠키가 6개에서 4개로 줄었습니다.** 판매는 한 번 일어났는데 서버 두 대가 모두 알림을 만들고 메일도 보낼 수 있습니다. StockFlow는 세 가지 질문을 순서대로 확인합니다. 지금도 부족한가요? 오늘 이미 알렸나요? 메일을 보내기 시작한 서버가 있나요?

### 🕘 즉시 알림과 다음 날 재알림

[재고 상태](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/inventory/enums/StockAlertState.java)는 현재고가 부족 기준 **미만**이거나 과잉 기준 **초과**일 때 바뀝니다. 두 기준과 정확히 같으면 정상입니다. 점포에서 헤더 알림과 메일을 모두 켜고, 재알림 시각을 오전 9시로 설정했다고 가정합시다.

| 한국 시간 | 재고 변화 | 점주에게 보이는 결과 |
|---|---|---|
| 월요일 16시 | 6 → 5개 | 아직 정상입니다. |
| 월요일 17시 | 5 → 4개 | 부족 상태에 처음 들어가 즉시 알립니다. |
| 월요일 18시 | 4 → 8 → 3개 | 다시 부족해도 월요일의 같은 품목·상태로 이미 알렸습니다. |
| 화요일 09시 | 3개 유지 | 새 날짜에 부족 상태가 이어져 한 번 더 알립니다. |
| 화요일 09시 01분 | 3개 유지 | 다음 점검에서도 후보가 될 수 있지만 화요일 알림은 이미 있습니다. |

[스케줄러](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/notification/service/StockAlertScheduleService.java)는 정해진 시각에 함수를 실행하는 장치입니다. Spring의 아래 식은 초·분·시·일·월·요일 순서입니다. 첫 칸이 0이고 나머지가 별표이므로 매분 0초에 실행합니다.

```java
@Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
public void createDueStockAlerts() {
    ZonedDateTime localNow = clock.instant().atZone(BUSINESS_ZONE);
    int currentMinute = localNow.getHour() * 60 + localNow.getMinute();
```

오전 9시 2분이면 자정부터 542분이 지났습니다. 설정 시각이 지난 점포도 찾으므로 9시 정각을 놓쳐도 이후에 당일 후보를 다시 확인할 수 있습니다. 알림의 발생 시각은 UTC로 기록하고, 하루를 구분하는 날짜는 한국 시간으로 계산합니다. 한국의 화요일 0시 5분은 UTC로 월요일 15시 5분이므로 이 둘을 섞으면 월요일 알림이 화요일 알림까지 막을 수 있습니다.

### 🧩 후보 조회와 최종 판단을 나누는 이유

1. A와 B가 같은 품목을 발견해도 [예약 알림 처리기](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/notification/service/StockAlertProcessor.java)는 후보 한 건씩 점포 → 품목 → 현재고 순으로 잠그고 다시 읽습니다. 그사이 입고돼 8개가 됐거나 알림을 껐다면 이전 상태로 보내지 않습니다.
2. 점포에는 [공유 잠금](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/store/repository/StoreRepository.java)을 겁니다. 설정 변경은 기다리게 하면서 다른 거래가 점포를 참조할 수 있습니다. 품목과 현재고는 한 번에 한 작업이 변경하도록 보호합니다.
3. [알림 생성 서비스](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/notification/service/NotificationCreationService.java)가 알림을 구별하는 문자열을 만듭니다. 예를 들어 `stock:3:item:7:STOCK_SHORTAGE:2026-12-22`는 3번 점포 7번 품목의 해당 날짜 부족 알림입니다. [DB 제약](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/schema.sql)은 같은 점주의 같은 이벤트 키가 두 줄 저장되는 것을 막습니다.

이용권은 점주의 모든 매장에 적용되므로 [매일 한국 시각 오전 9시](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/notification/service/EntitlementExpiryScheduleService.java)에 점주별로 확인합니다. [만료 알림 처리기](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/notification/service/EntitlementExpiryProcessor.java)는 연장·환불 뒤 최종 만료일을 다시 읽고 7일·3일·1일 전인지 판단합니다. 이때는 최종 만료 시각과 며칠 전인지가 알림을 구분하는 기준입니다.

### ✉️ 알림 한 건과 메일 한 통은 어떻게 연결될까요?

SMTP는 애플리케이션이 메일 서버에 메시지를 넘길 때 쓰는 통신 규약입니다. 이미 전송한 메일은 MySQL의 롤백으로 회수할 수 없습니다. 그래서 재고 거래를 확정하기 전에는 보낼 내용을 DB에 남겨 두고, 확정된 뒤에 전송합니다.

```mermaid
flowchart TD
    Sale["판매 및 재고 변경"] --> Pending["알림과 메일 대기 행 저장"]
    Pending -->|롤백| Stop["변경 취소 · 전송 생략"]
    Pending -->|커밋| Event["커밋 후 리스너"]
    Sweep["매분 미시도 메일 조회"] --> Claim{"최초 시도 기록에 성공했나?"}
    Event --> Claim
    Claim -->|예| Send["SMTP에 전달"]
    Claim -->|아니요| Skip["다른 실행이 이미 시작함"]
```

- [메일 대기 행](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/notification/entity/EmailDelivery.java)에는 알림 발생 당시 품목명·수량·기준·단위를 복사합니다. 발송 전 재고가 회복돼도 점주는 경고가 발생한 시점의 값을 봅니다.
- [커밋 후 리스너](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/notification/service/NotificationEmailListener.java)는 `AFTER_COMMIT`에서 발송을 시작합니다. 커밋 직후 서버가 멈춰 전송을 시작하지 못했다면 [복구 스케줄러](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/notification/service/PendingEmailDeliveryScheduler.java)가 매분 미시도 행을 최대 100건씩 읽습니다.
- [발송 저장소](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/notification/repository/EmailDeliveryRepository.java)는 `PENDING`이고 시도 횟수가 0인 행에만 횟수를 1 더합니다. 동시에 두 서버가 요청해도 변경 행 수가 1인 쪽만 [메일 발송](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/notification/service/EmailDeliveryService.java)을 진행합니다.

| 대기 행 상태 | 알 수 있는 사실 | 다음 처리 |
|---|---|---|
| `PENDING` · 0회 | 아직 발송을 시작하지 않았습니다. | 복구 작업의 대상입니다. |
| `FAILED` | 메일을 구성하는 단계에서 실패했습니다. | 준비 단계의 원인을 확인합니다. |
| `PENDING` · 1회 | 발송 시도를 선점했지만 완료 여부가 남지 않았습니다. | SMTP가 이미 접수했을 수 있어 자동 재전송을 멈춥니다. |
| `SENT` | 메일 서버가 접수했습니다. | 실제 수신함 도착과 열람은 여기서 알 수 없습니다. |

**🤔 두 서버에서 실행하면 무조건 한 통이 도착할까요?** 중복 시도는 제한하지만 발송 도중 끊긴 통신의 결과까지 알 수는 없습니다. [통합 테스트](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java)는 커밋 이벤트와 복구 작업의 경합, 재알림 직전 입고, SMTP 응답 유실을 다룹니다. [시연 환경 수동 테스트](qa/notification.md)에서는 같은 날 재진입을 확인했고, 날짜를 바꾼 두 서버의 동시 실행과 SMTP 장애는 미검증으로 기록했습니다.

### 🔔 다른 점포로 이동하면 읽음 요청이 사라지는 이유

A점에서 B점 알림을 누르면 화면 이동과 서버의 읽음 처리가 일어납니다. 점포부터 바꾸면 A점 화면이 정리되면서 읽음 요청이 취소될 수 있습니다. [헤더 알림](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/components/layout/HeaderNotifications.jsx)은 다음 순서로 처리합니다.

1. 대상 점포에 접근할 수 있는지 확인합니다.
2. 미열람일 때만 읽음 요청을 보냅니다. 실패했다면 미열람 수를 그대로 둡니다.
3. 여전히 사용자가 선택한 이동이라면 점포와 화면을 바꿉니다.

읽음 처리가 성공한 직후 패널을 닫았다면 이동은 멈춰도 배지에는 성공을 반영해야 합니다. 이미 패널을 다시 열어 최신 개수를 받은 경우에는 늦게 끝난 요청으로 그 숫자를 바꾸지 않습니다. [같은 점포와 다른 점포를 비교한 회귀 시험](contributions/yunah111111.md#case-notification-read-switch)

[↑ 목차](#contents) · [다음 장 ― 09 결제와 환불 →](#payment)

<a id="payment"></a>

## 💳 09. PortOne 결제·환불과 복구

**결제창에는 취소가 표시됐는데 결제사에는 승인이 남았다면 어떤 기록을 믿어야 할까요?** 외부 결제와 StockFlow의 이용권 저장은 서로 다른 시스템에서 일어납니다. 브라우저는 결과 확인을 요청하고, 서버가 PortOne에서 해당 주문을 조회해 처리 방향을 정합니다. 이 프로젝트는 카카오페이와 토스페이 **테스트 채널**을 사용합니다.

### 🧾 주문과 이용권의 수명이 다른 이유

| 저장 위치 | 답할 수 있는 질문 | 예시 |
|---|---|---|
| `payment` | 이 점주가 어떤 거래를 준비했고 결과가 확정됐나요? | 9,900원 결제 한 건이 `PENDING`에서 `APPROVED`로 바뀝니다. |
| `entitlement` | 어느 기간에 서비스를 쓸 수 있나요? | 승인 한 건에 30일을 부여합니다. 유효한 기간이 남아 있으면 그 뒤에 이어 붙입니다. |
| `refund` | 이 결제를 전액 취소하려고 어떤 시도를 했나요? | 한 번 실패하고 다시 시도하면 두 시도의 결과를 따로 추적합니다. |
| `owner` | 지금 이 계정에서 처리 중인 결제나 환불이 있나요? | `pending_payment_id` 또는 `pending_refund_id`가 해당 건을 가리킵니다. |

이용권을 산 날과 효력이 시작되는 날은 다를 수 있습니다. 점포가 둘이라도 이용권은 점주 계정에 귀속됩니다. 따라서 같은 점주가 두 매장 화면에서 동시에 연장과 환불을 요청할 때는 **점주 한 명**을 기준으로 순서를 정해야 합니다.

### 🔄 준비와 확정 사이에 외부 조회를 두기

```mermaid
sequenceDiagram
    participant UI as 결제 화면
    participant API as StockFlow
    participant DB as MySQL
    participant PG as PortOne 테스트 채널
    UI->>API: 결제 준비와 요청 키
    API->>DB: 점주 잠금 · 결제 대기 행과 처리 중 참조 저장
    DB-->>API: 커밋
    API-->>UI: 결제 ID와 결제창 정보
    UI->>PG: 결제창 열기
    PG-->>UI: 결제창 결과
    UI->>API: 기존 결제 ID로 결과 확인
    API->>DB: 소유자와 현재 상태 확인 후 잠금 해제
    API->>PG: 저장된 주문 식별자로 결제 조회
    PG-->>API: 주문 정보와 외부 상태
    alt 주문 일치 및 승인 확인
        API->>DB: 다시 잠금 · 승인과 이용권 부여를 함께 확정
        API-->>UI: 승인 결과와 이용권
    else 조회 시간 초과
        API-->>UI: 503 · 기존 결제 재확인 안내
    end
```

1. [결제 준비](api-design.md#post-api-payments)에서 서버는 금액을 정하고 요청 키와 결제 수단을 확인합니다. 같은 점주가 같은 키와 수단으로 다시 요청하면 기존 거래를 찾고, 같은 키에 수단만 바꾸면 `409 CONFLICT`로 거절합니다.
2. [결제 컨트롤러](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/billing/controller/PaymentController.java)의 승인·결제창 취소·결제창 실패 경로는 모두 [PaymentService.confirm](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/billing/service/PaymentService.java)으로 이어집니다. 결과가 이미 확정됐으면 그 결과를 반환합니다. 대기 중이면 주문 ID, 상점, 채널, 통화, 금액을 대조합니다.
3. [PaymentTransactions](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/billing/service/PaymentTransactions.java)는 점주와 결제를 잠근 뒤 여전히 처리 중인지 확인합니다. 아래 세 줄이 같은 트랜잭션에 있습니다.

```java
payment.approve(transactionId, approvedAt);
entitlements.grantOnce(payment, approvedAt);
ownerOperations.clearPendingPayment(ownerId, paymentId);
```

다른 서버가 먼저 확정했다면 두 번째 서버는 저장된 결과를 돌려줍니다. DB에도 이용권의 `payment_id`에 고유 제약이 있습니다. 외부 응답을 기다리는 동안 잠금은 풀되, 처리 중인 건의 번호는 저장해 둡니다. 따라서 다른 신규 결제·환불 요청은 `409 BILLING_OPERATION_IN_PROGRESS`로 차단하면서 기존 거래의 재확인은 허용합니다.

### 🧭 실패와 결과 미확정을 나누기

| 외부에서 확인된 사실 | 서버의 판단과 다음 행동 |
|---|---|
| 주문 정보가 일치하고 `PAID` | 결제창에서 취소를 보고했더라도 승인 절차를 진행합니다. |
| 거절 또는 취소가 확정됨 | 결제는 `FAILED`가 되고 거절과 취소를 실패 사유로 구별합니다. |
| 결과 확인 중 통신이 끊김 | `503 PAYMENT_RESULT_UNCONFIRMED`를 반환하고 기존 거래를 유지합니다. 같은 주문으로 다시 확인합니다. |
| 같은 키로 **결제 준비**를 반복했는데 외부에 아직 주문이 없거나 `READY` | 같은 주문 ID로 결제창을 다시 열 수 있습니다. 확인 단계의 조회 실패와 구분해야 하는 경로입니다. |
| 외부 승인을 확인한 뒤 내부 결과 저장 중 예상 밖의 오류가 발생함 | [승인 API](api-design.md#post-api-payments-paymentid-approve)는 문의 안내를 반환합니다. 새 주문으로 다시 결제하면 중복 지출 위험이 있습니다. |

### ↩️ 환불을 두 번 누르거나 창을 닫았다면

[환불 규칙](business-rules.md#이용권-결제와-환불)에 따라 미환불 이용권 중 시작 시각이 가장 늦은 것부터 전액 환불합니다. 새 환불의 시간 제한은 **획득 시각부터 24시간까지**입니다. 오늘 오후 2시에 다음 달에 시작할 이용권을 샀다면 내일 오후 2시 정각까지 신청할 수 있습니다.

- [브라우저](https://github.com/heebaek200/stockflow/blob/main/frontend/src/pages/billing/refundAttemptStorage.js)는 계정·결제별 환불 요청 키를 `localStorage`에 남깁니다. Web Locks API로 두 탭에서 동시에 같은 키를 읽거나 새로 만드는 작업을 순서대로 진행합니다.
- [서버](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/billing/service/PaymentService.java)는 새 환불 시도에 외부 취소 요청용 키를 따로 부여합니다. 응답을 잃으면 취소 요청을 즉시 반복하는 대신 결제 내역에서 같은 취소 ID 또는 해당 시도에 붙인 식별 표식을 찾습니다.
- 취소 성공과 결제 전체 취소 상태, 금액이 일치해야 기간을 원복합니다. 미확정 시도는 시간이 지나도 기존 키로 재확인합니다. 실패가 확정되면 이용권을 유지하고, 자격을 다시 충족할 때 새 키로 재시도합니다.

**결제창이 닫혔는데 HTTP 500을 받았다면?** 승인 확인과 목록 갱신은 별개입니다. [저장 실패 시험](contributions/a67286268-oss.md#case-payment-rollback)처럼 DB에 대기 건이 남을 수 있어 목록부터 다시 읽고, 해당 결제가 없거나 목록 조회가 실패하면 상세를 확인합니다. 대기 상태일 때만 점주가 같은 ID로 결과를 재확인합니다. [이미 받은 승인 결과](contributions/yunah111111.md#case-approval-refresh)는 이후 이용권 조회가 실패해도 유지합니다.

**🤔 앱을 닫으면 서버가 알아서 모든 거래를 복구할까요?** 현재 흐름은 기존 거래에 대한 재조회에 의존합니다. 재확인이 늦어지면 이용권 반영도 늦어질 수 있습니다. [결제 서비스 테스트](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/billing/service/PaymentServiceTest.java)는 시간 초과와 거절을, [동시성 통합 테스트](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/billing/service/PaymentTransactionsConcurrencyIntegrationTest.java)는 같은 점주의 중복 승인·환불 경합을 검증합니다. [시연 채널 기록](deployment/issue-114-demo-pg-testing.md)과 [화면 수동 테스트](qa/billing.md)에서 두 수단의 승인·취소와 실제 재현하지 못한 PG 승인 거절을 구분해 볼 수 있습니다.

### 🧾 환불이 끝난 결제의 승인 기록은 지워야 할까요?

[결제 목록과 상세](https://github.com/heebaek200/stockflow/pull/283)는 서로 다른 질문에 답합니다. 목록에서 ‘이 결제는 지금 어떤 상태인가?’를 묻는다면 **환불 완료**를 보여 줍니다. 상세에서 ‘어떤 거래가 있었나?’를 묻는다면 최초 승인과 환불 결과를 함께 보여 줍니다. 승인 기록을 덮어쓰지 않아야 두 시점과 금액을 대조할 수 있습니다.

[↑ 목차](#contents) · [다음 장 ― 10 발주 추천 →](#forecast)

<a id="forecast"></a>

## 🧮 10. 수요 예측에서 발주 초안까지

**하루에 우유 5팩을 쓰는 카페가 내일 납품받을 물량을 정하고 있습니다.** 점주는 사흘 치만 확보하고 싶고, 거래처는 12팩 단위로 납품합니다. 다음 달 총수요, 입고일부터 사흘간의 소모량, 오늘 추가로 주문할 양은 각각 다른 질문입니다.

### 📊 하루 5팩이라는 근거는 어디에서 올까요?

[추천 실행 서비스](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationExecutionService.java)는 시작할 때 서버 시계를 한 번 읽습니다. 계산 중 자정이 지나도 오늘·어제·다음 달의 기준이 바뀌지 않습니다. 점포 소유권과 이용권을 확인한 뒤 [관측값](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationObservations.java)을 모읍니다. 판매로 재고를 차감하는 품목은 판매량을, 우유처럼 따로 소비 출고하는 원재료는 그 출고량을 사용합니다. 폐기와 실사 조정은 수요에서 제외합니다.

| 어제까지의 기록 | 표본에 넣는 값 | 이유 |
|---|---:|---|
| 월요일 소비 출고 6팩, 이후 1팩 줄여 정정 | 5팩 | 원래 소비일에 최종 유효 수량을 반영합니다. |
| 화요일 기록 없이 마감 | 0팩 | 이날 사용량이 0임을 확인했습니다. |
| 수요일 기록도 마감도 없음 | 제외 | 실제 사용량을 알 수 없습니다. |

이 세 날만 놓고 보면 관측 평균은 `(5 + 0) ÷ 2 = 2.5팩`입니다. 기록이 없는 날까지 분모에 넣으면 수요가 낮아집니다. 이 예는 평균의 원리를 보여 주며, 매장 기록을 추천에 사용하려면 별도의 표본 기준을 통과해야 합니다.

```java
static boolean useStoreHistory(long receiptCount, long observedDays) {
    return receiptCount >= 10 && observedDays >= 7;
}
```

[출처 선택](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationForecastSelector.java)은 두 조건을 함께 봅니다. 열 번째 실입고를 전부 취소하면 유효 입고는 9회로 돌아갑니다. 자체 이력이 부족할 때는 지역·매출 수준·매장 규모에 맞고 품목과 기준 단위도 일치하는 [상권 참고량](technical-validation/demo-area-demand-data.md)을 찾습니다. 시연에서는 부산 전포1동을 배경으로 구성한 가상 자료를 사용합니다.

| [시연 검증 기록](qa/recommendation.md) | 실제 결과 | 해석 |
|---|---|---|
| 본점 에스프레소 원두 · 입고 18회, 관측 21일 | `STORE_HISTORY` · 5,600g | 이 점포의 소비 이력을 사용했습니다. |
| 새 매장 에스프레소 원두 · 입고 0회, 관측 0일 | `AREA_REFERENCE` · 41,700g | 다른 매장의 조건을 참고한 추정치라는 경고가 필요합니다. |
| 새 매장 말차 파우더 · 사용할 표본 없음 | `NONE` · 산출 불가 | 근거가 부족한 이유를 표시하고 새 추천 이력을 저장하지 않습니다. |

**실입고 9회·관측 7일과 실입고 10회·관측 6일을 비교해 보세요.** 첫 매장은 입고 횟수, 두 번째 매장은 관측일이 부족합니다. 같은 상권 자료도 없다면 두 경우 모두 `NONE`입니다. [산출 불가 설명](https://github.com/heebaek200/stockflow/pull/293)은 `explanation`에 담긴 매장별 사유를 보여 줍니다. 참조 기간을 6일로 설정하면 관측일 7일을 확보할 수 없어 [설정 화면에서 먼저 안내](contributions/yunah111111.md#case-observation-window)합니다. 상권 자료로 추천받을 수 있으므로 설정은 저장할 수 있습니다.

### 📅 일평균을 모든 날에 똑같이 적용할까요?

[일별 예측](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationDailyDemand.java)에서는 날짜를 공휴일 → 주말 → 평일 순으로 분류합니다. 같은 시즌·날짜 유형에서 공휴일끼리는 요일을 묻지 않고 나머지 날은 요일까지 맞춥니다. 겨울 금요일 표본이 4팩과 6팩이라면 해당 패턴의 예상량은 5팩입니다. 표본이 하루뿐이거나 대상 날짜가 사용자가 설정한 시즌 밖이면 전체 관측 평균을 씁니다.

월평균 방식은 관측일이 있는 달마다 관측 평균에 그달의 일수를 곱합니다. 이 환산량들을 더해 대상 월의 총일수로 나눕니다. 월평균과 상권 참고량은 고정 일평균을 사용합니다. [기간별 계산](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationOrderPlan.java)은 이 값을 필요한 날짜에 적용해 입고 전 소모량과 입고 후 확보할 소모량을 따로 계산합니다.

### 📦 필요한 15팩이 주문량 24팩이 되는 과정

오늘 5팩을 쓸 것으로 예상했고 이미 3팩을 사용했습니다. 현재고는 사용분이 빠진 **4팩**입니다. 오늘은 마감 전이고 내일 납품받습니다. 아직 받지 않은 발주 기록은 현재고에 넣지 않습니다.

| 순서 | 계산 | 결과 |
|---|---|---:|
| 오늘 더 쓸 양 | 5팩 − 이미 반영된 3팩 | 2팩 |
| 입고일 시작 예상 가용재고 | 현재고 4팩 − 오늘 더 쓸 2팩 | 2팩 |
| 입고일부터 사흘간 쓸 양 | 하루 5팩 × 3일 | 15팩 |
| 안전재고 | 일평균 5팩 × 40% | 2팩 |
| 추가 필요량 | 15팩 + 2팩 − 2팩 | 15팩 |
| 최소 주문량 1팩, 한 상자 12팩 | 15 ÷ 12를 올려 2상자 | **24팩** |

[발주량 산식](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationOrderFormula.java)은 분자와 분모를 유지해 중간 반올림 오차를 줄입니다. 추가 필요량이 양수일 때만 최소 주문량과 비교하고, 거래처 발주 단위로 나누어 마지막에 올립니다.

```java
BigDecimal rounded = additionalNeed.numerator().max(minimumNumerator)
        .divide(denominator.multiply(multiple), 0, RoundingMode.CEILING)
        .multiply(multiple);
```

- 오늘 이미 마감했다면 오늘의 잔여 예상 소비는 0입니다. 당일 입고도 입고 전 예상 소비를 0으로 처리합니다. 예상보다 많이 팔린 날의 초과분을 내일 수요에서 빼지 않습니다.
- 입고 전에 재고가 바닥나면 시작 가용재고를 0으로 제한하고 **입고 전 부족**을 경고합니다. 이미 지나간 기간의 부족분까지 추가 주문하면 새 물량이 과다해질 수 있습니다.
- 24팩이 유통기한 안에 소비할 예상량보다 많으면 **폐기 위험**도 표시합니다. 비교 대상은 이번 권장 발주량입니다. 안전재고는 품목 설정에 따라 납품 소요 기간의 예상 소비량에 비율을 곱해 정할 수도 있습니다.

**🤔 0팩과 산출 불가는 화면에서 어떻게 다를까요?** 0팩은 이미 충분하다는 계산 결과입니다. 최소 주문량이 있어도 0을 유지하고 [추천 스냅샷](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationSnapshotWriter.java)에 당시 입력과 근거를 남깁니다. 산출 불가에는 그 근거가 부족합니다. [산식 테스트](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationOrderFormulaTest.java)와 [관측일 테스트](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationDailyDemandTest.java)에서 최소 주문량, 분수 계산, 확인된 0과 누락의 차이를 확인할 수 있습니다.

### 📝 추천량을 발주서로 옮기면 재고가 늘어날까요?

[단일 품목 발주 연계](https://github.com/heebaek200/stockflow/pull/300)에서는 **추천 → 작성 중인 발주서 → 저장한 발주 → 실입고**가 각각 별도 단계입니다. 점주가 실제로 주문할 수량과 납품받은 수량은 달라질 수 있습니다.

| 점주가 한 일 | 저장하거나 확인한 내용 | 현재고 |
|---|---|---|
| 원두 5,600g 추천을 새 발주서로 옮김 | 품목과 기준 단위 수량만 채웁니다. 거래처와 실제 발주일은 비워 둡니다. | 그대로 |
| 작성 도중 취소 | 새 발주 0건. 기존 추천 이력은 유지합니다. | 그대로 |
| 다시 작성해 5,000g으로 수정하고 거래처·발주일을 정해 저장 | 발주 1건을 기록합니다. 외부 거래처에 자동으로 주문하지 않습니다. | 그대로 |
| 이후 실제 납품분을 실입고로 저장 | 도착한 수량과 입고 시각을 기록합니다. | 실제 입고량만큼 증가 |

앞의 세 단계는 [Edge와 격리 DB에서 확인한 예](contributions/a67286268-oss.md#case-recommendation-order-draft)입니다. 현재 추천량이 양수일 때만 [같은 탭의 `sessionStorage`](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/pages/purchase/recommendationTransfer.js)로 넘기고, 값을 꺼낼 때 지워 새로고침으로 같은 초안을 다시 만들지 않습니다. [이동할 때와 저장 직전의 검사](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/pages/purchase/recommendationValidation.js)는 계정·점포·품목·단위를 다시 확인합니다. 마지막 조회와 실제 저장 사이에 단위가 바뀌는 경우까지 이 화면 검사로 막을 수는 없습니다.

[↑ 목차](#contents) · [다음 장 ― 11 AI 설명 →](#ai)

<a id="ai"></a>

## 💬 11. Spring AI와 Gemini 설명

**서버가 24팩으로 계산했는데 AI가 36팩이라고 답하면 어떻게 될까요?** 점주에게는 24팩과 기존 계산 근거가 남습니다. StockFlow에서 Gemini가 맡은 일은 계산 결과를 어떤 순서로 설명할지 고르는 것입니다. 서버는 숫자와 단위, 경고가 그대로인지 검사한 뒤 정해진 문장에 값을 채웁니다.

### 🧱 추천 계산과 설명 저장을 나눈 세 단계

| 순서 | 담당 코드 | 실패하면 어떻게 되나요? |
|---|---|---|
| 1. 추천 확정 | [RecommendationExecutionService](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationExecutionService.java)가 수량을 계산하고 사용한 근거와 함께 저장합니다. | 이 단계의 DB 오류는 추천 자체의 오류입니다. 산출 불가 결과에는 AI를 호출하지 않습니다. |
| 2. 설명 요청 | [RecommendationFacade](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationFacade.java)가 앞의 트랜잭션이 끝난 뒤 AI 클라이언트를 호출합니다. | 상위 트랜잭션이 여전히 열려 있으면 호출을 생략합니다. 통신 실패나 결과 검증 실패 시 기본 추천을 반환합니다. |
| 3. 설명 추가 | [RecommendationExplanationWriter](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationExplanationWriter.java)가 별도 트랜잭션에서 소유권과 이용권을 다시 확인하고 해당 스냅샷을 갱신합니다. | 저장한 행이 1건일 때만 응답에 AI 설명을 넣습니다. 갱신 실패 시 처음 저장한 결과를 유지합니다. |

2단계는 외부 응답을 기다리는 동안 DB 잠금과 연결을 계속 점유하지 않도록 분리했습니다. 요청을 보낸 사용자는 AI 응답이나 시간 초과까지 기다릴 수 있습니다. 화면이 먼저 기본 수량을 받고 나중에 AI 문장을 따로 내려받는 구조로 오해하기 쉬운 부분입니다.

### 📑 AI가 응답할 수 있는 범위를 코드로 정하기

[Spring AI 설정](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/config/RecommendationAiConfig.java)은 기능을 켠 환경에서만 `ChatClient`를 만들고 Gemini의 OpenAI 호환 API를 사용합니다. 외부에는 [수량과 계산에 사용한 값](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/dto/RecommendationAiRequest.java)을 전달합니다. 점포 ID는 서버 안에서 호출 수를 관리할 때 사용합니다. 계정 정보, 로그인 토큰과 점포 ID는 모델 입력에서 제외합니다.

[클라이언트](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationAiClient.java)는 설명 규칙을 `system`에, 이번 계산값을 `user`에 넣습니다. 마지막 `entity`가 JSON 응답을 [Java 응답 객체](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/dto/RecommendationAiResponse.java)로 변환합니다.

```java
RecommendationAiResponse response = chatClient.prompt()
        .system(SYSTEM_PROMPT)
        .user(input)
        .call()
        .entity(OUTPUT_CONVERTER);
```

앞의 우유 한 팩을 기준 단위 한 개(`EA`)로 등록했고 매장 이력을 썼으며 경고가 없다고 가정합시다. 아래는 가능한 **모델 응답 예시**입니다.

```json
{
  "recommendedQuantity": 24,
  "unit": "EA",
  "sourceType": "STORE_HISTORY",
  "warnings": [],
  "parts": ["RESULT", "SOURCE", "DEMAND", "AVAILABLE_STOCK", "SAFETY_STOCK", "ORDER_RULE"]
}
```

1. **형식 확인** · 중복 필드, 알 수 없는 속성, 정수 칸에 들어온 소수처럼 규격을 벗어난 값을 걸러냅니다.
2. **내용 확인** · [검증기](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationAiValidator.java)는 서버와 수량·단위·출처·경고가 같은지, 필수 설명 항목이 빠지거나 중복되지 않았는지 확인합니다. 예를 들어 [위 응답의 수량만 36으로 바꿔도](contributions/a67286268-oss.md#case-ai-json-validation) 설명을 버립니다.
3. **표시 문장 구성** · [문장 생성기](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationAiExplanationRenderer.java)가 서버 값을 써서 결과를 맨 앞에 둡니다. 나머지 근거는 모델이 고른 순서를 따르고, 양수 추천에서 빠진 주문 규칙과 서버 경고는 코드가 보충합니다.

### ⏱️ 느린 AI 때문에 다른 점포까지 기다리지 않도록

[기본 설정](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/application.yaml)에서 AI는 꺼져 있고 요청 제한 시간의 기본값은 10초입니다. 기능을 켜면 인증 설정과 모델명이 필요합니다. 외부 요청 재시도 횟수는 0으로 두고 [호출 제어 코드](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationAiGuard.java)가 아래 규칙을 적용합니다.

| 상황 | 동작 |
|---|---|
| [한 점포에서 2건 또는 서버 전체에서 4건](contributions/a67286268-oss.md#case-ai-store-isolation)을 처리 중 | 새 호출은 줄을 세우지 않고 기본 추천만 반환합니다. 한도는 **애플리케이션 인스턴스별**로 계산됩니다. |
| 시간 초과·요청 한도 초과·외부 서버 오류·연결 장애가 연속 3회 발생 | 30초 동안 외부 요청을 건너뜁니다. 모델이 잘못된 수량을 보낸 경우는 이 장애 횟수에 포함하지 않습니다. |
| 30초 경과 후 새 요청 도착 | 한 건만 보내 복구를 확인합니다. 검증된 설명이 오면 정상 동작으로 돌아가고 실패하면 다시 차단합니다. |

한 매장이 느린 요청으로 호출 자리를 전부 차지하는 문제는 점포별 동시 호출 한도로 막습니다. 외부 장애가 이어질 때 잠시 호출을 멈추고 한 건으로 복구를 확인하는 장치가 [**서킷 브레이커**](contributions/a67286268-oss.md#case-ai-circuit-breaker)입니다. 두 장치는 서버 A와 B에서 각각 동작합니다.

**복구 확인 중에 도착한 성공 응답을 믿어도 될까요?** 차단 전에 보낸 요청이 뒤늦게 끝날 수 있습니다. StockFlow는 [호출을 시작할 때 기록한 세대 번호](contributions/a67286268-oss.md#case-ai-late-success)를 대조해 이전 요청의 성공이 차단을 해제하지 못하게 합니다.

**🤔 AI를 끈 상태와 실제 시간 초과를 어떻게 구분할까요?** 두 경우 모두 `aiExplanation`이 `null`일 수 있습니다. [시연 서버의 시간 초과 시험](deployment/issue-115-demo-ai-explanation.md)에서는 B의 임시 컨테이너에서 실제 `TIMEOUT` 기록 1건과 HTTP 201 응답을 함께 확인했습니다. 권장량 18,300g, 단위, 출처, 경고, 기본 설명, 계산 근거가 정상 응답과 같았습니다. [호출 제어 테스트](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationAiGuardTest.java)는 시간을 제어해 30초 경계에서 한 요청만 통과하는지 확인합니다.

### 🌐 같은 모델을 쓰면 번역도 같은 방식으로 기다리면 될까요?

발주 추천은 설명이 늦어도 서버가 계산한 수량을 보여 줄 수 있습니다. 게시판에서는 원문이 그 역할을 합니다. [다국어 사전 검증](https://github.com/heebaek200/stockflow/issues/141#issuecomment-8135039391)에서 합성 문장을 실제 Gemini에 23회 요청해 21회 성공했고 성공한 응답은 평균 2,497ms가 걸렸습니다.

[실제 모델을 호출한 사전 검증](contributions/JinwooLeeDev.md#case-translation-validation)에서 같은 목록을 매번 번역할 때의 비용을 확인했습니다. [다국어 기능 브랜치](contributions/JinwooLeeDev.md#case-translation-budget)에서는 두 서버가 Redis로 추천과 번역의 호출량을 합산했습니다. 로컬 공급자 대역에서 번역을 재사용할 때 추가 호출이 없음을 확인했습니다. 실제 모델의 응답 시간과 대역으로 검증한 호출 횟수는 서로 다른 실험 결과입니다.

[↑ 목차](#contents) · [다음 장 ― 12 Docker →](#docker)

<a id="docker"></a>

## 🐳 12. Docker·Compose와 실행 환경

**저장소를 똑같이 내려받았는데 왜 내 컴퓨터에서는 가입 메일이 안 올까요?** 회원가입 한 번에도 화면, API 서버, 데이터베이스, 인증 상태 저장소, 메일 서버가 필요합니다. Java와 React 코드를 실행해도 메일을 받을 프로그램이 빠져 있으면 인증 코드를 확인할 수 없습니다. 팀은 개발 PC마다 필요한 세 가지 서비스를 [루트 Compose 파일](https://github.com/heebaek200/stockflow/blob/main/compose.yaml)에 적어 두었습니다.

### 📦 이미지 하나를 실행하면 컨테이너가 됩니다

| 용어 | 의미 | StockFlow에서 볼 수 있는 예 |
|---|---|---|
| 이미지 | 프로그램과 실행에 필요한 파일을 묶은 배포 단위 | `mysql:8.4`에서 `mysql`은 이미지 이름, `8.4`는 버전을 가리키는 태그입니다. |
| 컨테이너 | 이미지에 실행 설정을 적용해 격리한 프로세스와 그 실행 환경 | 같은 Redis 이미지로 띄운 개발용 Redis와 테스트용 Redis는 각자 다른 데이터를 가질 수 있습니다. |
| Docker Compose | 여러 서비스의 이미지, 포트, 환경변수, 연결 관계를 한 파일로 관리하는 도구 | 루트의 서비스 이름은 `mysql`, `redis`, `mailbox`입니다. |
| 볼륨 | 컨테이너를 교체해도 데이터를 이어 쓰도록 연결하는 저장 공간 | [시연용 Compose 예제](https://github.com/heebaek200/stockflow/blob/main/deploy/demo/compose.yaml)에서 Redis는 `redis-data`를 `/data`에 연결해 변경 기록을 남깁니다. |

로컬 개발에서는 **Spring Boot와 Vite를 PC에서 직접 실행**합니다. Compose로 준비하는 세 서비스를 계속 켜 둔 채 Java 코드나 화면을 수정할 수 있습니다. [시연 환경](deployment/aws-demo-operations.md#적용-환경)에서는 백엔드도 컨테이너에서 실행하고, MySQL은 AWS의 관리형 데이터베이스인 RDS에 둡니다.

### 🔌 포트 숫자 세 개를 읽는 법

루트 Compose 파일에서 MySQL의 포트와 상태 검사 부분을 발췌했습니다.

```yaml
ports:
  - "127.0.0.1:${DB_HOST_PORT:-3306}:3306"
healthcheck:
  test: ["CMD", "mysqladmin", "ping", "--host=127.0.0.1"]
  interval: 5s
  timeout: 5s
  retries: 24
```

왼쪽부터 **내 PC에서 연결을 받을 주소 → 내 PC의 포트 → 컨테이너 안의 포트**입니다. `127.0.0.1`은 그 프로그램이 실행되는 환경에서 자기 자신을 가리키는 루프백 주소입니다. PC에서 실행하는 Spring과 컨테이너 안에서 실행하는 상태 검사는 서로 다른 위치에서 이 주소를 사용합니다.

기존 MySQL이 PC의 3306번을 쓰고 있어 `DB_HOST_PORT`를 3307로 정했다면, Spring과 Workbench는 PC의 3307번에 연결합니다. Docker는 이 연결을 컨테이너의 3306번으로 전달합니다. **DB 접속 URL의 포트도 3307로 맞춰야 합니다.** 컨테이너 안의 상태 검사는 계속 자기 쪽의 3306번에 접근하므로, PC의 포트를 잘못 입력해도 컨테이너에는 `healthy`가 표시될 수 있습니다. [Compose의 호스트 포트와 컨테이너 포트](https://docs.docker.com/compose/how-tos/networking/)

| 내 PC의 기본 접속 지점 | 연결을 시작하는 쪽 | 확인할 수 있는 일 |
|---|---|---|
| `https://localhost:5173` | 브라우저 | [Vite 개발 서버](https://github.com/heebaek200/stockflow/blob/main/frontend/vite.config.js)가 화면을 제공하고 일반 개발 모드에서 `/api`를 백엔드로 전달합니다. |
| `127.0.0.1:8080` | Vite 프록시 | Spring Boot가 API를 처리합니다. 모의 API 모드에서는 이 전달을 생략합니다. |
| `127.0.0.1:3306` · `127.0.0.1:6379` | Spring Boot | MySQL에 매장의 기록을 저장하고 Redis에 인증 상태를 보관합니다. |
| `127.0.0.1:1025` | Spring의 메일 발송 코드 | 로컬 SMTP 서버인 Mailpit이 테스트 메일을 받습니다. |
| `http://localhost:8025` | 개발자의 브라우저 | 같은 Mailpit의 받은편지함에서 인증 코드를 읽습니다. |

예를 들어 메일 전송은 성공했지만 받은편지함이 보이지 않는다면 **1025는 전송 경로, 8025는 열람 경로**라는 사실부터 떠올리세요. 한 컨테이너가 여러 포트를 공개하는 이유입니다.

### 🔍 직접 확인하는 순서

[README의 로컬 구동 절차](https://github.com/heebaek200/stockflow/blob/main/README.md#로컬-실행-방법)로 개인 개발 환경을 준비한 뒤 저장소 루트에서 아래 명령으로 현재 상태를 조회합니다. 이 명령들은 실행 중인 서비스를 재생성하지 않습니다.

```sh
docker compose ps
docker compose port mysql 3306
docker compose port redis 6379
docker compose exec -T redis redis-cli PING
```

1. `ps`에서 MySQL과 Redis의 상태 검사가 통과했는지 확인합니다. 이 구성의 Mailpit에는 별도 상태 검사가 없으므로 받은편지함도 열어 봅니다.
2. 두 `port` 명령은 **컨테이너 쪽 포트**를 입력받아 PC 쪽 연결 주소를 알려 줍니다. 그 주소와 백엔드가 쓰는 주소를 대조합니다.
3. 마지막 명령에서 `PONG`이 오면 Redis 컨테이너 안의 명령이 Redis에 닿았습니다. 이어서 화면의 가입과 로그인까지 확인하면 Spring의 연결 설정과 요청 경로도 점검할 수 있습니다.

> **데이터가 남아 있을까요?** [로컬 프로필](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/application-local.yaml)의 `ddl-auto: create`는 백엔드 기동 시 Hibernate 관리 테이블을 다시 만듭니다. Docker의 저장 공간이 그대로여도 애플리케이션이 테이블을 재생성할 수 있습니다. 로컬에는 초기화해도 되는 개인 DB만 연결하세요. [시연 프로필](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/application-demo.yaml)의 `validate`는 기존 구조가 애플리케이션의 매핑에 맞는지 검사합니다.

### 🏗️ Java 코드는 어떻게 두 서버에 같은 모습으로 전달될까요?

[Dockerfile](https://github.com/heebaek200/stockflow/blob/main/Dockerfile)은 빌드를 마친 실행 JAR을 가져와 Java 21 실행 환경에 넣습니다.

```dockerfile
FROM eclipse-temurin:21-jre-noble
WORKDIR /app
COPY build/libs/stockflow-0.0.1-SNAPSHOT.jar app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
```

- Gradle의 `bootJar`가 먼저 실행 파일을 만듭니다. Docker는 이 파일을 복사하고 컨테이너가 시작될 때 실행할 명령과 사용자를 정합니다. [빌드 대상 제한](https://github.com/heebaek200/stockflow/blob/main/.dockerignore)으로 전달할 파일도 좁혔습니다.
- `EXPOSE 8080`은 프로그램이 사용할 포트를 설명합니다. 실제로 어느 주소에서 연결을 받을지는 서버의 포트 매핑과 접근 규칙에서 정합니다.
- A와 B가 같은 백엔드 이미지를 받아도 네트워크 설정은 다를 수 있습니다. 예를 들어 [Redis에 접근하는 경로](deployment/issue-85-aws-two-app-servers.md)는 같은 서버 안에서 접근하는 A와 사설망을 거치는 B에 맞게 정합니다.

**확인 질문 · 같은 이미지로 두 컨테이너를 띄우면 로그인 정보도 공유될까요?** 각 Java 프로세스의 메모리는 서로 독립적입니다. 로그인 상태를 이어 쓰려면 두 프로세스가 [같은 Redis 세션](#redis)을 조회할 수 있어야 합니다.

[↑ 목차](#contents) · [다음 장 ― 13 로드 밸런싱 →](#balancing)

<a id="balancing"></a>

## ⚖️ 13. 복수 서버와 로드 밸런싱

**A에서 로그인한 점원이 다음 순간 B에서 대시보드를 조회해도 될까요?** StockFlow는 API를 처리하는 Spring Boot를 두 대의 EC2 가상 서버에 하나씩 띄웁니다. 브라우저는 매번 같은 서비스 주소로 요청합니다. 어느 백엔드가 처리할지 결정하는 일은 서버 쪽에서 맡습니다.

### 🛣️ 한 주소에서 화면과 데이터가 갈라지는 지점

```mermaid
flowchart LR
    User["브라우저"] -->|"HTTPS 443"| N["A · Nginx"]
    N -->|"/login · /assets/"| Files["A · HTML · JS · CSS"]
    N -->|"/api/ · HTTP 80"| LB["내부 ALB"]
    LB -->|"HTTP 8080"| AppA["A · Spring Boot"]
    LB -->|"HTTP 8080"| AppB["B · Spring Boot"]
    AppA --> S[("A · 공유 Redis")]
    AppB --> S
    AppA --> D[("RDS · MySQL")]
    AppB --> D
```

이 그림은 [시연 도메인의 전환 기록](deployment/issue-86-alb-rolling-deployment.md#07-duckdns의-api를-내부-alb로-전환)을 기준으로 합니다. 화살표의 주소는 **바로 다음 단계의 수신 지점**입니다. 브라우저는 ALB의 내부 주소나 서버의 8080번 포트를 몰라도 됩니다.

| 구성 요소 | 요청이 도착하면 하는 일 |
|---|---|
| DNS와 TLS | 공개 도메인이 A의 주소를 가리킵니다. 브라우저는 HTTPS로 연결하고 A의 Nginx가 인증서를 제시해 암호화된 연결을 맺습니다. |
| Nginx | 정적 파일을 직접 읽어 보내고, API 요청은 다른 서버에 대신 전달하는 **리버스 프록시** 역할을 합니다. |
| 내부 ALB | AWS Application Load Balancer입니다. 들어온 HTTP 요청을 등록한 백엔드에 나눠 보냅니다. 백엔드를 교체할 때에는 요청을 받을 대상도 조절합니다. |
| 대상 그룹 | ALB가 요청을 보낼 인스턴스·포트와 상태 검사 방법을 묶은 설정입니다. StockFlow는 A와 B의 백엔드를 같은 그룹에 등록했습니다. |
| 공유 저장소 | 두 백엔드가 Redis에서 로그인 상태를 확인하고 같은 RDS에서 점포 권한과 업무 기록을 읽습니다. |

[도메인용 Nginx 예제](https://github.com/heebaek200/stockflow/blob/main/deploy/demo/nginx-domain.conf.example)의 다음 두 블록은 화면 주소와 파일 주소를 구분합니다.

```nginx
location /assets/ {
    try_files $uri =404;
}

location / {
    try_files $uri $uri/ /index.html;
}
```

실입고 화면에서 새로고침하면 브라우저가 `/stores/3/receipts`를 서버에 직접 요청합니다. 이 이름의 파일이 없어도 Nginx가 `index.html`을 보내면 React가 주소를 해석해 화면을 그립니다. 반면 JavaScript 파일이 사라졌을 때 HTML을 보내면 브라우저가 실행할 수 없습니다. 그래서 `/assets/`에서 찾지 못한 파일은 404로 응답합니다.

> **설정 예제와 실제 배치의 차이** · 최초 설정 파일은 API를 A의 로컬 8080으로 보냅니다. 이후 팀은 시연 도메인의 일반 API와 소셜 로그인 콜백 두 곳 모두 내부 ALB로 바꿨습니다. Nginx가 ALB의 DNS 이름을 다시 조회하도록 설정해 내부 주소가 바뀌어도 공개 도메인과 로그인·결제 복귀 주소를 그대로 쓸 수 있습니다. [전환 이유와 범위](deployment/issue-86-alb-rolling-deployment.md#02-기존-duckdns와-내부-alb를-선택한-이유)

### 🧩 한 사용자에게 같은 서버를 계속 배정하지 않아도 되는 이유

1. **A에서 로그인**하면 A가 액세스 토큰을 발급합니다. A와 B는 서명 검증에 필요한 설정을 공유합니다.
2. **B에서 다음 요청을 처리**할 때 B는 토큰을 검증하고 DB의 계정 정보와 공통 Redis의 세션을 대조합니다. 점원의 대시보드 조회 권한도 검사합니다.
3. **점주가 권한을 회수**하고 나면 같은 토큰으로 요청해도 다음 대시보드 조회가 거절돼야 합니다. 로그인한 상태에서도 업무 권한은 달라질 수 있습니다.

[두 서버에서 직접 확인한 결과](deployment/issue-85-aws-two-app-servers.md#19-점원-대시보드-조회-권한-회수-검증)는 다음과 같습니다.

| 같은 점원의 대시보드 요청 | A | B |
|---|---|---|
| 권한을 부여한 상태 | 200 · 성공 | 200 · 성공 |
| 권한 회수 저장 직후 첫 요청 | 403 · `ACCESS_DENIED` | 403 · `ACCESS_DENIED` |

여기서 확인한 것은 어느 서버에 도착해도 **같은 권한 판단**을 한다는 점입니다. 요청이 실제로 두 서버에 도착하는지도 따로 확인했습니다. [공개 주소 분산 시험](deployment/issue-86-alb-rolling-deployment.md#09-같은-https-주소의-요청-분산-확인)에서 미인증 계정 조회 12건이 모두 401을 반환했고 각 서버의 패킷 필터가 6건씩 수신했습니다. 이 짧은 표본으로 항상 절반씩 나뉜다거나 처리량이 두 배가 됐다고 결론 내릴 수는 없습니다.

### 🩺 상태 검사에서 401을 성공으로 보는 이유

이 시스템에서는 검사하는 위치마다 질문이 다릅니다. 예를 들어 **로그인 정보를 주지 않았을 때 계정 조회를 거절하는가**를 묻는다면 401이 기대한 결과입니다.

| 누가 어디를 검사하나요? | 기대 결과 | 확인 범위 |
|---|---|---|
| ALB가 각 대상의 `GET /api/auth/me`를 미인증으로 호출 | 401 | ALB에서 해당 인스턴스의 API까지 연결되고 인증 경로가 응답합니다. |
| 배포 스크립트가 새 컨테이너에 직접 요청 | 위의 401과 `GET /internal/deploy/ready`의 204 | 해당 백엔드가 MySQL에서 `SELECT 1`을 실행하고 Redis에서 `PONG`을 받았습니다. 확인 실패 시 준비 상태 경로는 503을 반환합니다. |
| 외부 측정 도구가 공개 주소를 통해 호출 | 로그인 HTML 200, 로그인한 점주의 대시보드 API 200과 정상 데이터 | 브라우저가 쓰는 공개 경로와 로그인 세션이 함께 동작합니다. |

[준비 상태 컨트롤러](https://github.com/heebaek200/stockflow/blob/main/src/main/java/com/stockflow/stockflow/_core/config/DemoReadinessController.java)는 시연 프로필에서만 동작합니다. 내부 검사 경로는 Nginx의 공개 API 전달 범위 밖에 있습니다. 로컬 검사까지 성공한 B가 ALB에서 실패한다면, **B 안에서 호출하는 경로와 ALB가 B로 연결하는 경로**의 차이를 살펴볼 근거가 생깁니다.

### 🧱 두 대가 있어도 함께 영향을 받는 부분

- B의 백엔드를 교체하는 동안 A가 API를 처리할 수 있습니다. 반대로 A의 **백엔드 컨테이너만** 교체할 때도 Nginx와 Redis는 A에서 계속 동작하고 B가 API를 받습니다.
- A **인스턴스 전체**가 멈추면 공개 진입점과 공유 Redis가 함께 사라집니다. 한 곳의 장애로 전체 서비스가 영향을 받는 이런 지점을 단일 장애점이라고 합니다.
- RDS 연결이 끊기면 두 백엔드 모두 재고를 읽고 쓸 수 없습니다. 요청 분산과 데이터 저장소의 가용성은 별도로 검증해야 합니다.

**확인 질문 · 화면을 열 수 있으면 API도 정상일까요?** `/login`은 A의 파일만 읽어도 열립니다. 로그인 동작에는 API와 저장소가 필요합니다. 두 요청을 나눠 확인하면 화면 제공과 업무 처리 중 어디에서 문제가 생겼는지 좁힐 수 있습니다.

[↑ 목차](#contents) · [다음 장 ― 14 무중단 배포 →](#rollout)

<a id="rollout"></a>

## 🚦 14. 무중단 배포와 실패 복구

**점주가 대시보드를 보고 있는 동안 백엔드의 코드를 바꿔야 합니다.** 두 서버를 동시에 재시작하면 어느 쪽도 요청을 받을 수 없는 순간이 생깁니다. StockFlow의 무중단 배포 목표는 백엔드를 한 대씩 교체하면서 같은 HTTPS 주소에서 화면과 로그인한 사용자의 API가 계속 응답하게 하는 것입니다. 이런 교체 방식을 **롤링 배포**라고 부릅니다.

### 🚥 먼저 B를 교체하고 다시 확인한 뒤 A를 교체합니다

아래 표에서 ‘제외’는 ALB가 **해당 백엔드로 보내는 새 요청**을 멈춘다는 뜻입니다. A를 제외하는 동안에도 A의 Nginx가 화면을 제공하고 API 요청을 ALB로 전달합니다.

| 단계 | A 백엔드 | B 백엔드 | 다음 단계로 넘어가는 조건 |
|---|---|---|---|
| 시작 | 기존 버전 | 기존 버전 | 지정된 두 대상이 정상이고 실행 중인 백엔드 이미지가 동일합니다. |
| B 제외 | 요청 처리 | 기존 요청 마무리 | A가 정상인 동안 B의 등록 해제가 완료됩니다. |
| B 교체 | 요청 처리 | 새 버전 기동 | 임시 후보와 교체한 백엔드의 로컬 검사를 통과합니다. |
| B 복귀 | 기존 버전 | 새 버전 | B가 ALB에서 `healthy`가 됩니다. A를 빼기 전에 상태를 다시 조회합니다. |
| A 제외·교체 | 새 버전 기동과 화면 교체 | 요청 처리 | A의 로컬 검사와 화면 검사를 통과합니다. |
| A 복귀 | 새 버전 | 새 버전 | 두 대상의 정상 상태를 확인하고 외부에서 HTTPS 경로를 점검합니다. |

**왜 등록 해제를 요청한 즉시 컨테이너를 끄지 않을까요?** 이미 B에서 처리 중인 입고 요청이 있을 수 있습니다. DB에 저장한 직후 프로세스를 끄면 점원은 성공 응답을 받지 못합니다. 새 요청을 끊고 진행 중인 연결에 마무리할 시간을 주는 과정을 **드레이닝**이라고 합니다. StockFlow는 [ALB 등록 취소 지연](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/edit-target-group-attributes.html#deregistration-delay)을 기본 300초로 유지합니다. 저장 결과가 불확실한 상황에는 [실입고 요청 키](#receipt)가 별도의 보호 장치로 작동합니다.

[배포 제어 코드](https://github.com/heebaek200/stockflow/blob/main/deploy/demo/rollout.py)에서 드레이닝을 담당하는 메서드입니다. 설명용 주석 두 줄을 생략했습니다.

```python
def drain(self, host, recovery=False):
    """Wait for completed deregistration before SSM may replace a container."""
    state = self.checked_state(host)
    if not recovery and state != "healthy":
        raise RuntimeError(f"{host}: both targets must be healthy before deployment.")
    try:
        self.change(host, "deregister-targets")
        self.wait(host, None, 390)
    except (RuntimeError, TimeoutError, subprocess.TimeoutExpired):
        if not recovery:
            self.join(host)
        raise
```

`checked_state`는 요청을 넘겨받을 반대쪽 서버가 정상인지 먼저 검사합니다. `None`은 대상 목록에서 빠진 상태입니다. 대기 중에도 5초 간격으로 상태를 다시 읽고 상대 서버가 계속 정상인지 검사합니다. 위 코드의 예외 처리에서는 일반 배포 도중 제외가 실패하면 아직 교체하지 않은 서버를 다시 등록하고 진행을 멈춥니다.

| 기다리는 일 | 설정 | 의미 |
|---|---|---|
| ALB 등록 해제 | 최대 390초 | 등록 취소 지연과 상태 전파를 기다릴 여유를 둡니다. |
| 새 백엔드의 [로컬 준비 상태](https://github.com/heebaek200/stockflow/blob/main/deploy/demo/verify-backend.sh) | 한 번의 검사 절차당 최대 90초 | 일정 간격으로 401과 204 응답을 확인합니다. |
| ALB 재등록 후 정상 복귀 | 최대 240초 | 서비스에 들어올 경로에서도 검사에 통과해야 다음 서버로 넘어갑니다. |

이 값은 대기를 중단할 기준입니다. 각각의 확인이 끝나는 대로 다음 단계로 넘어갑니다.

### 🔄 이전 화면과 새 화면이 함께 열려 있는 순간

점주가 방금 받은 `index.html`은 이전 버전의 `assets/app-old.js`를 참조한다고 가정해 봅시다. 다음 요청 전에 서버가 이 파일을 지워 버리면 새로 열린 탭은 잘 동작해도 기존 탭에서는 스크립트를 받지 못합니다.

[서버 A의 배포 스크립트](https://github.com/heebaek200/stockflow/blob/main/deploy/demo/deploy-release.sh)는 새 버전에서 필요한 해시가 붙은 정적 파일을 먼저 배치합니다. 기존 파일도 남겨 둔 상태로 마지막에 `index.html`을 한 번에 교체합니다. 이때 **원자적 교체**란 파일을 읽는 쪽에서 기존 완성본 또는 새 완성본을 보게 한다는 의미입니다. 복구할 때도 이전 화면과 새 화면이 각각 참조한 파일을 유지합니다.

백엔드에도 두 버전이 공존하는 구간이 있습니다. 예를 들어 B가 새 컬럼을 사용하고 A는 이전 컬럼을 계속 읽는다면 먼저 두 버전이 함께 쓸 수 있는 DB 구조를 준비해야 합니다. 백엔드 이미지 복구만으로 이미 바뀐 테이블이나 거래 데이터가 되돌아가지는 않습니다. [DB 변경 절차](deployment/db-schema-operations.md#신규-db-준비-및-기존-db-변경)와 [배포 전 스키마 확인 기록](deployment/issue-86-alb-rolling-deployment.md#12-순차-배포-전-시연-db-확인)을 함께 확인하는 이유입니다.

### 🔐 인증 서버를 한 대씩 교체할 수 없는 경우

이전 서버는 계정 번호와 역할을 알고, 새 서버는 [계정 UUID](#redis)까지 확인합니다. 두 버전을 함께 두면 똑같은 로그인 요청도 어느 서버가 받느냐에 따라 결과가 달라질 수 있습니다. 그래서 [기존 DB의 V014 이관](deployment/db-schema-operations.md)은 다음 순서를 따릅니다.

1. 인증 요청을 중단하고 [V014](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/resources/db/migration/V014__account_uuid.sql)로 기존 계정에 UUID를 채웁니다. 점주와 점원 각각 전체 행 수와 서로 다른 UUID 수가 일치하는지 검사합니다.
2. 점주 인증 버전 열이 없는 DB에는 [V015](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/resources/db/migration/V015__owner_auth_version.sql)를 적용한 뒤 인증 서버를 모두 교체합니다.
3. 요청을 재개합니다. UUID가 없는 예전 세션은 다시 로그인해야 합니다.

이 절차는 계정 식별 기준을 바꾸는 이관입니다. 아래의 무중단 측정은 **호환되는 버전 사이에서 백엔드를 교체한 시험**에 해당합니다.

### 🛟 실패한 단계마다 되돌리는 순서가 다릅니다

**롤백**은 문제가 생긴 릴리스를 이전 버전으로 복원하는 작업입니다. 가장 먼저 확인할 것은 지금 사용자의 요청을 처리할 수 있는 서버입니다.

| 관찰한 상황 | 이어지는 처리와 이유 |
|---|---|
| B가 새 이미지로 켜졌지만 ALB 상태 검사를 통과하지 못함 | 정상인 A로 요청을 유지합니다. B를 다시 제외하고 기존 이미지로 복원한 뒤 정상 복귀를 검사합니다. A 교체는 시작하지 않습니다. |
| A는 교체 전에 실패했거나 기존 버전 복구를 확인함 | 먼저 A를 등록해 `healthy`가 되는지 확인합니다. 그래야 B까지 이전 버전으로 돌리는 동안 요청을 받을 곳이 남습니다. |
| A에 전달한 원격 명령의 실행 결과를 알 수 없음 | B가 계속 요청을 받게 두고 자동 교체를 멈춥니다. 명령이 실행됐지만 결과만 전달되지 않았을 수 있어 실행 이력과 실제 상태를 대조합니다. |
| A의 ALB 복귀가 제한 시간을 넘김 | B가 정상일 때만 A를 분리하고 수동 복구로 넘깁니다. 두 대상이 모두 비정상이면 추가로 대상을 제외하지 않습니다. |

전체 분기는 [중단과 복구 기준](deployment/issue-86-alb-rolling-deployment.md#alb-recovery)에 있습니다. 복구가 끝났다는 사실과 새 버전을 배포했다는 사실은 따로 기록합니다.

### 📈 실제 배포에서 683건과 844건을 어떻게 셌을까요?

AWS 순차 배포 시험에서는 [측정 프로그램](https://github.com/heebaek200/stockflow/blob/main/deploy/demo/monitor_rollout.py)으로 점주 로그인과 계정 조회 후 같은 점포를 계속 조회했습니다. 한 번의 반복에서 로그인 화면과 인증된 대시보드 API를 차례로 요청하고, 다음 반복 전에 2초를 쉬었습니다. 약 10분마다 세션을 갱신했습니다. 실패한 요청을 재시도하거나 다시 로그인해 실패를 감추지 않았습니다.

| 시험 | 화면 200 | 대시보드 200 | 로그인·계정 조회·갱신 | 전체 성공 |
|---|---:|---:|---:|---:|
| [정상 순차 배포](deployment/issue-86-alb-rolling-deployment.md#14-정상-순차-배포) | 340 | 340 | 1 + 1 + 1 | **683 / 683** |
| [B의 상태 검사 실패와 복구](deployment/issue-86-alb-rolling-deployment.md#15-b의-alb-상태-검사-실패와-복구) | 420 | 420 | 1 + 1 + 2 | **844 / 844** |

- 첫 시험에서는 B가 15시 26분 8초에 정상 복귀하고 4초 뒤 A의 등록 해제를 시작했습니다. 화면과 대시보드는 각각 배포 전 69건, 배포 중 256건, 배포 후 15건을 확인했습니다.
- 두 번째 시험에서는 B의 로컬 기동에 성공해도 ALB에서 상태 검사를 통과할 수 없는 상황을 만들었습니다. B를 이전 이미지로 복구했고 A의 교체 단계는 건너뛰었습니다. **배포 작업은 실패로 끝났고, 사용자 요청은 관찰한 범위에서 모두 성공했습니다.**

두 시험에서 연결 실패, 시간 초과, 5xx는 각각 0건이었습니다. 이 횟수는 특정 요청을 반복한 표본입니다. [인프라 QA의 04c·04d·05a](qa/infrastructure.md)에서는 인스턴스 전체 중단, 신·구 버전 사이의 호환성 검증과 부하 시험을 보류했습니다. 정상 배포와 장애 복구 수치로 동시 사용자 수나 모든 쓰기 요청의 무중단까지 추정할 수는 없습니다.

**확인 질문 · A가 ALB에서 빠져 있을 때 공개 대시보드가 열리면 A 교체가 끝난 걸까요?** 그 요청은 B가 처리할 수 있습니다. A의 새 백엔드는 A 자체의 준비 상태 검사와 ALB 재등록 결과로 확인합니다.

[↑ 목차](#contents) · [다음 장 ― 15 CI/CD →](#pipeline)

<a id="pipeline"></a>

## 🛠️ 15. CI/CD와 운영 점검

**PR의 모든 검사가 초록색인데 시연 화면에 내 수정이 보이지 않습니다.** StockFlow에서는 변경을 합칠 때 검사하는 절차와 시연 서버에 버전을 올리는 절차를 구분합니다. 지속적 통합(CI)은 변경 사항을 반복해서 빌드하고 테스트하는 과정입니다. 팀은 이 검사를 통과한 커밋을 사람이 선택하면 배포를 자동으로 진행하는 지속적 전달(CD) 방식을 사용합니다.

```mermaid
flowchart TD
    PR["PR · main 반영"] --> CI["Foundation CI"]
    CI --> BE["서버 빌드 · 통합 테스트 · 시연 데이터 검증"]
    CI --> FE["화면 테스트 · 빌드"]
    BE --> OK["main의 해당 커밋 검증 성공"]
    FE --> OK
    OK -->|"담당자가 커밋 지정"| DEP["Demo deployment"]
    DEP --> Pack["실행 JAR과 화면 파일 준비"]
    DEP --> Pre["AWS 접근 · 두 서버의 복구 기준 확인"]
    Pack --> ECR["ECR에 이미지 등록"]
    Pre --> ECR
    ECR --> Roll["B 교체와 복귀 → A 교체와 복귀"]
    Roll --> Public["외부 HTTPS 최종 점검"]
```

### 🧪 CI가 개발 PC와 별도의 데이터베이스를 쓰는 이유

[Foundation CI](https://github.com/heebaek200/stockflow/blob/main/.github/workflows/foundation-ci.yml)는 PR 이벤트와 `main`에 대한 푸시에서 실행됩니다. GitHub Actions가 작업을 수행하는 컴퓨터를 **러너**라고 합니다. 각 작업은 코드와 의존성을 준비한 뒤 아래 검사를 수행합니다.

| 작업 | 실제로 확인하는 내용 |
|---|---|
| 백엔드 | Java 21, MySQL 8.4, Redis 7.4 환경에서 `./gradlew clean build --no-daemon`으로 빌드와 테스트를 실행합니다. |
| 스키마 검증 | 별도 MySQL 컨테이너를 띄우고 비어 있는 호스트 포트를 배정합니다. 테이블과 제약을 조작하는 실험이 일반 통합 테스트의 DB 상태를 바꾸지 않게 합니다. |
| 시연 데이터 | [검증 스크립트](https://github.com/heebaek200/stockflow/blob/main/scripts/demo-data/verify.ps1)로 격리된 MySQL·Redis에서 시연 데이터 구성을 확인합니다. |
| 프런트엔드 | `npm ci`로 잠금 파일에 맞춰 의존성을 설치하고 `npm test`와 `npm run build`로 화면 동작과 배포용 파일 생성을 검사합니다. |

**혼자 돌리면 통과하던 테스트가 전체 빌드에서는 왜 실패할까요?** DB 연결을 매번 새로 열지 않도록 여러 연결을 만들어 빌려주는 기능을 커넥션 풀이라고 합니다. 테스트마다 Spring 구성이 달라지면 한 작업에서도 여러 풀이 만들어질 수 있습니다.

[팀의 CI 조사 기록](technical-validation/backend-ci-db-connection-pool.md)에는 Hikari 연결 풀 18개가 관찰됐습니다. 당시 테스트 MySQL의 최대 연결은 151개였습니다. 그래서 백엔드 CI 작업의 환경변수 두 곳을 조정했습니다.

```yaml
SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE: "5"
SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE: "1"
```

18개 풀이 각각 5개까지 연결하면 합계 상한은 90개입니다. 유휴 연결은 풀마다 1개를 유지하도록 요청합니다. 다른 DB 클라이언트의 연결도 별도로 고려해야 합니다. 풀을 줄이면 동시 요청이 연결을 기다릴 수 있으므로 CI에만 설정을 적용하고 전체 빌드를 다시 확인했습니다. 위 숫자는 시연 서버의 연결 수나 적정 사용자 수를 의미하지 않습니다.

### 📬 커밋에서 시연 서버까지 전달되는 세 가지 식별자

[Demo deployment](https://github.com/heebaek200/stockflow/blob/main/.github/workflows/demo-deploy.yml)는 담당자가 실행합니다. 먼저 입력받은 40자리 커밋 식별자와 일치하는 `main` 푸시의 CI 성공 기록을 찾습니다. 같은 배포 그룹이 이미 실행 중이면 새 요청으로 진행 중인 배포를 취소하지 않도록 설정했습니다.

| 확인하려는 것 | 기록하는 값 | 활용 |
|---|---|---|
| 어떤 소스를 사용했나? | Git 커밋 SHA | 선택한 커밋을 내려받아 JAR과 프런트엔드를 다시 빌드하고 `commit.txt`에 남깁니다. |
| 빌드 결과가 작업 사이에서 그대로 전달됐나? | 파일별 체크섬 | JAR, `frontend.tar.gz`, `commit.txt`의 체크섬을 `SHA256SUMS`에 적고 이미지 생성 전 다시 검사합니다. |
| 서버가 어떤 이미지를 실행하나? | [컨테이너 이미지 다이제스트](https://docs.docker.com/dhi/explore/security-concepts/digests/) | 이미지 내용을 식별하는 값입니다. 배포 전 A·B의 기존 백엔드가 일치하는지 확인하고, 두 곳에 동일한 새 백엔드 이미지를 지정합니다. |

커밋이 같아도 다시 빌드한 이미지의 다이제스트는 달라질 수 있습니다. 실제로 [장애 복구 시험](deployment/issue-86-alb-rolling-deployment.md#15-b의-alb-상태-검사-실패와-복구)에서는 정상 배포와 같은 커밋으로 만든 두 이미지의 값이 달랐습니다. 운영자가 복구할 대상을 확인할 때는 **어떤 코드인가**와 **어떤 실행 파일이 올라갔는가**를 함께 봅니다.

**저장소와 시연 서버의 기능이 다르다면** 먼저 두 실행 기록의 커밋을 비교합니다. [발주 초안 병합 후 CI](https://github.com/heebaek200/stockflow/actions/runs/52234694368)는 `f5b8c1f`의 빌드와 테스트에 성공했습니다. [AWS 시연 배포 작업](https://github.com/heebaek200/stockflow/actions/runs/51555188008/job/159337695046)에 사용한 커밋은 `7942e66`입니다. 발주 초안의 화면 검증과 AWS의 배포 검증은 서로 다른 버전을 대상으로 했습니다.

### 🛰️ AWS와 GitHub Actions가 나눠 맡은 일

- **OIDC** · [GitHub Actions의 실행 신원](https://docs.github.com/en/actions/concepts/security/openid-connect)을 AWS가 확인하고 배포 작업에 쓸 임시 권한을 발급합니다. B가 복귀한 뒤 A를 빼기 전에 권한을 갱신해 이후 교체와 복구에 필요한 시간을 확보합니다.
- **ECR** · 도커 이미지를 보관하는 저장소입니다. 백엔드에는 JAR과 Java 실행 환경을 담습니다. 프런트엔드는 정적 파일 압축본을 이미지에 담아 전달하고, A에서 파일을 꺼내 Nginx가 제공합니다.
- **Systems Manager**(SSM) · [Run Command](https://docs.aws.amazon.com/systems-manager/latest/userguide/run-command.html)로 대상 서버에 명령을 전달합니다. 러너는 명령 ID로 실행 상태와 종료 코드를 조회합니다. 명령을 전달했다는 응답만으로 컨테이너 교체 여부까지 알 수는 없습니다.
- **ALB** · 배포 대상이 복귀했다는 외부 경로의 증거를 제공합니다. 로컬 준비 검사, 대상 그룹 상태, 공개 HTTPS 점검을 차례로 확인합니다.

### 🔦 장애 위치를 좁히는 네 가지 관찰

| 보이는 현상 | 먼저 나눠 볼 범위 | 근거를 찾을 곳 |
|---|---|---|
| 로그인 페이지는 열리지만 화면이 비어 있음 | HTML과 HTML이 가리키는 JS·CSS의 상태, 본문, 콘텐츠 유형 | [HTTPS 검사 코드](https://github.com/heebaek200/stockflow/blob/main/deploy/demo/verify-demo-https.sh)는 파일 주소가 HTML을 돌려주는 경우도 실패로 봅니다. |
| 미인증 계정 조회는 401인데 새 서버가 복귀하지 못함 | 해당 서버의 준비 상태가 503인지, ALB가 백엔드까지 도달하는지 | [백엔드 검사](https://github.com/heebaek200/stockflow/blob/main/deploy/demo/verify-backend.sh)와 대상 그룹 검사 결과를 분리해 봅니다. |
| 작업이 중단됐고 실행 이미지가 불명확함 | Actions에서 실패한 단계와 SSM 명령의 최종 상태, A·B의 실행 버전 | [수동 복구 판단 기준](deployment/issue-84-aws-demo-cicd.md#manual-recovery)을 통해 복구가 필요한 대상을 확인합니다. |
| 서버에서 성공했지만 마지막 공개 HTTPS 검사가 실패함 | 외부 러너의 접속과 서버 내부의 결과 | 외부 검사가 세 번 실패하면 작업을 실패로 기록합니다. 이미 적용한 버전은 남아 있을 수 있습니다. |

### 🧑‍🔬 AWS를 변경하지 않고 배포 순서 검증하기

저장소 루트에서 Python 3로 [모의 배포 테스트](https://github.com/heebaek200/stockflow/blob/main/deploy/demo/test_rollout.py)를 실행할 수 있습니다. Windows에서는 Python 3 실행 명령에 맞춰 `python3`를 `python` 또는 `py -3`로 바꾸세요.

```sh
python3 -B -m unittest discover -s deploy/demo -p test_rollout.py
```

테스트는 실제 AWS 호출과 대기 시간을 가짜 대상 목록과 시계로 바꿉니다. `test_failed_first_health_check_restores_b_and_never_drains_a`를 열고 예상 이벤트 배열을 살펴보세요. B 제외 → 적용 → 복귀 시도 → B 재제외 → 복구 → B 복귀가 기록됩니다. A를 제외하는 단계는 없습니다. 이 검사는 배포 제어 코드의 판단을 확인하며 실제 통신 결과는 [HTTPS 연속 측정 기록](deployment/issue-86-alb-rolling-deployment.md#13-배포-전중후-https-연속-측정)에서 대조할 수 있습니다.

**확인 질문 · 왜 배포를 다시 누르기 전에 두 서버의 버전을 확인할까요?** 이전 배포가 중간에 멈춰 A와 B가 다른 버전에 머물 수 있기 때문입니다. 두 서버가 서로 다른 이미지를 실행하고 있으면 배포 절차가 공통 복구 기준을 확정할 수 없어 사전 검사에서 멈춥니다.

[↑ 목차](#contents) · [다음 장 ― 16 실습과 예상 질문 →](#lab)

<a id="lab"></a>

## 🧪 16. 직접 해 보는 실습과 예상 질문

시작 환경에 맞춰 하나를 고르세요. [로컬 실행 방법](https://github.com/heebaek200/stockflow/blob/main/README.md#로컬-실행-방법)에 필수 프로그램과 초기 설정이 있습니다. 아래 명령은 저장소 루트 기준입니다. **화면 테스트는 모의 응답을 사용하고, 계산 테스트는 실제 결제사나 AI에 연결하지 않습니다.** DB를 쓰는 실습은 개인용 테스트 환경에서만 진행하세요.

### 🖥️ 실습 1 · 응답이 사라진 뒤 같은 요청인지 확인하기

`frontend`의 의존성이 준비됐다면 다음 네 파일을 지정해 실행할 수 있습니다.

```sh
npm test --prefix frontend -- test/receiptApi.test.js test/receiptCreateScreen.test.js test/inventoryStocktakeScreen.test.js test/pagination.test.js
```

| 테스트를 열고 찾을 장면 | 예상 결과 | 이 검사로 알 수 없는 것 |
|---|---|---|
| [실입고 API](https://github.com/heebaek200/stockflow/blob/main/frontend/test/receiptApi.test.js)의 요청 구성 | 품목 순서와 정수를 보존하고 요청 키를 헤더로 전송 | DB가 중복을 막았는지 |
| [실입고 화면](https://github.com/heebaek200/stockflow/blob/main/frontend/test/receiptCreateScreen.test.js)의 응답 유실과 재확인 | 입력값과 기존 요청 키를 다시 사용 | 실제 네트워크가 끊긴 시각에 서버가 커밋했는지 |
| [실사 화면](https://github.com/heebaek200/stockflow/blob/main/frontend/test/inventoryStocktakeScreen.test.js)의 변경 충돌 | 최신 변동 확인 전까지 기존 수량을 임의로 덮어쓰지 않음 | 두 DB 트랜잭션의 잠금 순서 |
| [페이지 이동](https://github.com/heebaek200/stockflow/blob/main/frontend/test/pagination.test.js)의 첫 페이지와 마지막 페이지 | 이동 가능한 범위를 벗어나지 않음 | 목록 조회 SQL의 응답 시간 |

**테스트 도중 3D 모듈을 불러오지 못했다면** · Node에서 화면을 실행하면 브라우저용 HTTPS 모듈을 직접 불러오지 못해 `ERR_UNSUPPORTED_ESM_URL_SCHEME`과 함께 점포 선택 카드가 유지될 수 있습니다. 이때 테스트가 통과해도 WebGL 렌더링을 확인한 것은 아닙니다. 키보드 선택과 WebGL 실패 시의 동작은 [브라우저 검증 기록](technical-validation/threejs-store-selection.md#접근성과-대체-동작)에서 확인하세요.

**브라우저에서 이어 보기** · 개인 테스트 점포에서 실입고 한 건을 저장하고 개발자 도구의 네트워크 탭을 여세요. `receipts` 요청 중 문서 조회와 저장을 메서드로 구분합니다. 저장 요청의 점포, 품목, 수량을 응답의 `data.id`, `data.stocks`와 대조합니다. 별도 배송은 새 등록이고, 결과가 불확실한 저장만 기존 요청을 다시 확인합니다. 증빙에는 인증 헤더와 쿠키, 개인정보를 포함하지 마세요.

같은 조건에서 **별도 요청을 다시 보내면 위험한 화면**도 비교해 보세요. 아래 테스트는 모의 응답을 사용합니다.

```sh
npm test --prefix frontend -- test/storeScreens.test.js test/ownerAccount.test.js test/headerNotifications.test.js
```

- 점포 등록에서 ID를 받지 못했다면 입력과 목록 확인 경로가 남아 있는지 봅니다.
- 점주 비밀번호 변경에서 응답을 잃었다면 인증을 재확인해도 변경 요청 횟수는 늘지 않아야 합니다.
- 다른 점포 알림을 누를 때 대상 접근 검사, 읽음 요청, 점포 전환의 순서를 확인합니다.

### 🧮 실습 2 · 추천 수량과 AI 설명을 따로 시험하기

Windows PowerShell에서 실행합니다. macOS와 Linux에서는 앞의 `.\gradlew.bat`을 `./gradlew`로 바꿉니다.

```powershell
.\gradlew.bat test --tests "*RecommendationOrderFormulaTest" --tests "*RecommendationForecastSelectorTest" --tests "*RecommendationAiValidatorTest" --tests "*RecommendationAiGuardTest"
```

- [주문량 계산](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationOrderFormulaTest.java)에서 최소 주문량과 발주 단위의 역할을 구분합니다. 추가 필요량이 0인 경우와 1인 경우에 결과가 왜 달라지는지 예측해 봅니다.
- [수요 근거 선택](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationForecastSelectorTest.java)에서 매장 이력이 충분한 경우, 상권 자료를 사용하는 경우, 둘 다 없는 경우를 찾습니다.
- [응답 검증](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationAiValidatorTest.java)과 [호출 제한](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationAiGuardTest.java)은 각각 이미 받은 답을 써도 되는지와 지금 새 요청을 보내도 되는지를 검사합니다.

계산식 테스트가 통과해도 외부 모델이 정해진 시간 안에 응답한다는 뜻은 아닙니다. 실제 연동은 [AI 시연 검증](deployment/issue-115-demo-ai-explanation.md)의 호출 결과와 대체 동작을 따로 확인합니다.

### 🗃️ 실습 3 · 재고가 맞아도 이력이 틀릴 수 있을까요?

MySQL 테스트 DB에서 아래 **조회 전용** 예시의 점포와 품목 번호를 본인의 값으로 바꿉니다. 3번 점포에 7번 품목이 없으면 결과도 없습니다. 수량뿐 아니라 **버전마다 이전 수량과 증감량을 더한 값이 결과 수량과 같은지** 확인합니다.

```sql
SELECT b.quantity AS current_quantity
     , b.version AS current_version
     , m.balance_version
     , m.movement_type
     , m.quantity_before
     , m.quantity_delta
     , m.quantity_after
  FROM stock_balance b
  JOIN stock_movement m ON m.stock_balance_id = b.id
 WHERE b.store_id = 3
   AND b.item_id = 7
 ORDER BY m.balance_version DESC
 LIMIT 10
```

왼쪽 두 열은 조회 시점의 현재고와 버전이므로 여러 줄에서 반복됩니다. 나머지는 각 변동이 발생한 순간의 값입니다. 최근 두 변동이 입고 12개, 판매 3개라면 최신 행은 `20 − 3 = 17`, 그다음 행은 `8 + 12 = 20`이어야 합니다. 과거 입고를 정정한 이력까지 찾으려면 [변동 테이블](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/schema.sql)의 `revises_movement_id`를 원본 행의 `id`와 연결합니다.

[재고 통합 테스트](https://github.com/heebaek200/stockflow/blob/main/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java)의 다음 메서드는 실제 DB가 필요한 조건을 각각 다르게 만듭니다. 테스트 환경이 테이블을 새로 만들 수 있으므로 [격리 DB 준비 조건](qa/backend-integration-tests.md)을 먼저 확인하세요.

| 메서드 | 실험에서 통제한 조건 | 확인할 결과 |
|---|---|---|
| `concurrentReceiptRetriesWaitForFirstCommitAndReuseItsResult` | 첫 번째 요청의 커밋을 잠시 보류하고 같은 키로 재시도 | 뒤 요청이 먼저 완료되지 않고 같은 입고 번호를 돌려받음 |
| `separateReceiptKeysPreserveIdenticalRealReceipts` | 시각과 수량이 같은 두 입고에 다른 키 부여 | 실제 배송 두 건 모두 유지 |
| `rollsBackEarlierReceiptLineWhenSecondStockUpdateOverflows` | 두 번째 품목의 재고 갱신에서 범위 초과 | 먼저 처리한 품목의 변경까지 취소 |
| `acceptsOnlyOneConcurrentStocktakeForTheSameVersion` | 두 실사가 같은 버전으로 저장을 시도 | 한 건만 확정되고 나머지는 재확인 필요 |
| `scopesDeductionKeysByApi` | 같은 키를 판매와 출고에 사용 | API 종류별로 별도 기록 |
| `concurrentKeyedDeductionReturnsOneMovement` | 같은 키로 동시에 차감 요청 | 변동 한 건과 동일한 응답 |
| `retriesKeyedDeductionAfterRollbackAndChecksCurrentAccess` | 롤백 뒤 재시도하고 이후 권한 변경 | 실패한 시도는 재처리할 수 있고 권한이 없으면 기존 응답도 거절 |

### 🔍 실습 4 · 실패 지점을 설명하는 연습

<details>
<summary><strong>① A에서 로그인하고 B에 저장했더니 403이 돌아왔습니다. 로그인부터 다시 해야 할까요?</strong></summary>

로그인이 확인돼도 해당 점포에서 요청한 일을 할 수 없을 수 있습니다. 응답 코드와 점포 배정, 작업별 권한, 이용권 상태를 봅니다. 서버가 바뀐 사실만으로 세션이 사라졌다고 판단하면 권한 회수 문제를 놓칩니다. [점포별 인가](#security) · [두 서버의 권한 회수 시험](#balancing)

</details>

<details>
<summary><strong>② 서버 A가 입고를 확정하고 응답만 사라졌습니다. 배포 후 B가 어떻게 입고 번호를 알까요?</strong></summary>

브라우저가 보관한 요청 번호와 본문을 다시 보냅니다. B는 로그인과 점포 권한을 검사한 뒤 같은 MySQL에 남은 요청 기록에서 최초 결과를 읽습니다. Redis는 로그인 확인을 맡고 입고 번호는 MySQL이 보관합니다. [입고 재확인 순서](#consistency)

</details>

<details>
<summary><strong>③ 배포 중 1분 동안 화면이 계속 열렸습니다. 무중단 배포를 검증한 걸까요?</strong></summary>

정적 화면의 성공만으로는 백엔드가 요청을 처리했는지 알 수 없습니다. 인증이 필요한 요청의 상태와 내용, 세션 갱신, 두 백엔드의 복귀 시각, 실패 때의 복구 버전을 함께 봅니다. [모의 배포 테스트](#pipeline)는 의도한 순서를, [시연 HTTPS 측정](#rollout)은 당시의 외부 관측 결과를 보여 줍니다.

</details>

<details>
<summary><strong>④ ‘결제 결과 미확정’과 ‘AI 설명 없음’이 같은 장애처럼 보여도 대응이 다른 이유는 무엇일까요?</strong></summary>

결제사는 이미 승인했을 수 있습니다. 기존 거래를 조회해 사실을 확인해야 새 결제와 중복될 위험을 줄일 수 있습니다. 추천은 수량을 먼저 저장하므로 설명이 없어도 계산 근거를 보여 줄 수 있습니다. 두 기능 모두 외부 호출 직전 무엇이 확정됐는지부터 살펴보세요. [결제 복구](#payment) · [추천 설명](#ai)

</details>

### 📚 코드와 검증 근거 더 찾아보기

| 확인할 질문 | 먼저 펼칠 자료 | 실제 결과를 확인할 곳 |
|---|---|---|
| 어떤 사용자가 무엇을 할 수 있나요? | [요구사항](requirements.md) · [업무 규칙](business-rules.md) | [계정](qa/account.md) · [점포](qa/store.md) |
| 화면과 서버가 약속한 값은 무엇인가요? | [화면 설계](screen-design.md) · [REST API](api-design.md) | [품목과 재고](qa/inventory.md) · [발주](qa/purchase.md) |
| 왜 이렇게 처리했나요? | [설계 결정 기록](decision-log.md) · [클래스 관계](class-diagram.md) | [알림](qa/notification.md) · [결제](qa/billing.md) · [발주 추천](qa/recommendation.md) |
| 배포·장애 대응은 어디까지 확인했나요? | [시연 운영 매뉴얼](deployment/aws-demo-operations.md) | [실행 환경과 다중 서버](qa/infrastructure.md) · [순차 배포 결과](deployment/issue-86-alb-rolling-deployment.md) |

[↑ 목차](#contents) · [전체 문서](index.md) · [StockFlow README](https://github.com/heebaek200/stockflow/blob/main/README.md)
