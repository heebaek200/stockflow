# 화면 설계서

## 공통 레이아웃

| 영역 | 화면 계약 |
|---|---|
| 렌더링 | React·Vite Full CSR 및 Tailwind CSS. 화면과 `/api`는 같은 출처에서 제공한다. 브라우저 새로고침은 SPA로 연결한다. |
| 내비게이션 | 데스크톱 좌측, 모바일 헤더. 헤더에는 현재 점포와 계정 메뉴를 배치한다. 점주는 점포 전환 및 종 아이콘으로 이동하고, 점원은 소속 점포 내 허용 메뉴를 사용한다. |
| 입력 우선 화면 | 점원의 재고 입력은 모바일, 점주의 대시보드·설정은 데스크톱을 우선한다. 저장 실패 시 입력값을 유지하고 필드 또는 폼 영역에 오류를 표시한다. |

## 로그인과 첫 화면

```mermaid
flowchart TD
    Login["공통 로그인"] --> Owner{"점주 로그인"}
    Login --> Staff{"점원 로그인"}
    Owner -->|첫 설정 미완료| Setup["첫 설정"]
    Owner -->|설정 완료 · 단일 점포| Dashboard["대시보드"]
    Owner -->|설정 완료 · 복수 점포| Stores["점포 선택"]
    Staff --> Assignment{"점포 배정 활성"}
    Assignment -->|아니오| Revoked["점포 배정 회수 안내"]
    Assignment -->|예| Entitlement{"이용권 유효"}
    Entitlement -->|아니오| Expired["이용권 만료 안내"]
    Entitlement -->|예| Permission{"대시보드 권한"}
    Permission -->|있음| Dashboard
    Permission -->|없음| Work["점원 업무"]
```

점포 선택과 점원 업무는 같은 Three.js 표시 컴포넌트를 사용한다. 3D 사용이 어려운 때는 일반 카드와 버튼을 제공한다. 단일 점포 점주는 메뉴에서 점포 선택·추가 화면을 열 수 있다. 첫 결제 전에는 설정과 결제 진입점을 표시한다.

## 화면과 와이어프레임

| 화면 | 경로 | 기능 | 접근 | 주요 동작과 상태 | 와이어프레임 |
|---|---|---|---|---|---|
| 로그인 | `/login` | ACC-001 · ACC-002 | 공개 | 점주·점원 탭, 소셜 인증과 취소·실패 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/login.html) |
| 점주 가입 | `/signup` | ACC-001 | 공개 | 가입 이메일 검증 후 제출, 소셜 이메일 누락 시 확인 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/signup.html) |
| 첫 설정 | `/onboarding` | STR-004 | 점주 | 점포·품목·초기 재고·추천·알림 단계 진행 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/onboarding.html) |
| 점포 선택·등록 | `/stores` | STR-001 | 점주 | 현재 점포 선택, 점포 추가, 3D 실패 시 카드로 선택 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/stores.html) |
| 점포 대시보드 | `/stores/:storeId/dashboard` | ANA-001 · ANA-002 · REC-001 | 점주·대시보드 권한 점원 | 최근 6개월 매출·판매량, 품목 회전율. 점주만 일별 소비 입력 마감·해제 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/dashboard.html) |
| 점원 업무 | `/stores/:storeId/work` | STR-002 · INV-001~004 | 소속 점원 | 지정된 점포의 입력 화면, 3D 실패 시 버튼 사용 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/work.html) |
| 점원 관리 | `/staff` | ACC-002 · STR-002 | 점주 | 생성·배정 회수·복원·권한 변경·계정 삭제·비밀번호 재설정 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/staff.html) |
| 점원 비밀번호 변경 | `/account/password` | ACC-002 | 점원 본인 | 현재 비밀번호 확인, 변경 후 재로그인 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/staff-password.html) |
| 품목·현재고 | `/stores/:storeId/items` | INV-001 · NTF-001 | 점주·소속 점원 조회 | 품목과 현재고 조회, 점주만 품목 관리·초기 재고·임계값 입력 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/items.html) |
| 실입고 | `/stores/:storeId/receipts` | INV-002 | 점주·소속 점원 | 여러 품목 입고·이력, 권한별 정정·취소 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/receipts.html) |
| 판매 | `/stores/:storeId/sales` | INV-003 | 점주·소속 점원 입력 | 판매 입력, 점주의 판매 이력·정정·취소 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/sales.html) |
| 출고 | `/stores/:storeId/issues` | INV-003 | 점주·소속 점원 입력 | 현재고, 수량, 폐기·분실 체크, 점주의 출고 이력·정정·취소 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/issues.html) |
| 실사 | `/stores/:storeId/stocktakes` | INV-004 | 점주·소속 점원 입력 | 현재고·실물 수량, 충돌 시 변동 확인 후 재저장 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/stocktakes.html) |
| 거래처 | `/suppliers` | PUR-001 | 점주 | 거래처 등록·수정·삭제 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/suppliers.html) |
| 발주 | `/stores/:storeId/orders` | PUR-001 | 점주 | 거래처와 품목별 발주 기록 등록·수정·삭제 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/orders.html) |
| 발주 추천 | `/stores/:storeId/recommendations` | REC-001 | 점주 | 요청 조건, 월별 지표, 권장 수량·출처·경고·설명 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/recommendations.html) |
| 추천 이력 | `/stores/:storeId/recommendations/history` | REC-001 | 점주 | 과거 품목·기간 검색, 상세 계산 근거 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/recommendation-history.html) |
| 점포 설정 | `/stores/:storeId/settings` | STR-003 · REC-001 · ANA-001 · NTF-001 | 점주 | 점포 정보·시즌·추천·회전율·재고 알림 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/settings.html) |
| 이용권 결제·환불 | `/billing` | BIL-001 · BIL-002 | 점주 | PG 선택, 결제 상태, 환불 성공·실패 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/billing.html) |
| 헤더 알림 | `헤더 패널` | NTF-001 · NTF-002 | 점주 | 미열람 수, 개별·전체 읽음 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/notifications.html) |
| 접근 안내 | `공통 오류 화면` | ACC-001 · STR-002 · BIL-001 | 상태별 | 인증 만료·권한 오류·이용권 만료·404 | [HTML](https://heebaek200.github.io/stockflow/design/wireframes/errors.html) |

## 입력과 목록

| 대상 | 표시·제어 |
|---|---|
| 점주 직접 가입 | 이메일 확인 후 제출한다. 이메일을 수정하거나 가입용 확인 토큰이 만료되면 다시 확인한다. 신규 비밀번호 정책과 필드 오류를 표시한다. 소셜 취소는 점주 탭으로, 이메일 누락은 확인 화면으로 이어진다. |
| 실입고·판매·출고·실사 | 품목을 선택하면 현재고를 보여 준다. 실입고는 여러 품목을 한 건으로 받는다. 판매 기본 단가가 있으면 예상 금액을 제시한다. 선택 입력인 금액을 비운 채 저장하면 0원을 표시한다. |
| 출고 이력 | 점주에게 기간·품목 필터와 최초 수량·유효 수량·출고 유형·취소 여부를 표시한다. 정정은 수량과 사유를 입력하고 취소는 사유를 입력한 뒤 확인한다. 취소된 기록의 정정·취소 버튼은 비활성화한다. 점원에게는 이력 관리 영역을 표시하지 않는다. 이용권이 만료된 점주는 조회만 할 수 있다. |
| 품목·재고 관리 | 품목 목록 API에서 현재고를 함께 받아 표시한다. 재고 변동 이력이 있는 품목의 기준 단위·유형 변경이 거절되면 관련 필드에 변경 제한 사유를 표시한다. |
| 실사 충돌 | 이전 입력을 유지한다. 최근 재고와 변동 결과를 다시 조회해 표시하고 사용자가 재확인하면 최신 버전으로 저장한다. |
| 목록 | [API 조회 계약](api-design.md#이력-목록-공통-조회)의 페이지와 검색 조건을 사용한다. 페이지 전환 시 필터를 유지하고 필터 변경 시 첫 페이지로 이동한다. 이력이 없으면 빈 상태를 표시한다. |
| 추천 | 월별 매출과 판매량은 서로 다른 단위로 표시한다. 월별 실제 발주와 다음 달 권장 발주를 분리하고, 발주가 없는 월은 0, 추천 산출 불가는 `—`와 사유를 표시한다. 현재 월에는 집계 중을 표시한다. 이력에는 당시 계산 근거를 보여 준다. |
| 알림 | 종 아이콘은 전체 미열람 수를 표시한다. 개별 또는 전체 읽음을 제공한다. 개별 알림에서는 권한이 있는 관련 화면으로 이동한다. |
| 결제사 반환 | `/billing/return/:provider/:paymentId/:outcome`은 이용권 화면의 결과 상태를 연다. 결제 인증 결과 처리 후 승인·취소·실패·확인 불가를 표시한다. |
| 오류 | 액세스 토큰 만료는 공통 갱신 절차로 처리한다. 로그인 세션 종료 또는 갱신 거절 시 로그인으로 이동한다. 점포 배정 회수, 이용권 만료, 개별 권한 거절, 인증 저장소 장애 및 화면을 찾을 수 없는 경우를 구분해 안내한다. |
| 점원 접근 차단 | 배정이 회수되었거나 이용권이 만료된 점원은 점포 업무 화면에 접근할 수 없다. 로그인 상태는 유지하며 계정 메뉴에서 본인 비밀번호 변경과 로그아웃을 제공한다. |
