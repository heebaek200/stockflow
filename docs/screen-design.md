# 화면 설계서

## 공통 레이아웃

| 영역 | 화면 계약 |
|---|---|
| 렌더링 | React·Vite Full CSR 및 Tailwind CSS. 화면과 `/api`는 같은 출처에서 제공한다. 브라우저 새로고침은 SPA로 연결한다. |
| 내비게이션 | 데스크톱 좌측, 모바일 헤더. 헤더에는 현재 점포와 계정 메뉴를 배치한다. 점주는 점포 전환 및 종 아이콘으로 이동한다. ‘점주 게시판’은 점포 선택 전에도 점주의 계정 메뉴에 표시한다. 점원은 소속 점포 내 허용 메뉴를 사용한다. |
| 입력 우선 화면 | 점원의 재고 입력은 모바일, 점주의 대시보드·설정은 데스크톱을 우선한다. 저장 실패 시 입력값을 유지하고 필드 또는 폼 영역에 오류를 표시한다. |

## 로그인과 첫 화면

```mermaid
flowchart TD
    Login["공통 로그인"] --> Owner{"점주 로그인"}
    Login --> Staff{"점원 로그인"}
    Owner -->|첫 설정 미완료| Setup["첫 설정"]
    Owner -->|설정 완료 · 단일 점포| Dashboard["대시보드"]
    Owner -->|설정 완료 · 복수 점포| Stores["점포 선택"]
    Staff -->|이용권 만료| Expired["접근 차단 안내"]
    Staff -->|대시보드 권한 있음| Dashboard
    Staff -->|대시보드 권한 없음| Work["점원 업무"]
```

점포 선택과 점원 업무는 같은 Three.js 표시 컴포넌트를 사용한다. 3D 사용이 어려운 때는 일반 카드와 버튼을 제공한다. 단일 점포 점주는 메뉴에서 점포 선택·추가 화면을 열 수 있다. 첫 결제 전에는 설정과 결제 진입점을 표시한다.

## 화면과 와이어프레임

| 화면 | 경로 | 기능 | 접근 | 주요 동작과 상태 | 와이어프레임 |
|---|---|---|---|---|---|
| 로그인 | `/login` | ACC-001 · ACC-002 | 공개 | 점주·점원 탭, 점주 소셜 인증, 진행·취소·실패·만료, 추가 이메일 확인, 로그인 상태 복구 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/login.html) |
| 점주 가입 | `/signup` | ACC-001 | 공개 | 직접 가입 및 Google·네이버 인증 시작 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/signup.html) |
| 첫 설정 | `/onboarding` | STR-004 | 점주 | 점포·품목·초기 재고·추천·알림 단계 진행 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/onboarding.html) |
| 점포 선택·등록 | `/stores` | STR-001 | 점주 | 현재 점포 선택, 점포 추가, 3D 실패 시 카드로 선택 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/stores.html) |
| 점포 대시보드 | `/stores/:storeId/dashboard` | ANA-001 · ANA-002 · REC-001 | 점주·대시보드 권한 점원 | 최근 6개월 매출·판매량, 품목 회전율. 점주만 일별 소비 입력 마감·해제 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/dashboard.html) |
| 점원 업무 | `/stores/:storeId/work` | STR-002 · INV-001~004 | 소속 점원 | 지정된 점포의 입력 화면, 3D 실패 시 버튼 사용 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/work.html) |
| 점원 관리 | `/staff` | ACC-002 · STR-002 | 점주 | 생성·배정 회수·복원·권한 변경·계정 삭제·비밀번호 재설정 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/staff.html) |
| 점원 비밀번호 변경 | `/account/password` | ACC-002 | 점원 본인 | 현재 비밀번호 확인, 변경 후 재로그인 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/staff-password.html) |
| 점주 게시판 | `/owner-posts` | BRD-001 | 전체 점주 | 제목·작성자 중 선택 검색, 말머리·제목·작성자·작성 시각, 글쓰기 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/owner-board.html) |
| 글 상세 | `/owner-posts/:postId` | BRD-001 | 전체 점주 | 글 요약과 본문, 댓글 목록·입력·수정, 목록 복귀 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/owner-board-detail.html) |
| 글 작성·수정 | `/owner-posts/new` · `/owner-posts/:postId/edit` | BRD-001 | 작성은 전체 점주, 수정은 작성자 | 말머리 선택, 제목·본문 입력. 수정 시 기존 값을 채운다. 저장하면 상세로 이동한다. | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/owner-board-form.html) |
| 품목·현재고 | `/stores/:storeId/items` | INV-001 · NTF-001 | 점주·소속 점원 조회 | 품목과 현재고 조회, 점주만 품목 관리·초기 재고·임계값 입력 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/items.html) |
| 실입고 | `/stores/:storeId/receipts` | INV-002 | 점주·소속 점원 | 여러 품목 입고·이력, 권한별 정정·취소 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/receipts.html) |
| 판매 | `/stores/:storeId/sales` | INV-003 | 점주·소속 점원 입력 | 판매 입력, 점주의 판매 이력·정정·취소 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/sales.html) |
| 출고 | `/stores/:storeId/issues` | INV-003 | 점주·소속 점원 | 현재고, 수량, 폐기·분실 체크 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/issues.html) |
| 실사 | `/stores/:storeId/stocktakes` | INV-004 | 점주·소속 점원 입력 | 현재고·실물 수량, 충돌 시 변동 확인 후 재저장 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/stocktakes.html) |
| 거래처 | `/suppliers` | PUR-001 | 점주 | 거래처 등록·수정·삭제 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/suppliers.html) |
| 발주 | `/stores/:storeId/orders` | PUR-001 | 점주 | 거래처와 품목별 발주 기록 등록·수정·삭제 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/orders.html) |
| 발주 추천 | `/stores/:storeId/recommendations` | REC-001 | 점주 | 요청 조건, 월별 지표, 권장 수량·출처·경고·설명 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/recommendations.html) |
| 추천 이력 | `/stores/:storeId/recommendations/history` | REC-001 | 점주 | 과거 품목·기간 검색, 상세 계산 근거 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/recommendation-history.html) |
| 점포 설정 | `/stores/:storeId/settings` | STR-003 · REC-001 · ANA-001 · NTF-001 | 점주 | 점포 정보·시즌·추천·회전율·재고 알림 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/settings.html) |
| 이용권 결제·환불 | `/billing` | BIL-001 · BIL-002 | 점주 | 카카오페이·토스페이를 선택해 PortOne SDK 결제창을 호출한다. 결제·환불 상태와 이용권 정보를 표시한다. | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/billing.html) |
| 헤더 알림 | `헤더 패널` | NTF-001 · NTF-002 | 점주 | 미열람 수, 개별·전체 읽음 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/notifications.html) |
| 접근 안내 | `공통 오류 화면` | ACC-001 · STR-002 · BIL-001 | 상태별 | 인증 만료·권한 오류·이용권 만료·404 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/errors.html) |

## 입력과 목록

| 대상 | 표시·제어 |
|---|---|
| 점주 직접 가입 | 이메일 확인 후 가입 정보를 제출한다. 이메일 수정 시 다시 확인한다. |
| 점주 소셜 인증 | 인증 진행 중 다른 탭에는 진행 상태를 표시한다. 화면 기한은 API 설계서의 쿠키 유효 기간을 기준으로 하며 새로고침으로 연장하지 않는다. 취소·실패 후 유효한 로그인이 없으면 점주 탭으로 돌아간다. 중단·만료 시 복구 또는 재시작을 제공한다. |
| 점주 소셜 추가 가입 | 인증 시작 탭에서 기존 이메일 확인 UI를 재사용하며 이름·비밀번호는 요구하지 않는다. 이메일 수정 또는 새로고침 시 다시 확인한다. |
| 실입고·판매·출고·실사 | 품목을 선택하면 현재고를 보여 준다. 실입고는 여러 품목을 한 건으로 받는다. 판매 기본 단가가 있으면 예상 금액을 제시한다. 선택 입력인 금액을 비운 채 저장하면 0원을 표시한다. |
| 실사 충돌 | 이전 입력을 유지한다. 최근 재고와 변동 결과를 다시 조회해 표시하고 사용자가 재확인하면 최신 버전으로 저장한다. |
| 목록 | [공통 페이지 조회](api-design.md#공통-페이지-조회)와 각 API의 검색 조건을 사용한다. 페이지 전환 시 필터를 유지하고 필터 변경 시 첫 페이지로 이동한다. 결과가 없으면 빈 상태를 표시한다. |
| 게시판 공개 안내 | 글·댓글 입력란 위에 [현재 계정](api-design.md#get-api-auth-me)의 `displayName`과 모든 점주에게 공개된다는 안내를 표시한다. 이름과 글·댓글은 HTML을 해석하지 않고 줄바꿈을 유지한다. |
| 게시판 변경 | [게시판 API](api-design.md#owner-board)의 `mine`이 참인 항목에만 수정·삭제를 표시한다. 글 삭제 확인 시 댓글도 함께 사라짐을 알린다. 점원의 게시판 접근과 타인 글 수정 주소로의 직접 접근은 권한 오류로 안내한다. |
| 게시판 목록 복귀 | 상세·작성·수정에서 돌아오거나 글을 삭제하면 기존 검색 조건과 페이지로 목록을 조회한다. |
| 댓글 페이지 | 등록 후 목록을 다시 조회해 마지막 페이지로 이동한다. 수정·삭제 후에는 현재 페이지를 갱신한다. |
| 글·댓글 페이지 보정 | 삭제로 현재 페이지가 비면 마지막 페이지로 이동한다. 마지막 페이지는 최신 목록 응답 기준 `max(0, ceil(totalElements / size) - 1)`이다. |
| 발주 | 목록·상세에는 품목별 수량과 저장 단위를 표시한다. 수정 폼은 기존 행에 저장 단위, 새 행에 선택 품목의 기준 단위를 표시한다. 저장 단위가 없으면 `단위 확인 불가`를 표시하고 수량 입력을 막는다. |
| 추천 | 월별 매출과 판매량은 서로 다른 단위로 표시한다. 월별 실제 발주와 다음 달 권장 발주를 분리하고, 발주가 없는 월은 0, 추천 산출 불가는 `—`와 사유를 표시한다. 현재 월에는 집계 중을 표시한다. 이력에는 당시 계산 근거를 보여 준다. |
| 알림 | 종 아이콘은 전체 미열람 수를 표시한다. 개별 또는 전체 읽음을 제공한다. 개별 알림에서는 권한이 있는 관련 화면으로 이동한다. |
| 초기 재고 | 신규 품목을 생성하지 않고 기존 활성 품목 중 재고 버전이 0인 품목을 검색·선택한다. 기준 단위를 표시하며 수량 입력 및 중복 선택을 검증한다. 최초 저장 성공 시 체크리스트 상태를 갱신하되 다음 단계로 자동 이동하지 않는다. |
| 결제사 반환 | 데스크톱은 SDK 성공·취소·오류 응답에 맞춰 기존 확인 API를 호출하고 서버 상태를 표시한다. 응답이 누락되면 재접속 시 결제 목록이나 상세에서 기존 건을 다시 확인한다. `PENDING`은 처리 중으로 표시하고, 결제 준비 API가 기존 결제의 `checkout`을 반환한 경우에만 같은 결제창을 다시 연다. `/billing/return/:provider/:paymentId/:outcome`은 모바일 리다이렉트 후보 경로로 유지하며 `outcome`은 `result`를 사용한다. 모바일 반환 규격은 후속 검증 대상으로 둔다. |
| 오류 | 토큰 갱신이 실패하면 로그인으로 돌아간다. 권한 거절, 이용권 만료, 화면을 찾을 수 없는 경우를 구분해 안내한다. |
