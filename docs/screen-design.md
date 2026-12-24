# 화면 설계서

## 공통 레이아웃

| 영역 | 화면 계약 |
|---|---|
| 렌더링 | React·Vite Full CSR 및 Tailwind CSS. 화면과 `/api`는 같은 출처에서 제공한다. 브라우저 새로고침은 SPA로 연결한다. |
| 내비게이션 | 데스크톱 좌측, 모바일 헤더. 헤더에는 현재 점포와 계정 메뉴를 배치한다. 점주는 점포 전환 및 종 아이콘으로 이동한다. ‘점주 게시판’은 점포 선택 전에도 점주의 계정 메뉴에 표시한다. 점원은 소속 점포 내 허용 메뉴를 사용한다. |
| 점포 전환 | 점주가 점포별 주소에 접근할 때 선택 점포가 없거나 주소와 다르면 `/stores`로 이동한다. 다른 탭에서 점포를 바꾸면 이전 점포의 확인창을 닫고 새 요청과 재시도를 막으며 늦은 응답은 무시한다. 열려 있던 인수인계 화면은 내용을 지우고 권한 없음을 안내한다. |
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
| 첫 설정 | `/stores/:storeId/onboarding` | STR-004 | 점주 | 점포·품목·초기 재고·추천·알림 단계별 진행 상태와 바로가기 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/onboarding.html) |
| 점포 선택·등록 | `/stores` · `/stores/new` | STR-001 | 점주 | 3D 또는 카드로 점포 선택, 점포 추가 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/stores.html) |
| 점포 대시보드 | `/stores/:storeId/dashboard` | ANA-001 · ANA-002 · REC-001 | 점주·대시보드 권한 점원 | 최근 6개월 매출·판매량, 품목 회전율. 점주만 일별 소비 입력 마감·해제 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/dashboard.html) |
| 점원 업무 | `/stores/:storeId/work` | STR-002 · INV-001~004 | 소속 점원 | 지정된 점포의 입력 화면, 3D 실패 시 버튼 사용 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/work.html) |
| 점원 관리 | `/staff` | ACC-002 · STR-002 | 점주 | 생성·배정 회수·복원·권한 변경·계정 삭제·비밀번호 재설정 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/staff.html) |
| 내 계정 | `/account` | ACC-001 · ACC-002 | 점주·점원 | 역할·이용권 상태, 점주의 운영 점포 수 또는 점원의 소속 점포, 로그아웃 | — |
| 점원 비밀번호 변경 | `/account/password` | ACC-002 | 점원 본인 | 현재 비밀번호 확인, 변경 후 재로그인 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/staff-password.html) |
| 점주 게시판 | `/owner-posts` | BRD-001 | 전체 점주 | 제목·작성자 중 선택 검색, 말머리·제목·작성자·작성 시각, 글쓰기 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/owner-board.html) |
| 글 상세 | `/owner-posts/:postId` | BRD-001 | 전체 점주 | 글 요약과 본문, 댓글 목록·입력·수정, 목록 복귀 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/owner-board-detail.html) |
| 글 작성·수정 | `/owner-posts/new` · `/owner-posts/:postId/edit` | BRD-001 | 작성은 전체 점주, 수정은 작성자 | 점주 게시판 글 입력 폼 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/owner-board-form.html) |
| 인수인계 게시판 | `/stores/:storeId/handover-posts` | BRD-002 | [점포별 권한](business-rules.md#handover-board) | 점포명, 제목·작성자 중 선택 검색, 말머리·제목·작성자·작성 시각, 글쓰기 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/handover-board.html) |
| 인수인계 상세 | `/stores/:storeId/handover-posts/:postId` | BRD-002 | 같은 점포 이용자 | 글과 댓글 조회·변경, 댓글 입력, 목록 복귀 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/handover-board-detail.html) |
| 인수인계 작성·수정 | `/stores/:storeId/handover-posts/new` · `/stores/:storeId/handover-posts/:postId/edit` | BRD-002 | 같은 점포 이용자, 수정은 작성자 | 대상 점포명과 인수인계 글 입력 폼 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/handover-board-form.html) |
| 품목·재고 | `/stores/:storeId/items` | INV-001 · NTF-001 | 점주·소속 점원 조회 | 품목과 현재고 조회, 점주만 품목 관리·초기 재고·임계값 입력 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/items.html) |
| 실입고 | `/stores/:storeId/receipts` | INV-002 | 점주·소속 점원 | 여러 품목 입고·이력, 권한별 정정·취소 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/receipts.html) |
| 판매 | `/stores/:storeId/sales` | INV-003 | 점주·소속 점원 입력 | 판매 입력, 점주의 판매 이력·정정·취소 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/sales.html) |
| 출고 | `/stores/:storeId/issues` | INV-003 | 점주·소속 점원 입력 | 소비·폐기·분실 출고, 점주는 [선택 품목의 출고 이력](api-design.md#get-api-stores-storeid-items-itemid-stock-movements) 조회 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/issues.html) |
| 실사 | `/stores/:storeId/stocktakes` | INV-004 | 점주·소속 점원 입력 | 현재고·실물 수량, 충돌 시 변동 확인 후 재저장, 점주의 실사 이력 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/stocktakes.html) |
| 거래처 | `/suppliers` | PUR-001 | 점주 | 거래처 등록·수정·삭제 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/suppliers.html) |
| 발주 | `/stores/:storeId/orders` | PUR-001 | 점주 | 거래처와 품목별 발주 기록 등록·수정·삭제 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/orders.html) |
| 발주 추천 | `/stores/:storeId/recommendations` | REC-001 | 점주 | 요청 조건, 월별 지표, 권장 수량·출처·경고·설명 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/recommendations.html) |
| 추천 이력 | `/stores/:storeId/recommendations/history` | REC-001 | 점주 | 품목·기간 검색, 상세 계산 근거. 검색·목록·상세에서 삭제 품목은 이름 옆에 삭제 시각(한국)을 표시한다. | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/recommendation-history.html) |
| 점포 설정 | `/stores/:storeId/settings` | STR-003 · REC-001 · ANA-001 · NTF-001 | 점주 | 점포 정보·시즌·추천·회전율·재고 알림 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/settings.html) |
| 이용권 결제·환불 | `/billing` | BIL-001 · BIL-002 | 점주 | 카카오페이·토스페이를 선택해 PortOne SDK 결제창을 호출한다. 결제·환불 상태와 이용권 정보를 표시한다. | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/billing.html) |
| 헤더 알림 | `헤더 패널` | NTF-001 · NTF-002 | 점주 | 미열람 수, 개별·전체 읽음 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/notifications.html) |
| 접근 안내 | `공통 오류 화면` | ACC-001 · STR-002 · BIL-001 | 상태별 | 인증 만료·권한 오류·이용권 만료·404 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/errors.html) |

## 메일

가입 인증, 재고 부족·과잉, 이용권 만료 메일에 StockFlow 라이트 테마를 적용한다. [승인된 시안](design/issue-245/mail-light-theme-draft.png)의 네이비 브랜드 헤더, 흰색 카드, 유형별 핵심 정보 패널을 사용한다.

| 메일 | 표시 순서 |
|---|---|
| 가입 인증 | 가입 이메일 인증 제목 → 인증번호와 유효 시간 패널 → 요청하지 않았다면 메일을 무시하라는 안내. 유효 시간은 [가입·인증 API](api-design.md#가입인증)를 따른다. |
| 재고 부족·과잉 | 유형 제목 → 품목명·현재고·해당 기준 수량 패널 → 점포·계정 정보. 패널 아래에 알림 생성 시각을 한국 시간으로 `yyyy-MM-dd HH:mm:ss` 형식으로 표시한다. |
| 이용권 만료 | 만료 예정 제목 → 남은 기간 패널 → 전체 점포 적용 안내 → 계정 정보. |

알림 메일의 필수 정보는 [알림 업무 규칙](business-rules.md#알림)을 따른다.

## 입력과 목록

| 대상 | 표시·제어 |
|---|---|
| 점주 직접 가입 | 이메일 확인 후 가입 정보를 제출한다. 이메일 수정 시 다시 확인한다. |
| 점주 소셜 인증 | 인증 진행 중 다른 탭에는 진행 상태를 표시한다. 화면 기한은 API 설계서의 쿠키 유효 기간을 기준으로 하며 새로고침으로 연장하지 않는다. 취소·실패 후 유효한 로그인이 없으면 점주 탭으로 돌아간다. 중단·만료 시 복구 또는 재시작을 제공한다. |
| 점주 소셜 추가 가입 | 인증 시작 탭에서 기존 이메일 확인 UI를 재사용하며 이름·비밀번호는 요구하지 않는다. 이메일 수정 또는 새로고침 시 다시 확인한다. |
| 점원 관리 | 점포별로 목록을 조회하고 각 점원의 배정과 권한을 변경한다. 계정 관리 창에는 이름과 로그인 ID를 표시하고 비밀번호 재설정과 삭제를 제공한다. |
| 점포 설정 | 기본 정보·재고 알림·품목 추천·시즌·회전율을 각각 저장한다. 첫 설정의 발주 설정은 `#reorder-settings`, 알림 기준 설정은 `#stock-alerts`로 연결한다. 설정 간 바로가기와 화면 모드 전환 시 입력값을 유지한다. |
| 월별 운영 | 매출과 품목별 순판매량을 전년 동월과 비교한다. 미조회 값은 `—`로 표시한다. 종료 월의 순판매량이 양수인 품목 수와 기준 단위별 상위 5개를 표시한다. |
| 대시보드 재고 | 현재 활성 품목 기준으로 집계한다. 재고 부족을 누르면 `?stock=low`로 부족 목록을 연다. 현재고와 회전율은 응답이 도착한 행부터 각각 표시한다. 회전율은 이번 달 1일부터 오늘까지 유형별로 6개씩 표시하고 회전율을 누르면 조회 기간을 변경할 수 있다. |
| 품목 목록 | 점포의 전체 활성 품목을 품목명·유형·재고 상태로 필터링해 10개씩 표시한다. 현재고 조회 실패 건은 정상·부족·과잉 집계에서 제외하고 재조회를 제공한다. |
| 품목 상세 | 대시보드의 판매 순위·회전율 표와 품목 목록에서 활성 품목명을 누르면 같은 상세 창을 연다. 이력은 전체·입고·판매·출고로 구분한다. 출고에는 소비와 폐기·분실을 포함한다. 초기 재고·실사 조정·정정·취소는 전체에서만 표시한다. 모드 전환 시 선택 탭과 입력값을 유지한다. |
| 실사 진입 | 품목 상세에서 실사로 이동하면 `?itemId=`로 지정한 활성 품목을 선택한다. 해당 점포의 활성 품목이 아니면 다시 선택할 때까지 저장을 막는다. |
| 재고 업무 배치 | 점원의 판매·출고·실사는 제목과 입력 카드를 본문 중앙에 배치한다. 점주 화면과 점원의 실입고는 입력과 이력을 나란히 표시한다. 모바일은 입력 아래에 이력을 배치한다. |
| 실입고·판매·출고·실사 | 품목별 현재고를 표시한다. 판매·출고는 차감 후 재고, 실사는 조정 수량을 미리 보여 준다. 신규 기록은 확인창에서 저장하며 취소 시 입력을 유지한다. 실입고는 여러 품목을 한 건으로 받는다. |
| 현재고 0 안내 | 판매·소비 출고·폐기·분실은 현재고 조회 성공 후 수량이 0이면 즉시 저장을 차단한다. “현재고가 없습니다. 재고가 0이므로 판매할 수 없습니다. 입고 기록이 누락됐다면 실입고를 등록하고, 실제 수량과 기록이 다르면 재고 실사를 진행해 주세요.”를 표시한다. 출고 화면에서는 “출고할 수 없습니다”로 표시한다. 현재고 다시 조회를 제공한다. |
| 판매·출고 검사 순서 | 현재고 조회 성공 여부 → 현재고 0 여부 → 현재고 초과 여부 → 이상 수량 판정 → 저장 확인 순서로 처리한다. 조회 중이거나 실패하면 저장을 비활성화하고 재고 없음으로 표시하지 않는다. |
| 실입고 이상 수량 | [이상 수량 기준](business-rules.md#이상-수량-감지-및-저장-전-확인)에 따라 여러 품목을 일괄 비교하고 경고 대상의 품목명·평소 입고량·입력량·배수를 하나의 확인창에 표시한다. |
| 판매 이상 수량 | 기존 저장 확인창에서 경고를 강조한다. 점주에게는 평소 판매량·입력량·배수를 표시한다. 점원에게는 입력량과 “평소보다 많은 판매 수량이 입력되었습니다. 입력한 수량이 맞는지 확인해 주세요.”를 표시한다. |
| 폐기·분실 이상 수량 | 현재고·차감량·예상 잔량·감소율을 표시한다. 50% 이상 100% 미만은 “현재고의 상당량을 폐기·분실 처리합니다.”, 100%는 “현재고가 모두 소진됩니다. 입력한 수량이 맞는지 확인해 주세요.”를 기존 저장 확인창에서 강조한다. |
| 비교 수치 표시 | 중앙값은 소수 첫째 자리까지 표시하고 배수·감소율은 소수 첫째 자리까지 반올림한다. 표시값은 경고 판정에 사용하지 않는다. |
| 이상 수량 확인 | 수량 수정을 선택하면 저장하지 않고 입력을 유지하며 재제출 시 다시 판정한다. 그대로 입고 또는 그대로 저장을 선택하면 기존 저장 절차를 한 번 실행한다. 추가 확인창은 표시하지 않는다. |
| 비교 조회 실패 | 이력 비교만 실패하면 비교 불가를 안내하고 기존 저장 절차를 허용한다. 저장 결과 미확정 상태에서는 현재고가 0이어도 기존 요청 재확인을 허용하며 이상 수량 판정을 반복하지 않는다. |
| 실입고·판매·출고 저장 결과 확인 | 저장 건마다 새 UUID를 발급한다. 결과 미확정 시 입력을 보존하고 편집과 새 저장을 잠근다. 같은 점포·역할·계정·등록 화면에서 최초 본문과 같은 요청 키로 다시 확인한다. 재확인 결과도 불명확하면 잠금을 유지한다. 저장 거절이 확정되면 오류를 표시하고 입력을 다시 편집할 수 있게 한다. 수정 후 저장은 새 키를 쓴다. |
| 실입고 이력 | 다품목 입고는 검색한 품목의 이름·유효 수량과 나머지 품목 수를 표시한다. 품목 조건이 없으면 첫 품목을 표시한다. 상세에는 모든 품목의 최초·유효 수량을 표시한다. |
| 판매 금액 | 기본 단가가 있으면 수량에 따라 예상 금액을 채운다. 직접 수정한 금액은 수량을 바꿔도 유지하며 비운 금액은 0원으로 확인한다. |
| 실사 충돌 | 이전 입력을 유지한다. 최근 재고와 변동 결과를 다시 조회해 표시하고 사용자가 재확인하면 최신 버전으로 저장한다. |
| 목록 | [공통 페이지 조회](api-design.md#공통-페이지-조회)와 각 API의 검색 조건을 사용한다. 페이지 전환 시 필터를 유지하고 필터 변경 시 첫 페이지로 이동한다. 결과가 없으면 빈 상태를 표시한다. |
| 게시판 글 입력 폼 | 게시판별로 작성·수정 폼을 공유한다. 말머리를 선택하고 제목·본문을 입력한다. 수정 시 기존 값을 채우고 저장 후 상세로 이동한다. |
| 게시판 입력 | 글·댓글 입력란 위에 [현재 계정](api-design.md#get-api-auth-me)의 표시 이름과 공개 범위(전체 점주 또는 해당 점포)를 표시한다. 인수인계에는 작성자 역할을 함께 표시한다. 본문·댓글은 [게시판 API](api-design.md#board-contract) 기준으로 글자 수를 표시한다. 이름과 글·댓글은 HTML을 해석하지 않고 줄바꿈을 유지한다. |
| 게시판 변경 | [게시판 API](api-design.md#board-contract)의 `mine`이 참인 항목에만 수정을 표시한다. 삭제는 인수인계에서 `canDelete`, 점주 전체 게시판에서 `mine`이 참일 때 표시한다. 삭제 전 확인을 받고, 글 삭제 시 다른 작성자의 댓글도 함께 사라짐을 알린다. 점원의 점주 게시판 접근과 타인 글 수정 주소로의 직접 접근은 권한 오류로 안내한다. |
| 게시판 목록 복귀 | 상세·작성·수정에서 돌아오거나 글을 삭제하면 기존 검색 조건과 페이지로 목록을 조회한다. |
| 댓글 페이지 | 등록 후 목록을 다시 조회해 마지막 페이지로 이동한다. 수정·삭제 후에는 현재 페이지를 갱신한다. |
| 글·댓글 페이지 보정 | 삭제로 현재 페이지가 비면 마지막 페이지로 이동한다. 마지막 페이지는 최신 목록 응답 기준 `max(0, ceil(totalElements / size) - 1)`이다. |
| 인수인계 접근 | 점주는 점포 선택 후 첫 설정·대시보드에서, 점원은 대시보드 권한이 있으면 대시보드, 없으면 점원 업무에서 진입한다. 점포를 전환하거나 접근 권한을 잃으면 이전 점포명·글·검색 결과를 지우고 늦게 도착한 응답을 무시한다. |
| 인수인계 점포명 | 모든 인수인계 화면에서 직접 진입·새로고침 시에도 경로의 `storeId`와 일치하는 점포명을 표시한다. 점주는 [점포 상세](api-design.md#get-api-stores-storeid)의 `name`, 점원은 [현재 계정](api-design.md#get-api-auth-me)의 `staffContext.storeName`을 사용한다. |
| 인수인계 접근 오류 | [인수인계 API](api-design.md#handover-board)의 `ACCESS_DENIED`를 받은 점원은 [현재 계정](api-design.md#get-api-auth-me)을 다시 조회한다. 배정 회수는 권한 거절, 이용권 비활성 또는 `ENTITLEMENT_REQUIRED`는 이용권 안내, 계정 삭제로 인증 갱신이 실패하면 로그인으로 이동한다. 다른 점포의 글은 없는 글과 같은 화면을 표시한다. |
| 거래처 | 이름과 연락처를 함께 표시한다. 거래처를 선택하면 상세를 열고 수정 버튼은 편집 창을 바로 연다. |
| 발주 입력 | 선택한 품목의 현재고를 표시한다. 저장 전 거래처·발주일·품목별 수량을 확인한다. 이력을 조회하거나 수정해도 새 발주 초안을 유지한다. |
| 발주 이력 | 조회 전용 점주도 품목 검색과 품목 목록 재조회를 이용할 수 있다. 거래처 조회 실패는 품목 검색에 영향을 주지 않는다. 목록·상세에는 품목별 수량과 저장 단위를 표시한다. 수정 폼은 기존 행에 저장 단위, 새 행에 선택 품목의 기준 단위를 표시한다. 저장 단위가 없으면 `단위 확인 불가`를 표시하고 수량 입력을 막는다. |
| 추천 화면 이동 | 점주는 구매 관리 메뉴와 본문 링크로 발주 추천과 추천 이력을 오간다. 목록에서 상세를 펼쳐도 추천 이력 메뉴를 활성화한다. |
| 추천 요청 | 품목과 예정 입고일을 입력한다. 커버 기간·안전재고 비율·최소 주문 수량·발주 단위는 선택 품목의 설정을 표시하고 산정 후에는 계산에 사용된 값으로 표시한다. |
| 추천 | 월별 매출과 판매량은 서로 다른 단위로 표시한다. 발주 추세와 추천 이력은 품목명으로 페이지 검색하며 삭제 품목도 조회할 수 있다. 신규 추천은 활성 품목만 허용한다. 월별 실제 발주와 예정 입고일부터 커버 기간의 권장 추가 발주량을 구분하고 다음 달은 수요 계획 대상 월로 표시한다. 발주가 없는 월은 0, 추천 산출 불가는 `—`와 사유를 표시한다. 발주 단위 혼합·누락 시 조회 불가 사유와 기간 변경 안내를 표시한다. 현재 월에는 집계 중을 표시한다. 이력에는 산정 당시의 계산 근거를 보여 준다. |
| 알림 | 종 아이콘과 패널에 전체 미열람 수를 표시한다. 제목으로 해당 점포의 품목·재고 또는 이용권 결제로 이동하며, 읽음 처리는 개별·전체 버튼으로 구분한다. 화면 모드를 바꿔도 열린 패널과 현재 페이지를 유지한다. |
| 결제 내역 | 현재 이용권과 구매 조건을 구분한다. 결제·환불 상태는 데스크톱에서 표로, 모바일에서 결제별로 묶어 표시한다. 상세 창에서 이용권 기간과 환불 자격을 확인한다. |
| 환불 확인 | 신규 환불은 결제 번호·결제사·금액을 표시한 확인창에서 취소에 먼저 포커스를 둔다. 미확정 건은 같은 요청으로 재확인한다. 브라우저 저장소를 읽을 수 없으면 상세 조회만 허용하고 환불 요청을 막는다. |
| 초기 재고 | 신규 품목을 생성하지 않고 기존 활성 품목 중 재고 버전이 0인 품목을 검색·선택한다. 기준 단위를 표시하며 수량 입력 및 중복 선택을 검증한다. 최초 저장 성공 시 체크리스트 상태를 갱신하되 다음 단계로 자동 이동하지 않는다. |
| 결제사 반환 | 데스크톱은 SDK 성공·취소·오류 응답에 맞춰 기존 확인 API를 호출하고 서버 상태를 표시한다. 응답이 누락되면 재접속 시 결제 목록이나 상세에서 기존 건을 다시 확인한다. `PENDING`은 처리 중으로 표시하고, 결제 준비 API가 기존 결제의 `checkout`을 반환한 경우에만 같은 결제창을 다시 연다. `/billing/return/:provider/:paymentId/:outcome`은 모바일 리다이렉트 후보 경로로 유지하며 `outcome`은 `result`를 사용한다. 모바일 반환 규격은 후속 검증 대상으로 둔다. |
| 오류 | 토큰 갱신이 실패하면 로그인으로 돌아간다. 권한 거절, 이용권 만료, 화면을 찾을 수 없는 경우를 구분해 안내한다. |
