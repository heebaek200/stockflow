# StockFlow 프런트엔드 개발 견본

## 백엔드 없이 실행하기

저장소 루트에서 실행합니다. IntelliJ의 npm 실행 항목에서는 `frontend/package.json`의 `dev:mock`을 선택해도 됩니다.

```sh
npm ci --prefix frontend
npm run dev:mock --prefix frontend
```

| 해 볼 일 | 입력과 결과 |
|---|---|
| 점주 가입 | [가입 화면](https://localhost:5173/signup)에서 아직 쓰지 않은 `example.test` 이메일로 코드를 요청합니다. 화면에 표시되는 `123456`으로 확인하고 이름과 비밀번호를 입력합니다. |
| 점주 로그인 | [로그인 화면](https://localhost:5173/login)에서 `demo.owner@example.test` / `MockCafe!23` 또는 방금 만든 계정을 사용합니다. |
| 점원 로그인 | 점원 버튼을 누르고 `demo-staff` / `MockCafe!23`을 입력합니다. |
| 오류 표시 | 틀린 코드나 비밀번호를 입력합니다. 코드 요청 직후 **다시 보내기**를 누르면 남은 시간이 표시됩니다. |

목 서버는 Vite를 끄면 입력한 계정과 로그인 상태를 초기화합니다. 실제 Spring Boot·Mailpit을 쓰려면 목 서버를 종료한 뒤 `npm run dev --prefix frontend`를 실행합니다. 두 모드는 같은 `5173`번 포트를 사용합니다. [백엔드 실행 방법](../README.md#로컬-실행-방법)

## 어떤 파일부터 읽을까

| 폴더 | 이 프로젝트의 역할 | 따라 할 파일 |
|---|---|---|
| `src/app/` | 브라우저 경로와 페이지를 연결합니다. | [App.jsx](src/app/App.jsx) |
| `src/pages/` | 페이지와 그 페이지에서만 쓰는 폼·상태를 관리합니다. | [SignupPage.jsx](src/pages/signup/SignupPage.jsx) · [SignupForm.jsx](src/pages/signup/SignupForm.jsx) |
| `src/components/` | 여러 화면에서 쓰는 레이아웃, 입력, 버튼, 상태 메시지를 제공합니다. | [TextField.jsx](src/components/forms/TextField.jsx) · [StatusMessage.jsx](src/components/ui/StatusMessage.jsx) |
| `src/hooks/` | 요청 중 표시와 오류처럼 여러 페이지에서 쓰는 상태 로직을 제공합니다. | [useRequestState.js](src/hooks/useRequestState.js) |
| `src/api/` | 실제 API 경로와 요청 필드를 함수로 묶습니다. 공통 응답은 `http.js`에서 해석합니다. | [authApi.js](src/api/authApi.js) · [accountApi.js](src/api/accountApi.js) |
| `src/auth/` | 보호된 호출의 JWT 갱신과 여러 탭의 로그인 상태를 관리합니다. | [session.js](src/auth/session.js) |
| `mocks/` | API와 같은 URL·응답 형식으로 개발용 데이터를 반환합니다. | [fixtures.js](mocks/fixtures.js) · [authMock.js](mocks/authMock.js) |
| `test/` | 목 응답과 공통 요청 함수의 동작을 확인합니다. | [authMock.test.js](test/authMock.test.js) · [http.test.js](test/http.test.js) |

## 새 화면을 추가할 때

1. [REST API 계약서](../docs/api-design.md)에서 사용할 URL, 입력 필드와 오류 코드를 확인합니다.
2. `src/api/`에 기능 API 파일을 만듭니다. 인증이 필요한 조회는 [accountApi.js](src/api/accountApi.js)의 `requestWithSession` 사용 예를 따릅니다.
3. `src/pages/`에 기능 폴더를 만들고 페이지와 폼을 둡니다. 화면에서만 쓰는 상태는 그 폴더에 둡니다. [SignupPage.jsx](src/pages/signup/SignupPage.jsx) → [SignupForm.jsx](src/pages/signup/SignupForm.jsx) → [useSignup.js](src/pages/signup/useSignup.js) → [authApi.js](src/api/authApi.js) 순서로 가입 요청을 따라갈 수 있습니다.
4. 기존 `TextField`, `Button`, `StatusMessage`를 조합합니다. 필드 오류는 `error?.fields?.필드명`을 해당 입력에 넘기고, 요청 전체 오류는 `FormError`에 넘깁니다. 조회 화면의 로딩·실패·성공은 [AccountPage.jsx](src/pages/account/AccountPage.jsx)를 참고합니다.
5. [routes.js](src/app/routes.js)에 화면 경로를 추가하고 [App.jsx](src/app/App.jsx)의 페이지 목록에 등록합니다. 백엔드가 준비 전이면 [authMock.js](mocks/authMock.js)처럼 목 응답을 만들고, [목 API 경로 목록](mocks/routes.js)에 API 접두어와 함수를 등록합니다.
6. `npm test --prefix frontend`와 `npm run build --prefix frontend`가 통과하는지 확인합니다. 백엔드가 연결되면 실제 응답으로도 같은 화면 흐름을 확인합니다.

## 공통 UI

색상과 간격은 [style.css](src/style.css)의 의미별 토큰을 사용합니다. 최초 모드는 시스템 설정을 따르고 [화면 모드 버튼](src/components/ui/ThemeToggle.jsx)으로 고른 값은 브라우저에 저장합니다.

| 용도 | 적용 기준 |
|---|---|
| 화면·패널 | `bg-canvas`, `bg-surface`, `text-ink`, `text-muted`, `border-line`. 제목은 `page-title`, 콘텐츠 묶음은 `panel`, 간격은 `gap-section`을 사용합니다. |
| [Button](src/components/ui/Button.jsx) | 기본은 `type="button"`입니다. 제출은 `type="submit"`, 보조 동작은 `secondary`, 되돌리기 어려운 동작은 `danger`, 처리 중에는 `disabled`를 지정합니다. 페이지 이동에는 `<a>`를 사용합니다. |
| [TextField](src/components/forms/TextField.jsx) | `label`, `name`, `type`, `error`와 기본 입력 속성을 전달합니다. 단위는 `suffix`, 업무별 선택 목록과 복합 입력에는 `field`를 사용합니다. |
| [StatusMessage·StatusBadge](src/components/ui/StatusMessage.jsx) | 안내·조회 중·결과 없음·성공·주의·오류에 각각 `kind="info"`, `loading`, `empty`, `success`, `warning`, `error`를 사용합니다. 짧은 상태명은 배지로 표시합니다. |
| [Icon](src/components/ui/Icon.jsx) | `name`과 선택 속성 `size`로 아이콘을 표시합니다. 아이콘만 있는 버튼에는 동작을 나타내는 `aria-label`을 지정합니다. |
| [DetailDialog](src/components/ui/DetailDialog.jsx) | 상세 조회·편집에는 `title`, `onClose`를 전달합니다. 저장 중에는 `busy`, 편집 시작 위치는 `focusSelector`, 원래 버튼이 사라질 때의 복귀 위치는 `fallbackSelector`로 지정합니다. |
| [차트](src/components/charts/MonthlyBarChart.jsx) | 캔버스는 [useTheme](src/components/ui/theme.js)으로 모드 변화를 구독하고 CSS 변수에서 색상을 읽습니다. 모드 변경 시 업무 화면을 다시 마운트하지 않습니다. |

[입력·이력 화면](src/pages/inventory/EntryLayout.jsx)은 `EntryLayout`의 `title`과 `history`로 구성합니다. 이력이 없는 점원 작업은 `history`를 생략합니다. 재고 증감 미리보기와 차트처럼 업무에 특화된 배치는 해당 화면의 CSS에서 공통 색상·간격을 사용합니다.

### 공통 레이아웃

[AppLayout](src/components/layout/AppLayout.jsx)은 현재 경로와 확인된 계정·점포 정보를 [헤더](src/components/layout/AppHeader.jsx)와 [탐색 메뉴](src/components/layout/Navigation.jsx)에 전달합니다. 화면 너비 64rem부터 왼쪽 사이드바를 사용하고, 그보다 좁으면 헤더에서 같은 메뉴를 엽니다.

새 메뉴는 [경로](src/app/routes.js)와 [화면 접근 조건](src/app/App.jsx)을 확인한 뒤 [layoutNavigation](src/components/layout/layoutNavigation.js)에 추가합니다. 상세·수정 경로는 소속 메뉴를 선택하고, 점원의 업무 링크는 확인된 배정 점포 ID로 만듭니다.

### [안내·확인 대화상자](src/components/ui/Dialogs.jsx)

`useDialog(targetId)`는 호출 화면이 사라지거나 대상이 바뀌면 대기 중인 확인을 취소합니다. `alert`는 확인 또는 Esc로 완료되고 `confirm`은 확인 버튼에서만 `true`를 반환합니다. 삭제에는 `useDeleteConfirmation(targetId)`를 사용합니다. 되돌리기 어려운 동작은 `danger: true`로 취소 버튼에 초기 포커스를 둡니다.

```jsx
const { alert, confirm } = useDialog(targetId)

async function handleSave() {
  if (!await confirm('변경 사항을 저장할까요?', { title: '저장 확인' })) return
  await save(targetId)
  await alert('저장했습니다.')
}
```

환불은 [BillingPage](src/pages/billing/BillingPage.jsx)처럼 확인 대기부터 중복을 차단하고 신규 요청을 확인한 뒤에만 키를 준비합니다. 미확정 건은 기존 키로 재확인합니다.

### 브라우저 검증

프런트엔드 빌드 후 `frontend/`에서 `node e2e/commonUi.mjs`를 실행합니다. Playwright와 Chromium이 필요합니다. 별도 설치 경로는 `UI_TEST_PLAYWRIGHT_MODULE`, 설치된 Chrome은 `UI_TEST_BROWSER_CHANNEL=chrome`으로 지정합니다. 로컬 빌드와 모의 응답으로 320·390·768·1024·1440px에서 다음 동작을 검사합니다.

- 역할별 메뉴·알림·접근 안내, 모드 전환, 차트, 파비콘, 입력 유지와 환불 확인
- [점포 메뉴](e2e/navigation.mjs)의 업무별 선택 표시, 로그아웃·인증 만료·404 구분, 잘못된 결제 반환 주소와 점포 선택 기록이 없는 점주의 첫 화면
- [대시보드](e2e/dashboard.mjs)의 전년 동월 비교·단위별 순위·회전율 상세·부족 재고 이동과 점주 전용 소비 마감·해제
- 품목 검색·변동 이력·실사 진입, 판매·출고의 버튼과 링크에 마우스를 올리거나 키보드로 이동할 때의 표시, 재고 업무별 배치와 저장 확인
- [발주·거래처·추천](e2e/purchase.mjs)의 발주 초안 유지, 거래처 등록·수정·삭제, 월별 실제 발주량과 권장량 구분, 삭제 품목의 추천 이력·상세, 메뉴·본문·방문 기록 이동과 점포·역할별 접근
- [다중 탭 점포 전환](e2e/storeSelection.mjs)은 390·1440px에서 이전 점포의 판매 확인창과 추천 상세가 닫히고 방문 기록을 복원해도 이전 점포로 요청을 보내지 않는지 확인합니다.
- [점포·점원·설정·계정](e2e/management.mjs)의 점포 선택·첫 설정 이동, 설정별 저장, 배정 회수·복원, 계정 관리와 비밀번호 변경 후 재로그인
- [게시판·알림·결제·환불](e2e/boardBilling.mjs)의 검색·목록 복귀, 글·댓글 편집 권한, 읽음 처리, 결제 결과 확인과 새로고침 후 동일한 키로 환불 재확인

점포·점원·설정·계정만 검증할 때는 `UI_TEST_MANAGEMENT_ONLY=1`, 게시판·알림·결제·환불만 검증할 때는 `UI_TEST_BOARD_BILLING_ONLY=1`을 지정합니다. 기본 검사는 3D를 사용할 수 없는 환경에서 카드로 점포를 선택합니다. `UI_TEST_THREE_BUILD`에 로컬 Three.js 0.187.0의 `build` 디렉터리를 지정하면 3D 장면의 키보드 선택과 확대 상태의 터치도 검사합니다.

3D 터치 검사는 점포 7곳을 사용합니다. 600×667, 640×667, 568×320에서 실제 지붕 좌표를 터치해 확대하고, 좌우 화살표와 스와이프가 선택한 점포를 바꾸는지 확인합니다. 세로 스와이프는 페이지를 스크롤하며, 장면에서 시작한 드래그를 `점포 열기` 버튼 위에서 끝내도 진입하지 않아야 합니다.

수동으로 확인할 때는 Chrome DevTools의 기기 모드에서 위 크기를 하나씩 선택하고 `/stores`의 전체 보기에서 점포 지붕을 터치합니다. 확대 후 좌우 화살표와 가로 스와이프로 점포를 바꾸고, 하단 정보창과 카드의 선택이 함께 바뀌는지 확인합니다. `전체 보기`로 복귀하면 다시 모델을 직접 선택할 수 있습니다. 마지막으로 장면 아래의 `점포 열기`를 눌러 선택한 점포로 진입하는지 확인합니다.
