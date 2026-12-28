# 👤 life-random · StockFlow 개인 기여

[GitHub 프로필](https://github.com/life-random) · [팀원별 대표 사례](../troubleshooting/README.md#case-index) · [서비스 소개와 팀원별 기여](../index.md)

**현재고를 한 건씩 조회하면 모두 성공하는데, 동시에 조회하면 왜 DB 연결이 바닥날까요?** 여러 업무의 점포 접근 검사를 공통화한 뒤 생긴 문제를 DB 연결이 부족한 조건에서 추적했습니다.

서버에서는 점포 권한 검사와 재고 알림 생성·메일 발송을, 화면에서는 [3D 점포 선택과 키보드 조작](../troubleshooting/README.md#case-store-selection), 첫 설정과 헤더 알림을 맡았습니다.

## 🎯 대표 성과

| 🔐 [동시 조회 중 DB 연결 고갈 해소](../troubleshooting/README.md#case-authorization-pool) | 🔑 [비밀번호 변경 중 인증 복구](../troubleshooting/README.md#case-owner-password-recovery) |
| :--- | :--- |
| 권한 검사를 마친 뒤 업무 트랜잭션을 시작하도록 바꿨습니다. 리뷰어가 DB 연결 5개로 현재고 20건을 다시 동시 조회한 결과, **실패가 18건에서 0건으로** 줄었습니다. | 점주 비밀번호를 바꾸다 인증이 만료되면 **인증만 갱신**하고 변경 요청은 자동 재전송하지 않습니다. 변경에 성공하면 이전 세션을 차단하고 변경한 브라우저에서만 로그인을 이어 갑니다. |

## 🧰 트러블슈팅과 기술적 의사 결정

🛠️ 트러블슈팅 **9건**　·　🧭 기술적 의사 결정 **5건**　·　[팀 전체 사례](../troubleshooting/README.md#case-index)

| 🏪 점포 선택과 첫 설정 | 🔐 점주 계정과 공통 인가 |
| :--- | :--- |
| 🧭 [3D 로딩 중 첫 방향키와 선택한 점포 유지](../troubleshooting/README.md#case-store-selection)<br><br>🛠️ [점포 등록 성공 후 다시 눌리는 등록 버튼](../troubleshooting/README.md#case-store-create)<br><br>🧭 [재고 0개 입력과 미입력을 구분한 완료 기준](../troubleshooting/README.md#case-onboarding-zero-stock)<br><br>🧭 [탈퇴 뒤에도 점포 소유 기록을 보존하는 방법 검토](../troubleshooting/README.md#case-withdrawal-scope) | 🛠️ [동시 조회 20건 중 실패 18건 → 0건](../troubleshooting/README.md#case-authorization-pool)<br><br>🧭 [품목 잠금을 기다리는 사이 환불된 이용권](../troubleshooting/README.md#case-entitlement-after-lock)<br><br>🛠️ [로그인 주소에서 인증 오류와 메서드 오류 구분](../troubleshooting/README.md#case-public-auth-method)<br><br>🛠️ [비밀번호 변경 중 401과 응답 유실 구분](../troubleshooting/README.md#case-owner-password-recovery) |

| 🔔 재고 알림과 메일 | 🔄 동시성 및 자동 테스트 |
| :--- | :--- |
| 🧭 [재고 저장과 메일 접수의 성공 기준 분리](../troubleshooting/README.md#case-notification-delivery)<br><br>🛠️ [알림창을 닫은 뒤 일어난 점포 이동 차단](../troubleshooting/README.md#case-notification-navigation)<br><br>🛠️ [이용권 만료 후에도 작성한 알림 기준 보존](../troubleshooting/README.md#case-expired-item-draft) | 🛠️ [한 매장의 출고가 막은 다음 매장 재알림](../troubleshooting/README.md#case-reminder-deadlock)<br><br>🛠️ [다른 점포의 출고끼리도 교착이 생긴 이유](../troubleshooting/README.md#case-cross-store-lock)<br><br>🛠️ [CI에서 삭제한 알림을 되살린 예약 작업](../troubleshooting/README.md#case-ci-scheduling) |

## 🏪 점포를 고르는 방법과 업무 화면을 여는 절차 분리

### 🎛️ 3D 모델이 보이기 전에도 선택할 수 있도록

[기술 검증 과제](https://github.com/heebaek200/stockflow/issues/11)에서 먼저 확인한 것은 점포를 고르는 데 3D 렌더링이 꼭 필요한지였습니다. [가상 점포 7곳을 배치한 독립 샘플](https://github.com/heebaek200/stockflow/pull/152)에서 마우스·터치·키보드가 같은 점포 ID를 전달하는지 확인하고, 일반 목록을 조작할 수 있는 시점과 첫 3D 화면이 그려지는 시점을 따로 측정했습니다.

| Chrome에서 확인한 환경 | 목록 선택 가능 | 첫 3D 화면 표시 |
|---|---:|---:|
| 데스크톱 1280 × 720 | 140ms | 309ms |
| 모바일 크기 에뮬레이션 363 × 816 | 79ms | 162ms |

[한 브라우저 세션에서 측정한 샘플 결과](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/technical-validation/threejs-store-selection.md)입니다. 두 환경 모두 3D 화면이 나타나기 전에 목록을 조작할 수 있었습니다. 실제 서비스에는 [3D 장면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/components/three/ThreeStorePicker.jsx)과 일반 카드를 함께 두고, 점포를 선택하는 동작과 여는 동작을 분리했습니다. Three.js를 불러오지 못하거나 WebGL을 사용할 수 없어도 점주는 카드로, 점원은 업무 메뉴로 진입할 수 있습니다.

[팀장의 수동 테스트](https://github.com/heebaek200/stockflow/pull/218)에서 키보드로 점포를 고르려면 먼저 `Tab`을 눌러 3D 영역으로 이동해야 한다는 [피드백](https://github.com/heebaek200/stockflow/issues/228)이 나왔습니다. 다른 버튼이나 입력란에 포커스가 없으면 첫 방향키를 바로 처리하고, 장면 로딩이 끝날 때 이미 선택한 점포를 모델에 반영했습니다. [Chrome 1440px와 390px에서 모듈 응답을 지연](https://github.com/heebaek200/stockflow/pull/251)시켰을 때 **오른쪽 방향키 한 번으로 두 번째 카드가 선택**됐고, 로딩 후 `Enter`와 `Space`로 같은 점포에 진입했습니다.

[테마 전환 위치를 헤더로 통일](https://github.com/heebaek200/stockflow/pull/279)할 때 상세 창의 중복 선택기와 전용 스타일을 제거했습니다. [리뷰어](https://github.com/heebaek200/stockflow/pull/279#issuecomment-8016729585)는 320·390·1440px에서 두 테마의 적용과 닫기 버튼 위치, 창을 닫은 뒤 원래 버튼으로 포커스가 돌아오는지 확인했습니다.

### 📋 초기 재고가 0개인 매장도 첫 설정을 마칠 수 있을까?

초기 재고를 아직 입력하지 않은 경우와 점주가 직접 0개를 입력한 경우는 화면에서 구분해야 합니다. [점포 등록](https://github.com/heebaek200/stockflow/pull/102)과 [첫 설정 진행 상태 API](https://github.com/heebaek200/stockflow/pull/148)를 연결하고, 점포별로 점포 등록, 품목 등록, 초기 재고 입력, 추천 설정 확인, 알림 설정 확인의 **최초 완료 시각**을 기록했습니다. 초기 재고는 수량이 0이어도 저장에 성공하면 완료로 처리했습니다.

[점포 전환 화면](https://github.com/heebaek200/stockflow/pull/127)과 [첫 설정 체크리스트](https://github.com/heebaek200/stockflow/pull/150)를 연결할 때는 카드의 직접 이동 링크로 새 탭을 열면 진행 상태 확인을 건너뛸 수 있다는 [리뷰](https://github.com/heebaek200/stockflow/pull/158#issuecomment-7685560997)를 받았습니다. 카드와 3D 화면이 같은 [점포 열기 함수](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/storeSelectionNavigation.js)를 호출하도록 바꿨습니다.

| 서버에서 확인한 상태 | 점포를 열었을 때의 동작 |
|---|---|
| 다섯 단계 모두 완료 | 선택한 점포를 해당 계정에 기록하고 대시보드로 이동합니다. |
| 미완료 단계가 있음 | 선택을 기록하고 [첫 설정 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/StoreOnboardingGuidePage.jsx)에서 남은 단계를 이어 갑니다. |
| 조회 실패 또는 다른 점포의 응답 | 기존 선택 기록과 현재 화면을 유지합니다. |

[화면 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/storeSelectionNavigation.test.js)로 성공·실패 시 이동을 확인했습니다. [점포 운영 교차 검증](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/store.md)에서는 팀장이 초기 재고 0개를 저장한 뒤 다시 로그인해 첫 결제 전 점포의 세 단계와 별도 점포의 다섯 단계가 각각 유지되는 것을 확인했습니다.

## 🔔 출고와 예약 재알림이 같은 시각에 겹칠 때

[재고·이용권 알림](https://github.com/heebaek200/stockflow/issues/64)에서는 품목이 부족·과잉 상태에 들어가면 즉시 알리고 상태가 이어지면 다음 날부터 점포가 정한 시각에 다시 알립니다. 예약 대상을 조회한 뒤 실제로 알림을 만들기까지 입고가 끝나거나 점주가 이메일 수신을 끌 수 있습니다. 그래서 [재알림 처리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/StockAlertProcessor.java)에서 점포, 품목, 현재고 순으로 잠근 뒤 **최신 수량과 수신 설정을 다시 확인**했습니다.

[팀장이 MySQL에서 재현한 사례](https://github.com/heebaek200/stockflow/pull/169#issuecomment-7726180669)에서는 A점포의 출고와 예약 작업이 서로의 잠금을 기다리면서 뒤이어 처리할 B점포의 알림까지 누락됐습니다. 재알림은 점포 설정을 읽기만 하므로 [예약 조회에 공유 잠금을 적용](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/store/repository/StoreRepository.java)해 출고 알림 저장에 필요한 조회와 함께 진행할 수 있게 했습니다. 설정을 변경할 때 쓰는 잠금은 유지했습니다.

두 점포 모두 전날 재고 8개로 과잉 알림을 받은 상태에서, 부족 기준을 5개 미만, 과잉 기준을 7개 초과로 두고 [같은 상황을 통합 테스트로 재현](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L208)했습니다.

| 한국 시각과 실행 조건 | A점포 | B점포 |
|---|---|---|
| 23시 59분에 A점포 4개 출고와 두 점포의 재알림을 동시에 실행 | 재고 4개, **부족 알림 1건** | 재고 8개, **과잉 재알림 1건** |
| 자정에 예약 작업 재실행 | 추가 알림 0건 | 추가 알림 0건 |

[수정과 검증 결과](https://github.com/heebaek200/stockflow/pull/169#issuecomment-7727722069)에서 A점포의 출고 후 수량과 B점포의 과잉 상태가 각각 알림에 반영됐습니다. 자정은 다음 날의 예약 시각인 23시 59분 전이므로 두 점포 모두 재알림을 보내지 않았습니다.

### 📬 업무 저장과 이메일 발송을 분리한 이유

재고 저장이 취소됐는데 메일이 먼저 도착하면 점주는 실제로 부족하지 않은 품목을 발주할 수 있습니다. 반대로 메일 서버가 응답하지 않았다는 이유로 이미 저장된 출고가 실패한 것처럼 보이면 점원이 재시도할 수 있습니다.

1. **저장 확정** — 재고 변동과 알림을 함께 저장하고, [트랜잭션이 커밋된 뒤](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/NotificationEmailListener.java)에만 이메일 발송을 시작했습니다.
2. **발송 대상 확인** — 커밋 직후 실행과 예약 복구 작업이 겹쳐도 [발송 시도 횟수를 먼저 갱신한 작업](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/EmailDeliveryStateService.java)만 메일을 보내도록 했습니다. 복구 작업은 한 번도 발송을 시도하지 않은 대기 건만 처리합니다.
3. **결과 확인** — [두 발송 경로를 동시에 실행한 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L469)에서 발송 호출이 한 번만 발생했습니다. [이미 발송을 시도했으나 접수 여부가 불분명한 건](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L455)은 중복 수신을 피하기 위해 자동으로 다시 보내지 않았습니다.

[이용권 만료 알림과 메일 발송 PR](https://github.com/heebaek200/stockflow/pull/169)에서는 점주의 최종 이용권 만료일을 기준으로 7일·3일·1일 전에 알림을 만들고, Mailpit으로 재고 부족 메일의 수신과 점주·점포 표시를 확인했습니다. 이후 [메일에 알림 시점의 품목과 수량을 표시한 개선](https://github.com/heebaek200/stockflow/pull/254)은 heebaek200이 담당했습니다.

### 🛎️ 알림 패널을 닫았는데 뒤늦게 다른 매장으로 이동한다면?

[a67286268-oss](a67286268-oss.md)가 구현한 [점포별 알림 설정 API](https://github.com/heebaek200/stockflow/pull/123)와 [알림 조회·읽음 API](https://github.com/heebaek200/stockflow/pull/105)를 [설정 화면](https://github.com/heebaek200/stockflow/pull/195)과 [헤더 알림](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/components/layout/HeaderNotifications.jsx)에 연결했습니다. 알림을 누른 직후 패널을 닫으면 점포 이동은 취소해야 하지만, 서버에서 이미 읽음 처리가 끝났다면 화면의 미열람 수는 줄어야 합니다. 그래서 두 요청의 응답을 따로 처리했습니다.

- **점포 이동** — `Esc`, 바깥 클릭, 종 아이콘 재클릭으로 패널을 닫으면 대기 중인 이동을 취소했습니다. 세 경우 모두 [늦은 응답이 도착해도 이동 호출은 0회](https://github.com/heebaek200/stockflow/pull/199#issuecomment-7791665809)였고 기존 점포가 유지됐습니다.
- **읽음 처리** — 이미 보낸 읽음 요청이 성공하면 패널을 닫은 뒤에도 [미열람 배지를 갱신](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/headerNotifications.test.js#L333)했습니다. [리뷰어가 실제 API로 확인](https://github.com/heebaek200/stockflow/pull/199#issuecomment-7764291977)했을 때 두 번째 페이지에서 한 건을 읽자 전체 미열람 수가 23건에서 22건으로 줄었습니다.
- **품목명 조회** — 이름을 확인한 항목부터 표시하고 성공했거나 진행 중인 요청은 재사용했습니다. 재고 알림 19건 중 한 건의 응답을 지연해도 다른 이름들이 먼저 표시됐고 다시 열어도 품목 요청은 총 19회였습니다.

설정 화면에서도 저장한 값과 작성 중인 값을 구분했습니다. [품목 기준을 편집하던 중 이용권이 만료되는 경우](https://github.com/heebaek200/stockflow/pull/195#issuecomment-7761717962)에는 상세 화면에 마지막 저장값을, 열린 폼에는 방금 입력한 값을 유지했습니다. 변경과 저장은 막되 점주가 입력 내용을 확인하고 폼을 닫을 수 있게 했습니다.

[다른 매장의 제목을 눌렀을 때의 자동 읽음](../troubleshooting/README.md#case-notification-read-switch)은 이후 yunah111111이 보완했습니다. 접근 확인과 읽음 요청을 마친 뒤 점포를 전환해 이동 중에 읽음 요청이 취소되는 문제를 해결했습니다.

## 🔐 여러 기능이 같은 점포 접근 기준을 사용하도록

점원이 대시보드 조회 권한만 잃은 경우와 해당 점포에서 배정이 해제된 경우에는 사용할 수 있는 기능이 다릅니다. [JinwooLeeDev가 구현한 점원 배정과 개별 권한 관리](https://github.com/heebaek200/stockflow/pull/117)를 바탕으로 [점포 접근 검사](https://github.com/heebaek200/stockflow/issues/134)를 정리했습니다. 당시 [REST API 101개 경로를 대조](https://github.com/heebaek200/stockflow/pull/214)해 22개는 검사를 공통화하고, 35개는 기존 공통 검사를 유지했습니다. 거래처처럼 점주 계정 단위로 관리하는 기능을 포함한 나머지 44개는 각각의 소유 범위와 역할 검사를 유지했습니다.

화면에서는 [배정 점포가 7인 점원이 8번 점포 주소를 직접 연 경우](https://github.com/heebaek200/stockflow/pull/158)에 접근 거절을 표시하고 7번 점포의 업무 메뉴만 제공했습니다. 서버에서는 [현재 배정과 요청별 권한](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/service/StoreAuthorization.java)을 확인하고 [기존 로그인 토큰으로 권한 변경을 검증](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/account/StoreAuthorizationIntegrationTest.java)했습니다.

| 변경한 조건 | 요청과 결과 |
|---|---|
| 대시보드 조회 또는 실입고 정정 권한 회수 | 회수한 업무 요청에 `403 ACCESS_DENIED`를 반환했습니다. |
| 점포 배정 회수 | 품목 목록·상세·현재고·변동 이력 조회에서 기존 계약대로 `404 RESOURCE_NOT_FOUND`를 반환했습니다. |
| 점원 계정 삭제 | 기존 로그인 토큰으로 요청하면 `401 UNAUTHENTICATED`를 반환했습니다. |

발주 추천 설정을 저장할 때는 품목 잠금을 기다리는 동안에도 이용권이 만료되거나 환불될 수 있습니다. 그래서 품목을 잠근 뒤 이용권 상태를 다시 확인했습니다. [잠금 대기 중에 만료·환불이 확정된 경우](https://github.com/heebaek200/stockflow/pull/214) 저장 요청은 `403 ENTITLEMENT_REQUIRED`로 거절됐고 기존 설정은 유지됐습니다. 환불은 내부 결제 기록으로 재현했습니다.

### 🔑 점주가 한 브라우저에서 비밀번호를 바꾸면 다른 브라우저는?

[내 계정 관리](https://github.com/heebaek200/stockflow/pull/284)에서 닉네임 저장 응답을 받지 못하면 계정을 다시 조회해 실제 값을 확인하도록 했습니다. 비밀번호는 저장된 값을 다시 볼 수 없어 다른 절차가 필요했습니다. [리뷰](https://github.com/heebaek200/stockflow/pull/284#issuecomment-8025456512)에서 401을 받았는데도 이전 로그인을 복원하는 문제를 확인하고 변경 자체를 다시 보내지 않도록 수정했습니다.

먼저 쿠키 잠금을 풀고 인증만 갱신합니다. [변경이 확정된 상태와 응답이 끊긴 상태](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925)도 구분해 안내했습니다. 격리된 MySQL·Redis에서 새 비밀번호로 로그인이 되는지, 이전 세션은 거절되는지, 비밀번호를 바꾼 브라우저의 새 세션은 갱신되는지 검증했습니다.

### 🗂️ 계정 정보가 사라져도 남아야 하는 기록

[회원 탈퇴와 동일 이메일 재가입](https://github.com/heebaek200/stockflow/issues/286)을 제안하고 [시제품](https://github.com/heebaek200/stockflow/commit/25ff9a4f102fc05dbe6c367f6608042e307508b3)에서 로그인 계정과 업무 이력의 수명을 분리했습니다. 검토 과정에서 14개 업무 테이블의 외래 키 16개에 영향을 주고, 탈퇴한 점주의 예약 알림도 생성될 수 있다는 점이 드러났습니다.

팀은 [탈퇴를 계정 관리 PR에서 분리](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925)했습니다. 후속 DB 실험에서는 기존 점주 행에 점포를 남기면서 재가입한 계정의 소유 점포를 0곳으로 유지했습니다. 팀은 인증·화면·예약 작업의 통합 검증을 남기고 탈퇴 도입을 보류했습니다.

### 🔌 권한 검사를 공통화한 뒤 현재고 조회가 멈춘 이유

[동시 요청을 재현한 기록](https://github.com/heebaek200/stockflow/pull/214#issuecomment-7828699968)을 보면 업무 조회가 DB 연결 5개를 먼저 차지하고 각 요청이 권한 검사용 연결을 하나씩 더 기다렸습니다. 첫 연결을 얻지 못한 15건까지 더해 **20건이 모두 대기**했습니다.

품목 목록·상세·현재고·변동 이력 조회에서 권한 검사가 끝나면 연결을 반환하고, 허용된 점포 ID를 별도 조회 서비스에 넘겨 트랜잭션을 열었습니다. [리뷰어의 재측정](https://github.com/heebaek200/stockflow/pull/214#pullrequestreview-6405321353)에서 같은 연결 수로 20건이 모두 성공했습니다. 요청 시작 250ms 뒤 연결 대기 건수도 20건에서 0건으로 줄었습니다.

### 🚪 잘못된 요청에 먼저 돌려줄 오류 구분

로그인처럼 공개된 주소에 잘못된 HTTP 메서드로 요청했을 때, 함께 넘어온 인증 헤더 때문에 로그인 오류부터 보이면 호출자가 무엇을 고쳐야 할지 알기 어렵습니다. [공개 경로의 메서드 오류](https://github.com/heebaek200/stockflow/pull/91)는 Spring MVC에서 처리해 `405 METHOD_NOT_ALLOWED`와 허용한 메서드 목록을 함께 반환했습니다. 보호된 경로는 기존 인증 검사를 먼저 거치게 했습니다. 테스트에서도 같은 메서드 오류에 대해 공개 경로와 보호 경로의 응답 순서를 나눠 확인했습니다.

### 🧾 실사 충돌의 문의 번호를 언제까지 보여 줄까?

[오류 안내 피드백](https://github.com/heebaek200/stockflow/issues/238)을 반영해 입력 폼에 수정 방법을 먼저 표시하고 서버가 `traceId`를 보냈을 때만 **문의용 상세**에서 전체 ID를 볼 수 있게 했습니다. 점포명을 비워 둔 경우처럼 요청을 보내기 전에 발견한 오류에는 상세를 붙이지 않았습니다.

재고 실사 중 충돌이 발생하면 수량을 고치거나 재고를 다시 조회해도 첫 충돌에 대한 문의가 필요할 수 있습니다. [자동 회귀 테스트](https://github.com/heebaek200/stockflow/pull/275)로 수량을 수정해도 충돌을 해소할 때까지 ID가 남고, 두 번째 충돌이 발생하면 새 ID로 바뀌는지 확인했습니다.

### 📄 목록 API와 화면이 같은 페이지 범위를 사용하도록

[점포 목록 리뷰](https://github.com/heebaek200/stockflow/pull/102#issuecomment-7473567563)에서 페이지 번호가 정수 범위 안에 있어도 페이지 크기를 곱하면 조회 시작 위치가 한도를 넘을 수 있음을 확인했습니다. 팀장이 [공통 명세](https://github.com/heebaek200/stockflow/pull/108)를 정리한 뒤 저는 [목록 API 15개](https://github.com/heebaek200/stockflow/pull/206)에 [공통 검사](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/_core/pagination/PaginationRequest.java)를 적용했습니다. 숫자가 아닌 입력과 숫자이지만 허용 범위를 넘는 입력을 구분하기 위해 형식과 범위를 검사한 뒤 정수로 변환했습니다.

[화면에도 같은 상한을 적용](https://github.com/heebaek200/stockflow/pull/206#issuecomment-7799572918)해 서버가 받을 수 있는 마지막 페이지에서 다음 버튼을 비활성화했습니다. [결제 이력 모의 응답](https://github.com/heebaek200/stockflow/pull/206#issuecomment-7800412716)에서 한 페이지에 20건씩 표시할 때 전체가 429,496,740건이든 그보다 한 건 많든 마지막으로 열 수 있는 페이지는 21,474,837번째였습니다. 전체 건수는 서버 응답 그대로 표시하고 조회 범위를 넘는 요청은 막았습니다.

### 🧰 여러 기능에 걸친 변경을 따로 검증한 방법

[점포 접근 검사와 페이지 조회 작업을 마친 뒤](https://github.com/heebaek200/stockflow/discussions/217#discussioncomment-20510261)에는 [팀의 Java 타입 선언 규칙](https://github.com/heebaek200/stockflow/issues/215)을 운영 코드와 테스트에 적용했습니다. 여러 기능의 코드를 한꺼번에 건드리는 만큼 [타입 선언만 바꾸는 PR](https://github.com/heebaek200/stockflow/pull/216)로 분리했습니다. 컬렉션의 원소 타입과 맵의 키·값 타입을 명시하고, 기존 업무 로직과 테스트의 기대값이 유지됐는지 변경 내역과 격리 환경 빌드로 확인했습니다.

## 🤝 코드 리뷰와 교차 검증

### 🔍 점원에게 실입고 정정 권한이 없어도 새 입고를 등록할 수 있을까?

[계정·인증을 수동 테스트](https://github.com/heebaek200/stockflow/pull/219)할 때 점포별 권한이 저장되는 것까지 확인했지만, 실제 입고 화면에서 그 권한을 어떻게 적용하는지는 확인하지 못했습니다. 이후 [정정 권한이 없는 점원이 입고를 저장한 사례](https://github.com/heebaek200/stockflow/issues/234)를 보고 처음에는 정정에 성공한 것으로 해석했습니다.

다시 확인하니 DB에는 [신규 입고 기록만 한 건 있었고 연결된 정정 기록은 없었습니다.](https://github.com/heebaek200/stockflow/pull/267) 점원에게 별도 권한이 필요한 동작은 이미 받은 수량을 고치는 일이었습니다. 그래서 권한 로직을 유지하고, 격리 환경에서 점원의 정정 권한만 바꿔 같은 순서로 저장하는 테스트를 추가했습니다.

| 점원의 작업 | 정정 권한 없음 | 정정 권한 있음 |
|---|---|---|
| 신규 입고 5개를 등록한 뒤 실사 수량을 7개로 저장 | 두 요청 모두 성공, 현재고 7개 | 두 요청 모두 성공, 현재고 7개 |
| 최초 입고 수량을 5개에서 4개로 정정 | `403`으로 거절, 현재고 7개와 기존 이력 유지 | 최초 5개를 보존하고 유효 수량 4개, 현재고 6개로 변경 |

공유 데모에서는 두 점원의 배정 상태까지 확인했습니다. 표의 실제 저장 결과는 별도 MySQL·Redis 환경에서 확인한 값입니다.

### 🧪 재고 검증에서 예약 작업의 실행 시점 통제

[재고 통합 테스트](https://github.com/heebaek200/stockflow/issues/189)가 데이터를 정리하는 중에 예약 작업이 새 알림을 만들면, 그 알림이 아직 품목을 참조하고 있어 품목을 지울 수 없었습니다. 저는 [CI 환경에서만 예약 작업의 자동 실행을 끄고](https://github.com/heebaek200/stockflow/pull/190) 테스트가 필요한 시점에 재알림을 직접 실행하도록 했습니다. 재고를 11개에서 4개로 줄여 부족 알림이 한 건 생기는지, 정리 후 품목·현재고·알림이 모두 0건인지 확인했습니다. 같은 날 두 번 실행해도 알림이 한 건만 남는 조건도 그대로 검증했습니다.

### 🧾 다른 팀원이 맡은 화면과 거래 검증

| 검증 대상 | 직접 확인한 조건과 결과 |
|---|---|
| [공통 UI 리뷰](https://github.com/heebaek200/stockflow/pull/209#issuecomment-7827113287) | [heebaek200](heebaek200.md)의 화면 개편을 Chrome 모의 응답 환경에서 검증했습니다. 320·390·768·1024·1440px에서 테마 전환, 입력값 유지와 키보드 포커스를 확인했습니다. 환불 확인창을 취소하거나 `Esc`로 닫으면 요청이 전송되지 않았습니다. |
| [거래처·발주 QA](https://github.com/heebaek200/stockflow/pull/224) | [발주 기록](https://github.com/heebaek200/stockflow/pull/149)과 실입고가 분리되는지 확인했습니다. 레몬 파운드를 50개 발주하고 100개로 수정한 뒤 삭제하자 [월간 실제 발주량](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/purchase.md)은 154 → 204 → 254 → 154개로 바뀌었고 현재고는 계속 54개였습니다. 다품목 저장 도중 실패하는 상황은 재현하지 못했습니다. |
| [결제·이용권 QA](https://github.com/heebaek200/stockflow/pull/240) | [yunah111111](yunah111111.md)이 구현한 결제 화면에서 토스페이 테스트 채널로 연장분을 환불했습니다. [화면의 만료일](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/billing.md)이 2027년 2월 20일에서 1월 21일로 돌아왔습니다. 해당 시연에서 결제·이용권·환불 DB 기록은 대조하지 않았습니다. |
| [계정 UUID 검증](https://github.com/heebaek200/stockflow/pull/280#pullrequestreview-6491637487) | Redis에 세션이 있는 상태에서 계정을 삭제하고 같은 ID로 다시 만들었습니다. 이전 세션의 접근과 갱신은 거절되고 새 계정 로그인은 성공했습니다. |
| [점포 등록 리뷰](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8134432704) | 408과 점포 ID가 없는 201을 모의 응답으로 보내 두 오류를 재현했습니다. [수정 후](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8135224898) 입력값과 목록 링크가 유지됐고 202 응답에 관한 남은 예외도 기록했습니다. |

[수동 테스트에서 제안한 세 가지 변경](../troubleshooting/README.md#qa-deferred-proposals)도 팀과 검토했습니다. 아이콘 선택은 저장·표시 범위가 넓었고, 과거 추천은 기존 검색으로 찾을 수 있었습니다. 한글 ID는 구체적인 불편이 드러나지 않아 기존 사용자의 로그인 호환성을 유지했습니다.

### 📦 서버에는 입고가 저장됐지만 브라우저가 응답을 받지 못했을 때

[첫 수동 테스트에서 보류한 두 시나리오](https://github.com/heebaek200/stockflow/issues/242)를 이어받아 격리된 MySQL·Redis 환경에서 확인했습니다. 마지막 재고 1개를 동시에 두 번 판매하자 한 요청만 성공했고 DB에는 판매 1건과 현재고 0개가 남았습니다.

실입고에서는 [a67286268-oss의 재확인 기능](https://github.com/heebaek200/stockflow/pull/161)을 실제 서버와 Edge 브라우저로 검증했습니다. 재고가 0개인 품목에 3개를 입고하고 서버가 저장에 성공한 직후 프록시에서 응답 본문만 끊었습니다. 화면에서 **같은 요청 다시 확인**을 누르자 최초 요청 번호와 입력값이 다시 전송됐고 서버는 기존 입고 ID를 반환했습니다. [응답이 끊긴 직후와 재확인 뒤 모두 입고·상세·재고 변동은 각각 1건, 현재고는 3개](https://github.com/heebaek200/stockflow/pull/270)였습니다.

## 🧪 회고 · 순차 실행에서 보이지 않았던 문제

권한 검사는 한 건씩 실행하면 모두 통과했고, 한 점포에서만 재알림을 확인하면 다른 점포의 누락을 놓치기 쉬웠습니다. 두 경우 모두 **여러 요청이 같은 자원을 기다리는 시점**을 맞춘 뒤에야 문제가 드러났습니다. 다음 검증 과제는 여러 점포의 예약 시각에 출고 요청이 몰릴 때 DB 연결 대기와 알림 누락이 함께 발생하는지 확인하는 일입니다.

### 💬 동시 요청과 화면 로딩에 관한 질문

- [권한 검사와 업무 조회의 순서를 바꾸면 DB 연결 대기가 어떻게 달라지나요?](../troubleshooting/README.md#case-authorization-pool)
- [한 점포에서 일어난 교착이 다음 점포의 재알림까지 막은 이유는 무엇인가요?](../troubleshooting/README.md#case-reminder-deadlock)
- [3D 모델이 늦게 도착해도 사용자가 먼저 선택한 점포를 어떻게 유지하나요?](../troubleshooting/README.md#case-store-selection)
