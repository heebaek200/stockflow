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
