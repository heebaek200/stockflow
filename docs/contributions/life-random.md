<a id="member-life-random"></a>

# 👤 life-random · StockFlow 포트폴리오

[GitHub](https://github.com/life-random) · [목차](#contents) · [사례 15건](#toc-life-random) · [전체 사례](../troubleshooting/README.md#case-index) · [서비스 소개](../index.md)

**현재고를 한 건씩 조회하면 모두 성공하는데, 동시에 조회하면 왜 DB 연결이 바닥날까요?** 여러 업무의 점포 접근 검사를 공통화한 뒤 생긴 문제를 DB 연결이 부족한 조건에서 추적했습니다.

서버에서는 점포 권한 검사와 재고 알림 생성·메일 발송을, 화면에서는 [3D 점포 선택과 키보드 조작](#case-store-selection), 첫 설정과 헤더 알림을 맡았습니다.

<a id="highlights"></a>

## 🎯 대표 성과

| 🔐 [동시 조회 중 DB 연결 고갈 해소](#case-authorization-pool) | 🏪 [3D 점포 선택과 정보창 분리](#case-store-focus-panel) |
| :--- | :--- |
| 권한 검사를 마친 뒤 업무 트랜잭션을 시작하도록 바꿨습니다. 리뷰어가 DB 연결 5개로 현재고 20건을 다시 동시 조회한 결과, **실패가 18건에서 0건으로** 줄었습니다. | 여섯 점포씩 보여 주는 3D 화면에서 정보창이 건물을 가렸습니다. 정보창을 장면 아래로 옮기고 확대 중에는 스와이프와 화살표로 이동하게 했습니다. **화면 크기 7종**에서 선택한 매장과 실제 진입한 매장이 일치했습니다. |

<a id="contents"></a>

## 🗂️ 포트폴리오 목차

| 🎯 [대표 성과](#highlights) · 🧩 [담당 영역과 구현](#implementation) | 🤝 협업과 검증 |
| :--- | :--- |
| [점포 선택과 첫 설정](#stores) · [재고 알림과 메일](#notifications) · [점포 권한과 계정 관리](#authorization) | [코드 리뷰와 교차 검증](#review) · [회고](#retrospective) · [주요 질문](#questions) · [구현 PR과 검증 근거](#evidence) |

<a id="toc-life-random"></a>

### 🧰 life-random · 사례 목차 15건

[🛠️ 트러블슈팅 10건](#troubleshooting)　·　[🧭 기술적 의사 결정 5건](#decisions)

| 🏪 점포 선택과 첫 설정 | 🔐 점주 계정과 공통 인가 |
| :--- | :--- |
| 🧭 [3D 로딩 중 첫 방향키와 선택한 점포 유지](#case-store-selection)<br><br>🛠️ [점포 등록 성공 후 다시 눌리는 등록 버튼](#case-store-create)<br><br>🛠️ [3D 점포를 가리던 정보창과 로딩 중 초점](#case-store-focus-panel)<br><br>🧭 [재고 0개 입력과 미입력을 구분한 완료 기준](#case-onboarding-zero-stock)<br><br>🧭 [탈퇴 뒤에도 점포 소유 기록을 보존하는 방법 검토](#case-withdrawal-scope) | 🛠️ [동시 조회 20건 중 실패 18건 → 0건](#case-authorization-pool)<br><br>🧭 [품목 잠금을 기다리는 사이 환불된 이용권](#case-entitlement-after-lock)<br><br>🛠️ [로그인 주소에서 인증 오류와 메서드 오류 구분](#case-public-auth-method)<br><br>🛠️ [비밀번호 변경 중 401과 응답 유실 구분](#case-owner-password-recovery) |

| 🔔 재고 알림과 메일 | 🔄 동시성 및 자동 테스트 |
| :--- | :--- |
| 🧭 [재고 저장과 메일 접수의 성공 기준 분리](#case-notification-delivery)<br><br>🛠️ [알림창을 닫은 뒤 일어난 점포 이동 차단](#case-notification-navigation)<br><br>🛠️ [이용권 만료 후에도 작성한 알림 기준 보존](#case-expired-item-draft) | 🛠️ [한 매장의 출고가 막은 다음 매장 재알림](#case-reminder-deadlock)<br><br>🛠️ [다른 점포의 출고끼리도 교착이 생긴 이유](#case-cross-store-lock)<br><br>🛠️ [CI에서 삭제한 알림을 되살린 예약 작업](#case-ci-scheduling) |

📎 [수동 테스트에서 제안하고 보류한 개선 3건](#qa-deferred-proposals)

<a id="implementation"></a>

## 🧩 담당 영역과 구현

<a id="stores"></a>

### 🏪 점포를 고르는 방법과 업무 화면을 여는 절차 분리

#### 🎛️ 3D 모델이 보이기 전에도 선택할 수 있도록

[기술 검증 과제](https://github.com/heebaek200/stockflow/issues/11)에서 먼저 확인한 것은 점포를 고르는 데 3D 렌더링이 꼭 필요한지였습니다. [가상 점포 7곳을 배치한 독립 샘플](https://github.com/heebaek200/stockflow/pull/152)에서 마우스·터치·키보드가 같은 점포 ID를 전달하는지 확인하고, 일반 목록을 조작할 수 있는 시점과 첫 3D 화면이 그려지는 시점을 따로 측정했습니다.

| Chrome에서 확인한 환경 | 목록 선택 가능 | 첫 3D 화면 표시 |
|---|---:|---:|
| 데스크톱 1280 × 720 | 140ms | 309ms |
| 모바일 크기 에뮬레이션 363 × 816 | 79ms | 162ms |

[한 브라우저 세션에서 측정한 샘플 결과](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/technical-validation/threejs-store-selection.md)입니다. 두 환경 모두 3D 화면이 나타나기 전에 목록을 조작할 수 있었습니다. 실제 서비스에는 [3D 장면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/components/three/ThreeStorePicker.jsx)과 일반 카드를 함께 두고, 점포를 선택하는 동작과 여는 동작을 분리했습니다. Three.js를 불러오지 못하거나 WebGL을 사용할 수 없어도 점주는 카드로, 점원은 업무 메뉴로 진입할 수 있습니다.

[팀장의 수동 테스트](https://github.com/heebaek200/stockflow/pull/218)에서 키보드로 점포를 고르려면 먼저 `Tab`을 눌러 3D 영역으로 이동해야 한다는 [피드백](https://github.com/heebaek200/stockflow/issues/228)이 나왔습니다. 다른 버튼이나 입력란에 포커스가 없으면 첫 방향키를 바로 처리하고, 장면 로딩이 끝날 때 이미 선택한 점포를 모델에 반영했습니다. [Chrome 1440px와 390px에서 모듈 응답을 지연](https://github.com/heebaek200/stockflow/pull/251)시켰을 때 **오른쪽 방향키 한 번으로 두 번째 카드가 선택**됐고, 로딩 후 `Enter`와 `Space`로 같은 점포에 진입했습니다.

[점포 선택 화면을 개편](https://github.com/heebaek200/stockflow/discussions/290#discussioncomment-20824563)하면서 한 판에 여섯 매장을 배치했습니다. 점주는 전체 보기에서 건물을 누르고, 확대 보기에서는 좌우로 넘겨 매장을 바꿀 수 있습니다. [정보창을 3D 영역과 분리](#case-store-focus-panel)해 점포를 열기 전에 동네와 재고 부족 품목 수를 확인할 수 있게 했습니다.

[테마 전환 위치를 헤더로 통일](https://github.com/heebaek200/stockflow/pull/279)할 때 상세 창의 중복 선택기와 전용 스타일을 제거했습니다. [리뷰어](https://github.com/heebaek200/stockflow/pull/279#issuecomment-8016729585)는 320·390·1440px에서 두 테마의 적용과 닫기 버튼 위치, 창을 닫은 뒤 원래 버튼으로 포커스가 돌아오는지 확인했습니다.

#### 📋 초기 재고가 0개인 매장도 첫 설정을 마칠 수 있을까?

초기 재고를 아직 입력하지 않은 경우와 점주가 직접 0개를 입력한 경우는 화면에서 구분해야 합니다. [점포 등록](https://github.com/heebaek200/stockflow/pull/102)과 [첫 설정 진행 상태 API](https://github.com/heebaek200/stockflow/pull/148)를 연결하고, 점포별로 점포 등록, 품목 등록, 초기 재고 입력, 추천 설정 확인, 알림 설정 확인의 **최초 완료 시각**을 기록했습니다. 초기 재고는 수량이 0이어도 저장에 성공하면 완료로 처리했습니다.

[점포 전환 화면](https://github.com/heebaek200/stockflow/pull/127)과 [첫 설정 체크리스트](https://github.com/heebaek200/stockflow/pull/150)를 연결할 때는 카드의 직접 이동 링크로 새 탭을 열면 진행 상태 확인을 건너뛸 수 있다는 [리뷰](https://github.com/heebaek200/stockflow/pull/158#issuecomment-7685560997)를 받았습니다. 카드와 3D 화면이 같은 [점포 열기 함수](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/storeSelectionNavigation.js)를 호출하도록 바꿨습니다.

| 서버에서 확인한 상태 | 점포를 열었을 때의 동작 |
|---|---|
| 점주의 소유 점포 중 한 곳에서 첫 설정을 마침 | [다른 점포도 곧바로 대시보드로 이동](https://github.com/heebaek200/stockflow/blob/a2dd0ae47a4693f2e0ae6ea0d752a7855e002f15/frontend/test/storeSelectionNavigation.test.js)합니다. |
| 계정의 첫 설정이 끝나지 않았고 선택한 점포의 다섯 단계가 모두 완료됨 | 선택한 점포를 기록하고 대시보드로 이동합니다. |
| 계정과 선택한 점포에 미완료 단계가 있음 | 선택을 기록하고 [첫 설정 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/StoreOnboardingGuidePage.jsx)에서 남은 단계를 이어 갑니다. |
| 조회 실패 또는 다른 점포의 응답 | 기존 선택 기록과 현재 화면을 유지합니다. |

[화면 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/storeSelectionNavigation.test.js)로 성공·실패 시 이동을 확인했습니다. [점포 운영 교차 검증](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/store.md)에서는 팀장이 초기 재고 0개를 저장한 뒤 다시 로그인해 첫 결제 전 점포의 세 단계와 별도 점포의 다섯 단계가 각각 유지되는 것을 확인했습니다.

[🔎 3D 로딩 중 첫 방향키와 선택한 점포 유지](#case-store-selection) · [↑ 포트폴리오 목차](#contents)

<a id="notifications"></a>

### 🔔 출고와 예약 재알림이 같은 시각에 겹칠 때

[재고·이용권 알림](https://github.com/heebaek200/stockflow/issues/64)에서는 품목이 부족·과잉 상태에 들어가면 즉시 알리고 상태가 이어지면 다음 날부터 점포가 정한 시각에 다시 알립니다. 예약 대상을 조회한 뒤 실제로 알림을 만들기까지 입고가 끝나거나 점주가 이메일 수신을 끌 수 있습니다. 그래서 [재알림 처리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/StockAlertProcessor.java)에서 점포, 품목, 현재고 순으로 잠근 뒤 **최신 수량과 수신 설정을 다시 확인**했습니다.

[팀장이 MySQL에서 재현한 사례](https://github.com/heebaek200/stockflow/pull/169#issuecomment-7726180669)에서는 A점포의 출고와 예약 작업이 서로의 잠금을 기다리면서 뒤이어 처리할 B점포의 알림까지 누락됐습니다. 재알림은 점포 설정을 읽기만 하므로 [예약 조회에 공유 잠금을 적용](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/store/repository/StoreRepository.java)해 출고 알림 저장에 필요한 조회와 함께 진행할 수 있게 했습니다. 설정을 변경할 때 쓰는 잠금은 유지했습니다.

두 점포 모두 전날 재고 8개로 과잉 알림을 받은 상태에서, 부족 기준을 5개 미만, 과잉 기준을 7개 초과로 두고 [같은 상황을 통합 테스트로 재현](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L208)했습니다.

| 한국 시각과 실행 조건 | A점포 | B점포 |
|---|---|---|
| 23시 59분에 A점포 4개 출고와 두 점포의 재알림을 동시에 실행 | 재고 4개, **부족 알림 1건** | 재고 8개, **과잉 재알림 1건** |
| 자정에 예약 작업 재실행 | 추가 알림 0건 | 추가 알림 0건 |

[수정과 검증 결과](https://github.com/heebaek200/stockflow/pull/169#issuecomment-7727722069)에서 A점포의 출고 후 수량과 B점포의 과잉 상태가 각각 알림에 반영됐습니다. 자정은 다음 날의 예약 시각인 23시 59분 전이므로 두 점포 모두 재알림을 보내지 않았습니다.

#### 📬 업무 저장과 이메일 발송을 분리한 이유

재고 저장이 취소됐는데 메일이 먼저 도착하면 점주는 실제로 부족하지 않은 품목을 발주할 수 있습니다. 반대로 메일 서버가 응답하지 않았다는 이유로 이미 저장된 출고가 실패한 것처럼 보이면 점원이 재시도할 수 있습니다.

1. **저장 확정** — 재고 변동과 알림을 함께 저장하고, [트랜잭션이 커밋된 뒤](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/NotificationEmailListener.java)에만 이메일 발송을 시작했습니다.
2. **발송 대상 확인** — 커밋 직후 실행과 예약 복구 작업이 겹쳐도 [발송 시도 횟수를 먼저 갱신한 작업](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/EmailDeliveryStateService.java)만 메일을 보내도록 했습니다. 복구 작업은 한 번도 발송을 시도하지 않은 대기 건만 처리합니다.
3. **결과 확인** — [두 발송 경로를 동시에 실행한 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L469)에서 발송 호출이 한 번만 발생했습니다. [이미 발송을 시도했으나 접수 여부가 불분명한 건](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L455)은 중복 수신을 피하기 위해 자동으로 다시 보내지 않았습니다.

[이용권 만료 알림과 메일 발송 PR](https://github.com/heebaek200/stockflow/pull/169)에서는 점주의 최종 이용권 만료일을 기준으로 7일·3일·1일 전에 알림을 만들고, Mailpit으로 재고 부족 메일의 수신과 점주·점포 표시를 확인했습니다. 이후 [메일에 알림 시점의 품목과 수량을 표시한 개선](https://github.com/heebaek200/stockflow/pull/254)은 heebaek200이 담당했습니다.

#### 🛎️ 알림 패널을 닫았는데 뒤늦게 다른 매장으로 이동한다면?

[a67286268-oss](a67286268-oss.md)가 구현한 [점포별 알림 설정 API](https://github.com/heebaek200/stockflow/pull/123)와 [알림 조회·읽음 API](https://github.com/heebaek200/stockflow/pull/105)를 [설정 화면](https://github.com/heebaek200/stockflow/pull/195)과 [헤더 알림](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/components/layout/HeaderNotifications.jsx)에 연결했습니다. 알림을 누른 직후 패널을 닫으면 점포 이동은 취소해야 하지만, 서버에서 이미 읽음 처리가 끝났다면 화면의 미열람 수는 줄어야 합니다. 그래서 두 요청의 응답을 따로 처리했습니다.

- **점포 이동** — `Esc`, 바깥 클릭, 종 아이콘 재클릭으로 패널을 닫으면 대기 중인 이동을 취소했습니다. 세 경우 모두 [늦은 응답이 도착해도 이동 호출은 0회](https://github.com/heebaek200/stockflow/pull/199#issuecomment-7791665809)였고 기존 점포가 유지됐습니다.
- **읽음 처리** — 이미 보낸 읽음 요청이 성공하면 패널을 닫은 뒤에도 [미열람 배지를 갱신](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/headerNotifications.test.js#L333)했습니다. [리뷰어가 실제 API로 확인](https://github.com/heebaek200/stockflow/pull/199#issuecomment-7764291977)했을 때 두 번째 페이지에서 한 건을 읽자 전체 미열람 수가 23건에서 22건으로 줄었습니다.
- **품목명 조회** — 이름을 확인한 항목부터 표시하고 성공했거나 진행 중인 요청은 재사용했습니다. 재고 알림 19건 중 한 건의 응답을 지연해도 다른 이름들이 먼저 표시됐고 다시 열어도 품목 요청은 총 19회였습니다.

설정 화면에서도 저장한 값과 작성 중인 값을 구분했습니다. [품목 기준을 편집하던 중 이용권이 만료되는 경우](https://github.com/heebaek200/stockflow/pull/195#issuecomment-7761717962)에는 상세 화면에 마지막 저장값을, 열린 폼에는 방금 입력한 값을 유지했습니다. 변경과 저장은 막되 점주가 입력 내용을 확인하고 폼을 닫을 수 있게 했습니다.

[다른 매장의 제목을 눌렀을 때의 자동 읽음](yunah111111.md#case-notification-read-switch)은 이후 yunah111111이 보완했습니다. 접근 확인과 읽음 요청을 마친 뒤 점포를 전환해 이동 중에 읽음 요청이 취소되는 문제를 해결했습니다.

[🔎 한 매장의 출고가 막은 다음 매장 재알림](#case-reminder-deadlock) · [↑ 포트폴리오 목차](#contents)

<a id="authorization"></a>

### 🔐 여러 기능이 같은 점포 접근 기준을 사용하도록

점원이 대시보드 조회 권한만 잃은 경우와 해당 점포에서 배정이 해제된 경우에는 사용할 수 있는 기능이 다릅니다. [JinwooLeeDev가 구현한 점원 배정과 개별 권한 관리](https://github.com/heebaek200/stockflow/pull/117)를 바탕으로 [점포 접근 검사](https://github.com/heebaek200/stockflow/issues/134)를 정리했습니다. 당시 [REST API 101개 경로를 대조](https://github.com/heebaek200/stockflow/pull/214)해 22개는 검사를 공통화하고, 35개는 기존 공통 검사를 유지했습니다. 거래처처럼 점주 계정 단위로 관리하는 기능을 포함한 나머지 44개는 각각의 소유 범위와 역할 검사를 유지했습니다.

화면에서는 [배정 점포가 7인 점원이 8번 점포 주소를 직접 연 경우](https://github.com/heebaek200/stockflow/pull/158)에 접근 거절을 표시하고 7번 점포의 업무 메뉴만 제공했습니다. 서버에서는 [현재 배정과 요청별 권한](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/service/StoreAuthorization.java)을 확인하고 [기존 로그인 토큰으로 권한 변경을 검증](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/account/StoreAuthorizationIntegrationTest.java)했습니다.

| 변경한 조건 | 요청과 결과 |
|---|---|
| 대시보드 조회 또는 실입고 정정 권한 회수 | 회수한 업무 요청에 `403 ACCESS_DENIED`를 반환했습니다. |
| 점포 배정 회수 | 품목 목록·상세·현재고·변동 이력 조회에서 기존 계약대로 `404 RESOURCE_NOT_FOUND`를 반환했습니다. |
| 점원 계정 삭제 | 기존 로그인 토큰으로 요청하면 `401 UNAUTHENTICATED`를 반환했습니다. |

발주 추천 설정을 저장할 때는 품목 잠금을 기다리는 동안에도 이용권이 만료되거나 환불될 수 있습니다. 그래서 품목을 잠근 뒤 이용권 상태를 다시 확인했습니다. [잠금 대기 중에 만료·환불이 확정된 경우](https://github.com/heebaek200/stockflow/pull/214) 저장 요청은 `403 ENTITLEMENT_REQUIRED`로 거절됐고 기존 설정은 유지됐습니다. 환불은 내부 결제 기록으로 재현했습니다.

#### 🔑 점주가 한 브라우저에서 비밀번호를 바꾸면 다른 브라우저는?

[내 계정 관리](https://github.com/heebaek200/stockflow/pull/284)에서 닉네임 저장 응답을 받지 못하면 계정을 다시 조회해 실제 값을 확인하도록 했습니다. 비밀번호는 저장된 값을 다시 볼 수 없어 다른 절차가 필요했습니다. [리뷰](https://github.com/heebaek200/stockflow/pull/284#issuecomment-8025456512)에서 401을 받았는데도 이전 로그인을 복원하는 문제를 확인하고 변경 자체를 다시 보내지 않도록 수정했습니다.

먼저 쿠키 잠금을 풀고 인증만 갱신합니다. [변경이 확정된 상태와 응답이 끊긴 상태](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925)도 구분해 안내했습니다. 격리된 MySQL·Redis에서 새 비밀번호로 로그인이 되는지, 이전 세션은 거절되는지, 비밀번호를 바꾼 브라우저의 새 세션은 갱신되는지 검증했습니다.

#### 🗂️ 계정 정보가 사라져도 남아야 하는 기록

[회원 탈퇴와 동일 이메일 재가입](https://github.com/heebaek200/stockflow/issues/286)을 제안하고 [시제품](https://github.com/heebaek200/stockflow/commit/25ff9a4f102fc05dbe6c367f6608042e307508b3)에서 로그인 계정과 업무 이력의 수명을 분리했습니다. 검토 과정에서 14개 업무 테이블의 외래 키 16개에 영향을 주고, 탈퇴한 점주의 예약 알림도 생성될 수 있다는 점이 드러났습니다.

팀은 [탈퇴를 계정 관리 PR에서 분리](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925)했습니다. 후속 DB 실험에서는 기존 점주 행에 점포를 남기면서 재가입한 계정의 소유 점포를 0곳으로 유지했습니다. 팀은 인증·화면·예약 작업의 통합 검증을 남기고 탈퇴 도입을 보류했습니다.

#### 🔌 권한 검사를 공통화한 뒤 현재고 조회가 멈춘 이유

[동시 요청을 재현한 기록](https://github.com/heebaek200/stockflow/pull/214#issuecomment-7828699968)을 보면 업무 조회가 DB 연결 5개를 먼저 차지하고 각 요청이 권한 검사용 연결을 하나씩 더 기다렸습니다. 첫 연결을 얻지 못한 15건까지 더해 **20건이 모두 대기**했습니다.

품목 목록·상세·현재고·변동 이력 조회에서 권한 검사가 끝나면 연결을 반환하고, 허용된 점포 ID를 별도 조회 서비스에 넘겨 트랜잭션을 열었습니다. [리뷰어의 재측정](https://github.com/heebaek200/stockflow/pull/214#pullrequestreview-6405321353)에서 같은 연결 수로 20건이 모두 성공했습니다. 요청 시작 250ms 뒤 연결 대기 건수도 20건에서 0건으로 줄었습니다.

#### 🚪 잘못된 요청에 먼저 돌려줄 오류 구분

로그인처럼 공개된 주소에 잘못된 HTTP 메서드로 요청했을 때, 함께 넘어온 인증 헤더 때문에 로그인 오류부터 보이면 호출자가 무엇을 고쳐야 할지 알기 어렵습니다. [공개 경로의 메서드 오류](https://github.com/heebaek200/stockflow/pull/91)는 Spring MVC에서 처리해 `405 METHOD_NOT_ALLOWED`와 허용한 메서드 목록을 함께 반환했습니다. 보호된 경로는 기존 인증 검사를 먼저 거치게 했습니다. 테스트에서도 같은 메서드 오류에 대해 공개 경로와 보호 경로의 응답 순서를 나눠 확인했습니다.

#### 🧾 실사 충돌의 문의 번호를 언제까지 보여 줄까?

[오류 안내 피드백](https://github.com/heebaek200/stockflow/issues/238)을 반영해 입력 폼에 수정 방법을 먼저 표시하고 서버가 `traceId`를 보냈을 때만 **문의용 상세**에서 전체 ID를 볼 수 있게 했습니다. 점포명을 비워 둔 경우처럼 요청을 보내기 전에 발견한 오류에는 상세를 붙이지 않았습니다.

재고 실사 중 충돌이 발생하면 수량을 고치거나 재고를 다시 조회해도 첫 충돌에 대한 문의가 필요할 수 있습니다. [자동 회귀 테스트](https://github.com/heebaek200/stockflow/pull/275)로 수량을 수정해도 충돌을 해소할 때까지 ID가 남고, 두 번째 충돌이 발생하면 새 ID로 바뀌는지 확인했습니다.

#### 📄 목록 API와 화면이 같은 페이지 범위를 사용하도록

[점포 목록 리뷰](https://github.com/heebaek200/stockflow/pull/102#issuecomment-7473567563)에서 페이지 번호가 정수 범위 안에 있어도 페이지 크기를 곱하면 조회 시작 위치가 한도를 넘을 수 있음을 확인했습니다. 팀장이 [공통 명세](https://github.com/heebaek200/stockflow/pull/108)를 정리한 뒤 저는 [목록 API 15개](https://github.com/heebaek200/stockflow/pull/206)에 [공통 검사](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/_core/pagination/PaginationRequest.java)를 적용했습니다. 숫자가 아닌 입력과 숫자이지만 허용 범위를 넘는 입력을 구분하기 위해 형식과 범위를 검사한 뒤 정수로 변환했습니다.

[화면에도 같은 상한을 적용](https://github.com/heebaek200/stockflow/pull/206#issuecomment-7799572918)해 서버가 받을 수 있는 마지막 페이지에서 다음 버튼을 비활성화했습니다. [결제 이력 모의 응답](https://github.com/heebaek200/stockflow/pull/206#issuecomment-7800412716)에서 한 페이지에 20건씩 표시할 때 전체가 429,496,740건이든 그보다 한 건 많든 마지막으로 열 수 있는 페이지는 21,474,837번째였습니다. 전체 건수는 서버 응답 그대로 표시하고 조회 범위를 넘는 요청은 막았습니다.

#### 🧰 여러 기능에 걸친 변경을 따로 검증한 방법

[점포 접근 검사와 페이지 조회 작업을 마친 뒤](https://github.com/heebaek200/stockflow/discussions/217#discussioncomment-20510261)에는 [팀의 Java 타입 선언 규칙](https://github.com/heebaek200/stockflow/issues/215)을 운영 코드와 테스트에 적용했습니다. 여러 기능의 코드를 한꺼번에 건드리는 만큼 [타입 선언만 바꾸는 PR](https://github.com/heebaek200/stockflow/pull/216)로 분리했습니다. 컬렉션의 원소 타입과 맵의 키·값 타입을 명시하고, 기존 업무 로직과 테스트의 기대값이 유지됐는지 변경 내역과 격리 환경 빌드로 확인했습니다.

[🔎 동시 조회 20건 중 실패 18건 → 0건](#case-authorization-pool) · [↑ 포트폴리오 목차](#contents)

<a id="troubleshooting"></a>

## 🛠️ 트러블슈팅 · 10건

<a id="case-authorization-pool"></a>

### 🛠️ 공통 인가를 적용하자 현재고 동시 조회 20건 중 18건이 실패했습니다

> [**life-random**](#member-life-random) 인가·조회 트랜잭션 분리 [#214](https://github.com/heebaek200/stockflow/pull/214) · [heebaek200](heebaek200.md) MockMvc 동시 요청 재현·재측정

점주가 품목 목록을 열면 화면은 품목별로 현재고를 조회합니다. [점포 접근 검사를 공통화한 첫 구현](https://github.com/heebaek200/stockflow/pull/214)에서 서로 다른 품목 20개를 하나씩 조회할 때는 모두 성공했습니다. 이 20개를 동시에 조회하자 2건만 성공했고 나머지 18건은 약 30초를 기다린 뒤 HTTP 500을 받았습니다.

#### 🔎 요청 하나에 DB 연결 두 개가 필요했던 이유

[공통 인가 규칙](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/api-design.md#공통-인가-검사)에 따르면 점원의 배정과 권한을 회수한 직후부터 새 요청에 변경 사항을 반영해야 합니다. 그래서 `StoreAuthorization.requireInventoryRead()`는 별도 읽기 트랜잭션에서 커밋된 상태를 확인합니다.

문제는 인가를 호출한 **시점**이었습니다. 처음에는 현재고 조회용 트랜잭션을 열고 그 안에서 `REQUIRES_NEW`로 인가 검사를 시작했습니다. 바깥 트랜잭션이 잠시 멈춰도 이미 빌린 DB 연결은 풀에 돌아가지 않았습니다.

| 실행 순서 | 요청이 가진 연결 | 풀에서 빌릴 수 있는 연결 |
| --- | --- | --- |
| 요청 5개가 업무 조회를 시작 | 각자 1개씩 보유 | 0개 |
| 다섯 요청이 인가용 연결을 추가로 요청 | 업무용 5개를 쥔 채 대기 | 0개 |
| 나머지 15개도 조회 시작 | 첫 연결부터 대기 | 0개 |

[최초 재현 기록](https://github.com/heebaek200/stockflow/pull/214#issuecomment-7828699968)에서 시작 250ms 뒤 HikariCP는 사용 중인 연결 5개, 연결 대기 요청 20건을 보고했습니다. 순차 실행에서는 두 번째 연결을 빌릴 여유가 있었습니다.

#### 🛠️ 인가가 끝난 뒤 업무 조회를 시작했습니다

연결 수를 늘려도 각 요청이 하나를 쥔 채 다음 연결을 기다리는 구조는 남습니다. 반대로 인가를 기존 트랜잭션에 합치면 최신 권한을 별도로 확인한다는 계약을 지키기 어렵습니다. 두 작업이 **같은 순간에 연결을 점유할 필요가 있는지**부터 따졌습니다.

1. [InventoryService](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/inventory/service/InventoryService.java)가 업무 트랜잭션을 열기 전에 [StoreAuthorization](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/service/StoreAuthorization.java)을 호출합니다. 인가가 끝나면 해당 연결이 반환됩니다.
2. 허용된 점포 ID만 [InventoryQueryService](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/inventory/service/InventoryQueryService.java)에 넘겨 업무 조회를 시작합니다. 별도 Spring 서비스로 분리해 조회 메서드에서 트랜잭션 경계를 설정했습니다.
3. 품목 목록·상세·현재고·변동 이력 네 경로에 이 순서를 적용했습니다. 한 요청에서 여러 조회 결과를 맞춰야 하는 목록과 변동 이력은 `REPEATABLE_READ`를 유지했습니다.

#### 🧪 같은 연결 수로 다시 비교했습니다

Java 21, MySQL 8.4, Redis 7.4의 격리 환경에서 HikariCP 최대 연결 5개, 최소 유휴 연결 1개, 획득 제한 시간 30초로 맞췄습니다. 한 점주 계정에 점포 한 곳과 품목 20개를 등록하고 각각 `GET /api/stores/{storeId}/items/{itemId}/stock`을 요청했습니다. 순차 조회 후 MockMvc와 20개 작업 스레드로 같은 대상을 동시에 조회했습니다.

| [리뷰어의 재측정](https://github.com/heebaek200/stockflow/pull/214#pullrequestreview-6405321353) | 수정 전 `cc8db7d` | 수정 후 `3c8fdb1` |
| --- | ---: | ---: |
| 순차 조회 성공 | 20건 | 20건 |
| 동시 조회 성공 | 2건 | 20건 |
| 동시 조회 HTTP 500 | 18건 | **0건** |
| 시작 250ms 뒤 연결 대기 | 20건 | 0건 |
| 동시 조회 전체 완료 | 30,155ms | 263ms |

총시간에는 연결 상태를 확인하기 위한 250ms 대기가 포함됩니다. 공통화 이전 `main`은 257ms였습니다. 이번 변경으로 동시 요청이 다시 모두 성공했고, 소요 시간도 기존 수준으로 돌아왔습니다.

[동시 조회 회귀 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java#L1309)는 20개 요청의 출발 시점을 맞춘 뒤 각 응답의 상태, 품목 ID, 수량을 검사합니다. [배정 회수 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java#L1337)에서는 배정이 해제된 점원이 기존 로그인으로 네 경로에 접근하면 계약대로 404를 반환하는지 확인합니다. 현재 [품목 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/items/useItemCatalog.js)은 동시 조회를 6개로 제한합니다. 20건은 서버의 회귀 검증을 위한 부하 조건입니다.

조회 직후의 권한이 저장 시점까지 유효하다고 가정할 수는 없습니다. [저장 중 잠금 대기가 있는 경로](#case-entitlement-after-lock)에서는 품목 잠금을 얻은 뒤 이용권 상태를 확인해 대기 중의 환불까지 반영했습니다.

[↑ 사례 목차](#toc-life-random) · [점포 권한과 계정 관리](#authorization) · [포트폴리오 목차](#contents)

<a id="case-reminder-deadlock"></a>

### 🛠️ A점에서 출고했는데 B점의 재알림도 빠졌습니다

> [**life-random**](#member-life-random) 예약 재알림 잠금 수정 [#169](https://github.com/heebaek200/stockflow/pull/169) · 출고와 재알림이 겹칠 때 두 점포의 DB 기록 대조

두 점포 모두 어제 과잉 알림을 받았습니다. 오늘 재알림 시각 직전에 A점이 물건을 출고해 재고가 부족해졌습니다. B점은 여전히 과잉이었습니다. [MySQL 8.4.13에서 재현한 결과](https://github.com/heebaek200/stockflow/pull/169#issuecomment-7726180669) A점의 출고는 완료됐지만 B점에는 당일 알림이 없었습니다.

#### 🕛 자정 1분 전에 놓친 알림

[재고 알림 규칙](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/business-rules.md#알림)에 따라 부족·과잉 상태에 진입하면 즉시 알리고, 상태가 지속되면 다음 날부터 점포가 정한 시각에 다시 알립니다. 두 점포의 재고를 모두 8개, 부족 기준을 5개 미만, 과잉 기준을 7개 초과로 정했습니다. 재알림 시각은 한국 시간 23시 59분이었습니다.

A점이 4개를 출고하고 아직 커밋하기 전에 [예약 작업](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/StockAlertScheduleService.java)이 후보를 읽으면 두 점포 모두 8개로 보입니다. A점부터 처리할 때 두 작업의 잠금 순서가 엇갈렸습니다.

| 순서 | A점 출고 | 예약 재알림 |
| --- | --- | --- |
| 1 | 품목을 잠그고 재고를 8개에서 4개로 변경 | 아직 확정되지 않은 출고 전 수량으로 A·B점을 후보에 포함 |
| 2 | 부족 알림을 저장할 준비 | A점의 점포 행에 쓰기 잠금을 잡고 품목 잠금을 기다림 |
| 3 | 알림의 점포 외래키를 확인하기 위해 점포 공유 잠금을 요청 | 출고가 가진 품목 잠금을 계속 기다림 |

두 작업이 상대가 쥔 잠금을 기다리는 교착이 생겼습니다. 이 실행에서 MySQL은 예약 작업을 롤백했고, 후보 순회가 B점에 도달하기 전에 끝났습니다. 다음 실행은 이미 자정이었습니다. 새 영업일의 23시 59분까지는 예약 시각이 오지 않아 B점의 전날 알림을 만회할 수 없었습니다.

#### 🔧 읽기 전용 경로의 잠금을 바꿨습니다

예약 작업은 점포의 발송 시각과 수신 설정을 읽습니다. 처리 도중 설정이 바뀌면 안 되지만 다른 작업이 같은 점포를 참조하는 것은 허용할 수 있습니다.

- [StoreRepository](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/store/repository/StoreRepository.java)의 재알림 전용 조회에 공유 잠금 `PESSIMISTIC_READ`를 적용했습니다. 출고가 외래키를 확인할 때 필요한 공유 잠금과 양립합니다. 설정을 변경하는 경로에는 쓰기 잠금을 유지했습니다.
- [StockAlertProcessor](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/StockAlertProcessor.java)는 점포·품목·현재고 순서로 잠근 뒤 판정합니다. 출고가 끝나면 A점의 최신 재고 4개를 읽으므로 처음 후보를 찾을 때의 과잉 상태로 알리지 않습니다.
- [NotificationCreationService](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/NotificationCreationService.java)는 점포·품목·알림 종류·한국 영업일을 조합한 키를 확인합니다. 출고 때 이미 생성한 당일 부족 알림은 다시 만들지 않습니다.

#### 🧪 출고와 재알림이 겹치는 순간을 고정했습니다

[회귀 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L208)에서는 전날 두 점포에 과잉 알림을 만든 뒤 시계를 다음 날 23시 59분으로 옮겼습니다. A점 출고가 부족 알림을 저장하기 직전에 멈추고, A → B 순으로 예약 작업을 시작했습니다. 예약 작업이 A점 품목의 잠금을 요청하는 순간 출고를 재개했습니다.

| 확인 시점 | A점 | B점 |
| --- | --- | --- |
| 두 작업 완료 | 재고 4개, 당일 부족 알림 1건 | 재고 8개, 당일 과잉 알림 1건 |
| 1분 뒤 자정에 다시 실행 | 추가 0건 | 추가 0건 |

[수정 결과](https://github.com/heebaek200/stockflow/pull/169#issuecomment-7727722069)와 [재검증 기록](https://github.com/heebaek200/stockflow/pull/169#pullrequestreview-6346944032)에서 두 점포의 알림이 각각 한 건씩 생성된 것을 확인했습니다. 여기서 센 것은 DB 알림 행입니다. [이메일 발송 결과](#case-notification-delivery)는 별도로 추적합니다.

[↑ 사례 목차](#toc-life-random) · [재고 알림과 메일](#notifications) · [포트폴리오 목차](#contents)

<a id="case-cross-store-lock"></a>

### 🛠️ 서로 다른 점포의 출고가 알림 저장에서 충돌했습니다

> [**life-random**](#member-life-random) 출고 트랜잭션 격리 수준 조정 [#169](https://github.com/heebaek200/stockflow/pull/169) · 서로 다른 점포의 동시 출고 통합 테스트

A점과 B점에는 각각 원두가 6개씩 있었습니다. 부족 기준이 5개라서 두 점포에서 2개씩 출고하면 재고가 각각 4개가 되고 부족 알림도 하나씩 생겨야 합니다. 그런데 동시에 처리하자 MySQL 교착 오류 1213으로 한 거래가 취소돼 한 점포에 6개가 남았습니다.

두 거래는 서로 다른 재고 행을 잠갔습니다. 충돌 지점은 **아직 비어 있는 알림 인덱스**였습니다. 중복 알림을 검사할 때 서로 다른 키가 같은 빈 구간을 잠그고, 새 알림을 넣으려 할 때 서로의 잠금을 기다렸습니다. 판매·출고의 격리 수준을 `READ_COMMITTED`로 바꾸고 재고 행 잠금과 알림 유일 제약은 유지했습니다.

통합 테스트에서 두 점포의 작업이 알림을 저장하기 직전에 만나도록 동기화했습니다. 양쪽 모두 재고가 4개가 되고 출고와 알림이 각각 한 건씩 남았습니다. [예약 재알림과 출고의 충돌](#case-reminder-deadlock)은 점포 행을 잠그는 방식이 원인이어서 별도로 검증했습니다.

[최초 재현 #169](https://github.com/heebaek200/stockflow/pull/169#issuecomment-7723720033) · [수정 결과](https://github.com/heebaek200/stockflow/pull/169#issuecomment-7725103869) · [동시 출고 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java) · [12월 14일 리포트](https://github.com/heebaek200/stockflow/discussions/171#discussioncomment-20384204)

[↑ 사례 목차](#toc-life-random) · [재고 알림과 메일](#notifications) · [포트폴리오 목차](#contents)

<a id="case-ci-scheduling"></a>

### 🛠️ CI에서 지운 알림을 예약 작업이 다시 만들었습니다

> [**life-random**](#member-life-random) 예약 작업 실행 조건 수정 [#190](https://github.com/heebaek200/stockflow/pull/190) · 프로필별 재알림 동작 검증

화면만 변경한 [실사 PR](https://github.com/heebaek200/stockflow/pull/185)을 병합한 뒤 [백엔드 CI에서 테스트 6건](https://github.com/heebaek200/stockflow/actions/runs/49501268790/job/152392060649)이 실패했습니다. 첫 실패는 테스트 데이터 정리 중의 외래키 오류였습니다. 뒤이은 동시성 테스트 5건은 시작할 때부터 알림이 남아 있었습니다.

#### 🔎 실패한 시점과 원인이 생긴 시점

[구현 이력과 실패 로그](https://github.com/heebaek200/stockflow/issues/189#issuecomment-7752798225)를 대조했습니다. 재고 통합 테스트는 각 테스트가 끝날 때 품목을 지웁니다. [알림 기능을 추가한 변경](https://github.com/heebaek200/stockflow/commit/7461b0e6ed8585a2179ced61f52dd7862ae31044)에서는 알림을 품목보다 먼저 삭제하도록 순서를 맞췄지만, CI에서도 매분 정각에 재알림이 실행됐습니다. 정리 작업 사이에 새 알림이 들어올 수 있었습니다.

| 시점 | 테스트의 정리 작업 | 예약 작업 |
| --- | --- | --- |
| 1 | 부족 상태인 품목의 기존 알림을 삭제합니다. | |
| 2 | 품목과 현재고가 아직 남아 있습니다. | 발송 시각이 지난 점포를 조회합니다. 당일 알림이 없어 다시 저장합니다. |
| 3 | 품목 삭제를 시도합니다. 새 알림이 `notification.item_id`로 품목을 참조해 삭제가 거절됩니다. | |
| 4 | 다음 테스트가 알림 0건을 기대하지만 남은 행을 발견합니다. | |

테스트와 분 경계가 우연히 겹쳐야 해서 같은 빌드를 다시 실행해도 실패를 놓칠 수 있었습니다. 외래키나 알림 0건 검사를 완화하면 잘못 남은 데이터를 검출할 방법까지 잃게 됩니다.

#### 🛠️ 테스트에서 예약 작업의 시작 시점을 직접 제어했습니다

[예약 설정](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/_core/config/SchedulingConfiguration.java)으로 `@EnableScheduling`을 옮기고 `@Profile("!ci")`를 적용했습니다. `ci` 프로필에서는 재고 재알림, 이용권 만료 알림, 대기 이메일 발송이 자동 등록되지 않습니다. 재고 변경과 같은 트랜잭션에서 생성하는 즉시 알림은 그대로 실행됩니다.

예약 로직은 테스트에서 시간을 고정한 뒤 직접 호출합니다. [같은 날짜에 두 번 실행한 경우와 다음 날의 차이](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L149)도 기다리는 시간 없이 비교할 수 있습니다.

#### 🔬 다시 실패하면 어디서 드러날까요?

격리된 MySQL 8.4와 Redis 7.4에서 [두 회귀 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java#L151)를 추가했습니다.

1. `doesNotScheduleBackgroundJobsInCi`가 `ScheduledTaskHolder`에 등록한 작업을 셉니다. 수정 전 3개였던 자동 등록이 수정 후 0개였습니다. 우연히 분 경계를 피하더라도 설정이 되돌아가면 이 검사가 실패합니다.
2. `removesShortageFixturesAfterAlertTime`은 헤더 알림을 켜고 발송 시각을 00시, 부족 기준을 10개로 설정합니다. 재고를 11개에서 4개로 줄여 즉시 알림 1건을 확인합니다. 정리 후 해당 품목·현재고·알림은 각각 0건이어야 합니다.

[수정 당시 결과](https://github.com/heebaek200/stockflow/pull/190)에서 재고 통합 테스트 83건과 예약 처리 테스트 11건이 통과했습니다. 직접 실행한 재알림은 당일 두 번 호출해도 한 건, 다음 날에는 누적 두 건이었습니다. [수정 커밋의 CI](https://github.com/heebaek200/stockflow/actions/runs/49685338444/job/153045077597)도 통과했습니다.

[리뷰어의 별도 검증](https://github.com/heebaek200/stockflow/pull/190#pullrequestreview-6363018135)에서는 격리 환경에서 알림을 삭제하고 실제로 다음 분까지 기다렸습니다. `ci`에서는 재생성되지 않았고 `prod` 프로필에서는 재알림이 생성됐습니다. 즉시 알림은 양쪽 모두 동작했습니다.

[↑ 사례 목차](#toc-life-random) · [코드 리뷰와 교차 검증](#review) · [포트폴리오 목차](#contents)

<a id="case-store-create"></a>

### 🛠️ 점포를 등록한 뒤 화면이 바뀌기 전에 다시 누를 수 있었습니다

> [**life-random**](#member-life-random) 점포 등록·초기 설정 화면 [#127](https://github.com/heebaek200/stockflow/pull/127) [#150](https://github.com/heebaek200/stockflow/pull/150) · 연속 제출과 점포별 진행 상태 검증

새 점포를 만들면 첫 매장인지 확인한 뒤 다음 화면으로 이동합니다. 등록 요청이 끝나자마자 버튼을 다시 활성화하면 점포 목록을 조회하는 짧은 동안에 같은 내용을 한 번 더 보낼 수 있습니다. 이때 뒤따르는 조회에 실패해도 점포는 이미 만들어진 상태입니다.

**등록 중과 등록 완료를 구분**해 두 상태 모두 입력과 제출을 막았습니다. 생성 이후 점포가 하나라면 새 점포를 선택해 첫 설정으로 보내고, 여러 곳이면 점포 선택 화면을 엽니다. 목록 조회에 실패한 경우에도 등록을 반복하지 않고 목록 화면에서 다시 불러옵니다.

[기존 점포를 열 때](https://github.com/heebaek200/stockflow/blob/a2dd0ae47a4693f2e0ae6ea0d752a7855e002f15/frontend/src/pages/stores/storeSelectionNavigation.js)는 계정의 첫 설정 완료 여부를 먼저 확인합니다. 소유 점포 중 한 곳에서 완료했다면 다른 매장을 열 때 같은 안내를 반복하지 않습니다.

[초기 검토 #127](https://github.com/heebaek200/stockflow/pull/127#issuecomment-7535506330) · [수정 후 확인](https://github.com/heebaek200/stockflow/pull/127#issuecomment-7541290411) · [첫 설정 재검토 #150](https://github.com/heebaek200/stockflow/pull/150#pullrequestreview-6290786650) · [점포 등록 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/StoreCreatePage.jsx)

이후의 [점포 등록 결과 미확정 사례](heebaek200.md#case-store-create-uncertain)는 첫 요청의 성공 여부부터 알 수 없는 경우입니다. 저는 모의 응답으로 두 조건을 재현하고 heebaek200의 수정 후 같은 상황을 다시 확인했습니다.

[↑ 사례 목차](#toc-life-random) · [점포 선택과 첫 설정](#stores) · [포트폴리오 목차](#contents)

<a id="case-store-focus-panel"></a>

### 🛠️ 점포를 확대하면 옆 매장은 왜 터치할 수 없을까?

> [**life-random**](#member-life-random) [점포 선택 화면 구현](https://github.com/heebaek200/stockflow/pull/299) · [heebaek200](heebaek200.md#review) [화면 크기별 재현](https://github.com/heebaek200/stockflow/pull/299#issuecomment-8141536348)과 [재검증](https://github.com/heebaek200/stockflow/pull/299#pullrequestreview-6527737974)

점포 일곱 곳을 등록한 점주가 여섯 번째와 일곱 번째 매장 사이를 오갈 때, 앞줄 건물에 가려진 매장도 바로 찾을 수 있어야 했습니다. 한 판에 여섯 곳을 3열 2행으로 배치하고 선택한 점포의 동네와 첫 설정 진행 상황, 부족 품목 수를 보여 주는 정보창을 붙였습니다.

#### 📱 화면 너비만으로는 가려지는 영역을 알 수 없었습니다

좁은 화면에서 정보창과 캔버스를 나눴지만 [재리뷰](https://github.com/heebaek200/stockflow/pull/299#issuecomment-8141536348)에서 568px·600px·640px에서도 정보창이 모델을 덮었습니다. 점포 이름과 표시할 상태에 따라 정보창의 높이가 달라졌습니다. [정보창을 장면 아래에 배치](https://github.com/heebaek200/stockflow/issues/292#issuecomment-8143247021)하고 보기 방식에 맞춰 이동 동작을 나눴습니다.

| 점주의 조작 | 동작과 이유 |
|---|---|
| 전체 보기에서 건물 선택 | 등록된 점포를 정면으로 확대합니다. 빈 모형은 선택 대상에서 뺐습니다. |
| 확대 상태에서 다른 점포 선택 | 화면 밖의 건물을 맞혀 누를 필요 없이 좌우 버튼이나 가로 스와이프로 한 곳씩 옮깁니다. 카드와 정보창도 같은 점포를 가리킵니다. |
| 다음 판 버튼 선택 | 도착한 판의 전체 모습을 먼저 보여 줍니다. 점포를 선택하기 전에는 열기 키를 눌러도 이동하지 않습니다. |
| 점포 열기 응답 대기 | 모델·카드·방향키·판 이동을 함께 잠급니다. 조회가 실패하면 선택한 매장에서 다시 시도할 수 있습니다. |

#### ⌨️ 선택한 매장과 키보드 초점을 따로 관리했습니다

[Three.js 응답을 늦춘 상태](https://github.com/heebaek200/stockflow/issues/292#issuecomment-8143641529)에서 `End`로 마지막 점포를 고르고 `Tab`으로 점포 등록 링크로 옮겼습니다. 이때 장면이 준비돼도 마지막 점포의 선택 표시는 유지하되 초점은 링크에 두고 정보창은 닫아야 합니다. 반대로 외부로 이동하지 않았다면 장면이 초점을 받아 같은 점포의 정보를 보여 줍니다.

[최종 검증](https://github.com/heebaek200/stockflow/pull/299#pullrequestreview-6527737974)에서 문제가 재현됐던 세 너비를 포함한 **일곱 가지 화면 크기**에서 모델과 정보창이 겹치지 않았고, 선택한 매장과 실제 진입한 매장이 일치했습니다. 로딩 중 초점을 옮긴 경우와 그대로 둔 경우도 따로 확인했습니다.

[↑ 사례 목차](#toc-life-random) · [점포 선택과 첫 설정](#stores) · [포트폴리오 목차](#contents)

<a id="case-owner-password-recovery"></a>

### 🛠️ 비밀번호 변경 중 401을 받으면 어떤 요청을 다시 보내야 할까?

> [**life-random**](#member-life-random) [점주 계정 관리 #225](https://github.com/heebaek200/stockflow/issues/225) · [세션 갱신과 응답 유실 시험 #284](https://github.com/heebaek200/stockflow/pull/284)

같은 점주가 브라우저 A와 B에서 로그인했습니다. A에서 비밀번호를 바꾸면 이전 인증 정보는 무효가 됩니다. B가 이 사실을 모른 채 변경을 요청하면 서버가 401을 반환합니다. [초기 리뷰](https://github.com/heebaek200/stockflow/pull/284#issuecomment-8025456512)에서는 화면이 모든 4xx 응답에 이전 로그인 정보를 복원해 이미 만료된 세션까지 되살린 것처럼 보였습니다.

변경 요청은 서버가 처리했을 수 있어, 인증을 복구한 뒤 무조건 재전송하면 방금 사용한 비밀번호가 더 이상 맞지 않을 수 있습니다. [세션 처리](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/auth/session.js)를 다음과 같이 구분했습니다.

| 받은 결과 | 다시 수행하는 작업 | 사용자가 확인할 상태 |
|---|---|---|
| 변경 성공 | 변경한 브라우저에 새 쿠키를 발급하고 인증 갱신 | 이전 로그인은 사용할 수 없고 현재 브라우저는 계속 이용 |
| 401 | 쿠키 잠금을 해제하고 인증만 갱신 | 복구할 수 없으면 로그인 화면으로 이동 |
| 변경 응답 유실 | 다시 확인을 눌러 인증 상태만 조회 | 비밀번호가 바뀌었다고 단정하지 않고 확인 방법 안내 |

서버는 [계정 UUID와 점주 인증 버전](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/account/security/AccountAuthentication.java)을 함께 검사합니다. UUID로 계정 자체를 구분하고, 같은 계정에서 비밀번호를 변경하면 인증 버전을 올립니다. 사용자 입력 오류에는 기존 로그인을 유지합니다.

격리한 MySQL·Redis에서 이전 비밀번호와 이전 세션의 거절, 새 세션 갱신을 확인했습니다. 화면 테스트에서는 인증 복구가 실패한 경로와 변경 응답이 사라진 경로를 각각 시험했습니다. [리뷰어의 확인](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925)도 받았습니다. 두 브라우저에 해당하는 상태는 자동 테스트로 검증했고, 실브라우저 수동 시험은 이번 PR에 포함하지 않았습니다.

[↑ 사례 목차](#toc-life-random) · [점포 권한과 계정 관리](#authorization) · [포트폴리오 목차](#contents)

<a id="case-public-auth-method"></a>

### 🛠️ 로그인 주소에 GET을 보냈는데 왜 인증 오류가 날까?

> [**life-random**](#member-life-random) 공개 경로의 인증 필터 수정 [#91](https://github.com/heebaek200/stockflow/pull/91) · 메서드·인증 상태별 응답 검증

점주 로그인은 `POST`만 받습니다. 호출자가 같은 주소에 `GET`을 보내면서 유효하지 않은 인증 헤더까지 첨부하면, JWT 필터에서 요청이 끝나 호출자는 어떤 메서드로 고쳐야 하는지 알 수 없었습니다. 반대로 보호된 API에서 메서드 검사부터 수행하면 로그인하지 않은 요청에 대한 기존 응답이 달라집니다.

공개 인증 경로 목록을 Spring Security의 접근 허용 규칙과 JWT 필터가 함께 사용하도록 맞췄습니다. 공개 경로에서는 Spring MVC가 메서드를 판별하고 공통 오류 응답에 `Allow` 헤더와 추적 ID를 담습니다.

통합 테스트에서 `GET /api/auth/owners/login`은 `405`와 `Allow: POST`를 반환했습니다. 보호 경로인 `POST /api/auth/me`는 로그인 전에는 `401`, 로그인 후에는 `405`와 `Allow: GET`을 반환했습니다. 잘못된 인증 헤더를 붙여도 공개 경로 요청이 MVC에 도달하는지는 별도 필터 테스트로 확인했습니다.

[이슈 #23](https://github.com/heebaek200/stockflow/issues/23) · [PR #91](https://github.com/heebaek200/stockflow/pull/91) · [인증 필터](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/_core/config/SecurityConfiguration.java) · [필터 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/_core/config/SecurityConfigurationTest.java) · [응답 비교](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/StockflowApplicationTests.java#L296)

이후 yunah111111은 [다른 매장으로 이동할 때 읽음 요청이 취소되는 경로](yunah111111.md#case-notification-read-switch)를 실제 앱의 점포 접근 검사와 함께 검증했습니다.

[↑ 사례 목차](#toc-life-random) · [점포 권한과 계정 관리](#authorization) · [포트폴리오 목차](#contents)

<a id="case-notification-navigation"></a>

### 🛠️ 알림창을 닫았는데 뒤늦게 다른 매장이 열렸습니다

> [**life-random**](#member-life-random) 알림창과 점포 이동 구현 [#199](https://github.com/heebaek200/stockflow/pull/199) · 응답 지연 중 닫기·재선택 검증

점주가 다른 매장의 재고 부족 알림을 누르면 서버에서 해당 매장에 접근할 수 있는지 확인합니다. 응답을 기다리다 알림창을 닫았는데 뒤늦게 점포가 바뀌면 진행 중이던 업무가 끊깁니다. 그렇다고 닫는 순간 모든 응답을 무시하면 이미 읽은 알림까지 미열람으로 남습니다.

알림창을 닫을 때 **대기 중인 점포 이동만 취소**하고 늦게 도착한 응답이 선택 기록을 바꾸지 못하게 했습니다. 읽음 요청은 서버가 돌려준 미열람 건수를 닫힌 상태에서도 종 아이콘에 반영했습니다.

화면 테스트에서 21번 점포를 연 채 22번 점포의 응답을 지연했습니다. `Esc`, 바깥 클릭, 종 아이콘 재클릭 모두 이동은 0회였고 선택은 21번으로 유지됐습니다. 다시 열어 23번 알림을 누르면 정상 이동했습니다. 별도로 읽음 응답을 지연했을 때는 패널이 닫힌 채 배지만 1건에서 0건으로 바뀌었습니다.

[이슈 #66](https://github.com/heebaek200/stockflow/issues/66) · [수정과 검증 #199](https://github.com/heebaek200/stockflow/pull/199#issuecomment-7791665809) · [헤더 알림](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/components/layout/HeaderNotifications.jsx) · [지연 응답 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/headerNotifications.test.js#L289)

[↑ 사례 목차](#toc-life-random) · [재고 알림과 메일](#notifications) · [포트폴리오 목차](#contents)

<a id="case-expired-item-draft"></a>

### 🛠️ 알림 기준을 고치던 중 이용권이 만료되면 입력값은 어떻게 될까?

> [**life-random**](#member-life-random) 알림 설정 화면 [#195](https://github.com/heebaek200/stockflow/pull/195) · 이용권 만료 시 작성값 보존·재제출 차단 검증

점주가 원두의 부족·과잉 기준을 10g과 30g에서 12g과 36g으로 바꿨습니다. 저장 직전에 이용권이 만료돼 수정을 거절했을 때 폼까지 닫히면 방금 작성한 값이 사라집니다. 반대로 상세 화면에 새 값을 먼저 보여 주면 점주는 새 기준으로 알림이 발송된다고 오해할 수 있습니다.

**상세 화면에는 마지막 저장값을, 열린 폼에는 작성 중인 값을** 유지했습니다. 서버가 저장을 거절한 경우와 화면이 먼저 만료를 감지한 경우 모두 해당 폼에 안내를 한 번 표시하고 입력과 저장을 막았습니다. 취소 버튼은 열어 둬 점주가 작성값을 확인한 뒤 닫을 수 있게 했습니다.

화면 테스트에서 `403 ENTITLEMENT_REQUIRED`가 돌아온 뒤 상세에는 10g·30g, 수정 폼에는 12g·36g이 남았습니다. 폼 제출을 다시 시도해도 추가 저장 요청이 발생하지 않았습니다. 새 품목을 등록하는 중에도 이름과 두 기준값을 보존하고 취소할 수 있는지 확인했습니다.

[이슈 #63](https://github.com/heebaek200/stockflow/issues/63) · [수정과 검증 #195](https://github.com/heebaek200/stockflow/pull/195#issuecomment-7761717962) · [품목 편집 폼](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/items/ItemEditorForm.jsx) · [등록·수정 화면 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/itemReadFlows.test.js#L378)

[여러 업무 화면의 저장 중 만료 처리](yunah111111.md#case-entitlement-during-edit)에서는 yunah111111이 점주와 점원의 다음 행동, 일반 권한 거절, 문의 ID 보존까지 구분했습니다.

[↑ 사례 목차](#toc-life-random) · [재고 알림과 메일](#notifications) · [포트폴리오 목차](#contents)

<a id="decisions"></a>

## 🧭 기술적 의사 결정 · 5건

<a id="case-store-selection"></a>

### 🧭 3D 화면이 준비되기 전에도 첫 방향키로 점포를 고르게 했습니다

> [**life-random**](#member-life-random) 3D 점포 선택·키보드 조작 구현 [#158](https://github.com/heebaek200/stockflow/pull/158) [#251](https://github.com/heebaek200/stockflow/pull/251) · [heebaek200](heebaek200.md) 로딩 전후 선택·포커스 리뷰

점주는 두 번째 점포를 열려고 오른쪽 방향키를 한 번 눌렀습니다. 점포 카드는 이미 보이지만 Three.js가 아직 로딩 중입니다. 이때도 선택이 바로 바뀌고, 나중에 장면이 나타나면 같은 점포에 초점이 이어져야 합니다. 그래서 **점포 선택 상태는 화면이 관리하고 3D 장면은 그 상태를 반영하도록** 설계했습니다.

#### ⏱️ 먼저 확인한 두 가지 시간

[가상 점포 7곳으로 만든 독립 샘플](../technical-validation/threejs-store-selection.md)에서 목록 조작이 가능한 시점과 3D 장면이 처음 그려지는 시점을 따로 측정했습니다.

| Chrome 환경 | 목록 선택 가능 | 첫 3D 화면 표시 |
| --- | ---: | ---: |
| 데스크톱 1280 × 720 | 140ms | 309ms |
| 모바일 크기 에뮬레이션 363 × 816 | 79ms | 162ms |

한 브라우저 세션의 샘플 측정이므로 배포 서비스의 응답 시간이나 실제 휴대전화 성능으로 해석할 수 없습니다. 다만 장면이 준비될 때까지 입력을 받지 않으면 **목록을 보고도 조작할 수 없는 구간**이 생긴다는 점을 확인했습니다. 장면을 불러올 수 없는 환경에서는 그 구간이 끝나지 않을 수도 있습니다.

#### 🎛️ 선택과 진입을 분리한 이유

| 단계 | 결정 | 지키려는 동작 |
| --- | --- | --- |
| 고르기 | [점포 선택 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/StoresPage.jsx)이 `focusedStoreId`를 관리합니다. 카드와 모델이 같은 목록과 ID를 씁니다. | 카드를 누르거나 방향키를 눌러도 선택한 점포가 일치합니다. 선택만으로 화면을 이동하지 않습니다. |
| 3D 준비 | [ThreeStorePicker](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/components/three/ThreeStorePicker.jsx)가 모듈 로딩 중에도 탐색 키를 받습니다. 선택한 ID를 보관했다가 준비된 모델에 반영합니다. | 장면이 늦게 떠도 첫 입력이 사라지지 않습니다. 다른 버튼이나 입력란에 포커스가 있으면 빼앗지 않습니다. |
| 열기 | 카드와 3D 모두 [같은 진입 함수](https://github.com/heebaek200/stockflow/blob/a2dd0ae47a4693f2e0ae6ea0d752a7855e002f15/frontend/src/pages/stores/storeSelectionNavigation.js)에서 점주의 첫 설정 완료 여부를 먼저 봅니다. | 이미 마쳤다면 대시보드로 이동합니다. 미완료일 때만 선택 점포의 남은 단계를 조회하고, 조회가 실패하거나 다른 점포의 응답이 오면 이동하지 않습니다. |

두 가지 입력 경로를 유지하면 선택 표시와 키보드 포커스를 함께 시험해야 합니다. 그 비용을 감수한 이유는 3D 모듈이 차단되거나 WebGL을 쓸 수 없어도 점주는 카드로 점포를 열 수 있고, 점원은 [배정된 점포의 업무 메뉴](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/StoreWorkPage.jsx)를 이용할 수 있기 때문입니다.

#### 🧪 로딩 중 첫 입력을 어떻게 다시 확인했나요?

[수동 테스트 피드백](https://github.com/heebaek200/stockflow/issues/228) 이후 키보드 조작을 보완했지만 [재리뷰](https://github.com/heebaek200/stockflow/pull/251#issuecomment-7975617802)에서 모듈 로딩 중 첫 방향키가 여전히 무시됐습니다. 장면이 준비된 뒤 누르는 경우와 로딩 중 누르는 경우를 따로 검증했습니다.

1. 점주 계정에 점포를 두 곳 이상 준비하고 Chrome에서 Three.js 모듈 응답을 지연합니다. 카드는 보이고 장면은 준비되지 않은 시점에 다른 조작 요소를 클릭하지 않고 `→`를 한 번 누릅니다.
2. 두 번째 카드가 즉시 선택됐는지 확인하고 모듈 응답을 재개합니다. 같은 모델에 선택과 포커스가 이어지는지 확인합니다. `Enter`와 `Space`를 각각 별도 실행에서 눌러 같은 점포를 여는지 대조합니다.
3. 다른 조작 요소에 포커스를 둔 상태에서도 반복합니다. 장면이 포커스를 가져가면 안 됩니다. 모듈 차단과 WebGL 비활성 조건에서는 카드로 직접 진입합니다.

[PR #251의 Chrome 검증](https://github.com/heebaek200/stockflow/pull/251)에서 화면 너비 1440px와 390px 모두 첫 입력과 선택 유지, 카드 진입을 확인했습니다. [후속 리뷰](https://github.com/heebaek200/stockflow/pull/251#pullrequestreview-6472220098)에서도 로딩 전후의 선택과 포커스를 확인했습니다. 진입 경로와 실패 시 화면 유지는 [별도 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/storeSelectionNavigation.test.js)에서 검증합니다.

[↑ 사례 목차](#toc-life-random) · [점포 선택과 첫 설정](#stores) · [포트폴리오 목차](#contents)

<a id="case-notification-delivery"></a>

### 🧭 출고 저장과 이메일 접수의 성공 기준을 나눴습니다

> [**life-random**](#member-life-random) 메일 발송 구현·Mailpit 검증 [#169](https://github.com/heebaek200/stockflow/pull/169) · [heebaek200](heebaek200.md) SMTP 접수 미확정 처리·본문 보완 [#254](https://github.com/heebaek200/stockflow/pull/254)

품목이 부족해져 점주에게 메일을 보낸 뒤 출고가 롤백되면 점주는 잘못된 알림을 받습니다. 반대로 출고가 저장됐는데 메일 서버의 응답이 늦어 화면에 실패가 뜨면 점원이 같은 출고를 다시 입력할 수 있습니다. **출고와 알림은 함께 저장하고, 메일 접수 결과는 저장이 확정된 뒤 별도 기록**하기로 했습니다.

#### 🧭 한 통의 메일을 두 경로에서 처리하는 이유

1. **업무 저장** — 이메일 알림이 켜져 있으면 [알림 생성 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/NotificationCreationService.java)가 재고 변동과 같은 트랜잭션에 알림과 발송 대기 행을 저장합니다. 업무가 롤백되면 둘 다 남지 않습니다.
2. **커밋 직후 발송** — [이벤트 리스너](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/NotificationEmailListener.java)는 `AFTER_COMMIT`에서만 발송을 시작합니다. 후처리 오류가 이미 저장된 출고를 실패로 표시하지 않도록 분리했습니다.
3. **미시도 건 복구** — 커밋 직후 서버가 멈추면 이벤트만으로는 발송 기회를 잃을 수 있습니다. [예약 작업](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/PendingEmailDeliveryScheduler.java)이 매분 한 번도 시도하지 않은 대기 건을 찾아 같은 발송 서비스를 호출합니다.

두 경로가 동시에 같은 행을 읽을 수 있습니다. [발송 대상 선점 쿼리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/repository/EmailDeliveryRepository.java)는 상태가 `PENDING`이고 시도 횟수가 0일 때만 횟수를 1로 바꿉니다. 이 변경을 [별도 트랜잭션](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/EmailDeliveryStateService.java)에서 먼저 커밋하고, 실제로 한 행을 바꾼 작업만 SMTP 서버를 호출합니다.

#### ⚖️ 응답이 끊겨도 무조건 재발송하지 않는 이유

[발송 상태](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/database-design.md#email-delivery)는 상태값과 시도 횟수를 함께 봅니다. SMTP가 메일을 접수한 뒤 응답만 유실됐다면 다시 보내는 순간 같은 알림이 두 번 도착할 수 있습니다.

| 상태와 시도 횟수 | 판단 | 다음 동작 |
| --- | --- | --- |
| `PENDING` · 0회 | 아직 발송을 맡은 작업이 없습니다. | 커밋 이벤트나 예약 작업이 선점할 수 있습니다. |
| `PENDING` · 1회 | 발송 중이거나, 선점 뒤 중단됐거나, SMTP 접수 여부가 불명확합니다. | 자동 재발송을 멈춥니다. 처리 시간이 지나도 남으면 이력을 대조합니다. |
| `FAILED` · 1회 | [메일 준비](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/EmailDeliveryService.java) 중 SMTP 호출 전에 실패했습니다. | 실패 상태를 기록하고 준비 단계의 오류를 확인합니다. |
| `SENT` · 1회 | SMTP 접수 성공을 확인했습니다. | 발송을 종료합니다. 수신함 도착 여부는 이 상태로 판단할 수 없습니다. |

이 방식에는 비용이 있습니다. 선점 직후 SMTP를 호출하기 전에 서버가 멈춰도 자동으로 재시도하지 않습니다. [접수 상태 점검 절차](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/deployment/db-schema-operations.md#email-delivery-review)에 따라 알림 ID와 마지막 시도 시각으로 애플리케이션 로그와 SMTP 이력을 대조해야 합니다.

#### 🧪 발송 횟수와 기록이 일치하는지 확인했습니다

| 격리 환경의 조건 | 확인한 결과 |
| --- | --- |
| [재고 부족 알림을 생성하고 커밋](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L393) | 모의 발송기 호출 1회, `SENT` · 1회 |
| [이벤트와 예약 작업을 동시에 시작](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L469) | 같은 발송 행에서 한 경로만 선점해 호출 1회, `SENT` · 1회 |
| [SMTP 응답 유실을 모의하고 복구 작업을 두 번 실행](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L455) | 호출은 총 1회, `PENDING` · 1회를 유지 |
| [메일 구성 단계에서 예외 발생](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/service/EmailDeliveryServiceTest.java#L125) | SMTP 호출 없이 실패 상태를 기록 |

[알림 발송 구현 PR](https://github.com/heebaek200/stockflow/pull/169)에서는 Mailpit으로 재고 부족 메일의 수신과 점주·점포 표시도 확인했습니다. 이후 heebaek200이 [SMTP 접수 미확정 건의 상태 처리](https://github.com/heebaek200/stockflow/pull/254#issuecomment-7974762557)를 보완하고 [알림 생성 당시 품목명과 수량·기준](https://github.com/heebaek200/stockflow/pull/254)을 메일에 반영했습니다. [발송 직전 재고가 2개에서 12개로 바뀐 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationScheduleProcessorIntegrationTest.java#L411)에서도 메일은 처음 부족 판정을 내린 수량 2개와 기준 5개를 표시했습니다.

[↑ 사례 목차](#toc-life-random) · [재고 알림과 메일](#notifications) · [포트폴리오 목차](#contents)

<a id="case-onboarding-zero-stock"></a>

### 🧭 초기 재고를 0개로 입력한 점포도 첫 설정을 마칠 수 있도록

> [**life-random**](#member-life-random) 초기 설정 진행 상태 관리 [#148](https://github.com/heebaek200/stockflow/pull/148) [#150](https://github.com/heebaek200/stockflow/pull/150) · [heebaek200](heebaek200.md) 점포별 수동 검증 [#218](https://github.com/heebaek200/stockflow/pull/218)

개점 전에 품목만 등록해 둔 점포와 점주가 재고를 직접 세어 0개로 입력한 점포는 현재고가 같습니다. 수량만 보고 진행 상태를 판단하면 두 번째 점포에도 초기 재고 입력을 다시 요구하게 됩니다. 개점 이후 재고가 소진돼도 같은 문제가 생깁니다.

점포마다 다섯 단계의 **최초 완료 시각**을 기록하고, 수량이 0이어도 초기 재고 저장이 성공하면 해당 단계를 완료하도록 했습니다. 추천과 알림 설정은 기본값을 그대로 쓸 수 있으므로 점주가 설정을 확인했다는 사실을 별도로 기록했습니다.

통합 테스트에서 첫 품목에 0개를 입력하고 1분 뒤 두 번째 품목에 4개를 입력해도 최초 완료 시각이 유지됐습니다. 수동 테스트에서는 증감량과 반영 후 수량이 모두 0인 초기 재고 이력 한 건을 확인했습니다. 다시 로그인한 뒤에도 첫 결제 전 점포는 3단계, 다른 점포는 5단계가 완료된 상태였습니다.

[이슈 #34](https://github.com/heebaek200/stockflow/issues/34) · [진행 상태 API #148](https://github.com/heebaek200/stockflow/pull/148) · [체크리스트 #150](https://github.com/heebaek200/stockflow/pull/150) · [최초 완료 시각 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java#L337) · [점포 QA 05b~06d](../qa/store.md)

[↑ 사례 목차](#toc-life-random) · [점포 선택과 첫 설정](#stores) · [포트폴리오 목차](#contents)

<a id="case-entitlement-after-lock"></a>

### 🧭 품목 잠금을 기다리던 사이에 이용권이 환불됐다면?

> [**life-random**](#member-life-random) 잠금 뒤 이용권 확인 [#214](https://github.com/heebaek200/stockflow/pull/214) · 내부 결제 기록으로 환불 재현

점주가 원두의 발주 추천 기간을 21일에서 22일로 바꾸려 합니다. 먼저 들어온 요청이 같은 품목을 수정 중이라 저장 요청이 기다리는 동안 다른 거래에서 환불이 확정될 수 있습니다. 화면을 열었을 때의 이용권 상태만 믿으면 운영 권한이 끝난 뒤에도 변경이 저장됩니다.

점포 소유권을 확인하고 **품목 잠금을 확보한 뒤** 같은 트랜잭션에서 이용권을 검사했습니다. 이 저장 작업에 `READ_COMMITTED`를 적용해 앞선 소유권 조회 이후 다른 거래가 확정한 만료·환불도 읽도록 했습니다. 이후 설정 행을 잠가 먼저 저장된 값이 있는지 확인합니다.

통합 테스트에서는 한 작업이 품목을 잠그고 다른 작업이 잠금을 시도하는 순간을 맞췄습니다. 잠금을 풀기 전에 이용권 만료 또는 환불을 각각 확정하자 두 경우 모두 `403 ENTITLEMENT_REQUIRED`가 돌아왔습니다. 다시 조회한 기간은 21일이었고 설정 행은 한 건이었습니다. 환불은 내부 결제 기록으로 재현했습니다.

[이슈 #134](https://github.com/heebaek200/stockflow/issues/134) · [PR #214](https://github.com/heebaek200/stockflow/pull/214) · [추천 설정 저장](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/ItemReorderSettingService.java) · [만료·환불 동시성 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java#L1951)

[↑ 사례 목차](#toc-life-random) · [점포 권한과 계정 관리](#authorization) · [포트폴리오 목차](#contents)

<a id="case-withdrawal-scope"></a>

### 🧭 같은 이메일로 재가입한 점주에게 예전 점포도 따라갈까?

> [**life-random**](#member-life-random) 회원 탈퇴 제안과 [초기 구현](https://github.com/heebaek200/stockflow/commit/25ff9a4f102fc05dbe6c367f6608042e307508b3) · [팀의 검토와 DB 실험 #286](https://github.com/heebaek200/stockflow/issues/286) · 미채택

제가 제안한 탈퇴 기능에는 서로 다른 두 요구가 있었습니다. 이전 점주의 결제·업무 기록은 보존하면서 같은 이메일로 가입한 사람에게는 기존 점포가 보이지 않아야 했습니다. 기존 점주를 지우면 업무 외래 키가 막고, 그대로 두면 이메일 중복 제약이 재가입을 막습니다.

초기 구현에서는 점주 ID를 보관하는 행과 활성 계정의 수명을 분리했습니다. 그런데 업무 테이블 14개의 외래 키 16개와 게시글 작성자 조회, 기존 데이터 이관까지 영향을 받았습니다. 팀은 [계정 관리 PR에서 탈퇴를 분리](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925)하고 두 가지 위험을 추가로 검토했습니다.

**예약 작업이 이전 점주를 계속 찾는 문제**도 있었습니다. 초기 구현에서 부족 기준 5개·현재고 1개, 헤더 알림 켜짐·메일 꺼짐인 점주가 탈퇴해 204를 받았습니다. 스케줄러를 한 번 실행하자 이전 점주의 알림이 0건에서 1건으로 늘었습니다. 후보를 고를 때와 알림 생성 직전에 탈퇴 상태를 확인하지 않았습니다. 실제 메일은 보내지 않았고, 수정 후 0건 유지 여부는 검증하지 않았습니다.

**기존 점주 행을 남기는 대안**은 [후속 검토 기록](https://github.com/heebaek200/stockflow/issues/286)에서 격리된 MySQL 8.4로 시험했습니다.

| 시험 | 결과 |
|---|---|
| 점포를 소유한 점주 행 삭제 | 외래 키 위반 1451 |
| 기존 제약에서 비밀번호 해시만 제거 | CHECK 제약 위반 3819 |
| 이메일·해시 제약을 조정하고 탈퇴 이력 추가 후 같은 이메일로 재가입 | 기존 10번에 점포 1곳 보존, 신규 12번에 점포 0곳 |
| 새 활성 계정의 이메일로 다시 가입 | 중복 오류 1062 |

업무 외래 키를 바꾸지 않아도 DB에서 소유 기록을 분리할 수 있었습니다. 새 방식으로 인증·화면·예약 작업 전체를 연결한 검증은 남아 있습니다. 현행 서비스에 탈퇴와 동일 이메일 재가입은 제공하지 않습니다.

<a id="qa-deferred-proposals"></a>

#### 🗂️ 기존 사용자가 겪을 변화까지 살펴본 세 가지 제안

수동 테스트에서 제가 제안한 다음 세 가지도 팀에서 검토하고 기존 동작을 유지했습니다. [팀의 피드백 분류 기준](heebaek200.md#case-feedback-triage)과 각 결정의 근거를 함께 남겼습니다.

| 제안 | 팀에서 보류한 이유 |
|---|---|
| [거래처·품목의 아이콘과 색상 선택](https://github.com/heebaek200/stockflow/issues/231#issuecomment-7929894409) | 등록과 수정, 선택값 저장, 관련 화면 전체에 같은 표시를 적용하는 범위에 비해 식별 개선 효과가 작았습니다. |
| [추천 이력 오래된 순 정렬](https://github.com/heebaek200/stockflow/issues/236#issuecomment-7929965437) | 기존 기간·품목 검색으로 과거 이력을 찾을 수 있었습니다. 정렬을 추가하려면 서버가 검색 결과 전체를 정렬한 뒤 페이지를 나누는 조건까지 검증해야 했습니다. |
| [점원 로그인 ID의 허용 문자 제한](https://github.com/heebaek200/stockflow/issues/248#issuecomment-7938119243) | 한글 ID로 인한 사용 문제가 확인되지 않았습니다. 허용 범위를 바꾸면 기존 계정의 로그인 호환성과 신규 등록 안내를 함께 관리해야 했습니다. |

[↑ 사례 목차](#toc-life-random) · [점포 권한과 계정 관리](#authorization) · [포트폴리오 목차](#contents)

<a id="review"></a>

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

[수동 테스트에서 제안한 세 가지 변경](#qa-deferred-proposals)도 팀과 검토했습니다. 아이콘 선택은 저장·표시 범위가 넓었고, 과거 추천은 기존 검색으로 찾을 수 있었습니다. 한글 ID는 구체적인 불편이 드러나지 않아 기존 사용자의 로그인 호환성을 유지했습니다.

### 📦 서버에는 입고가 저장됐지만 브라우저가 응답을 받지 못했을 때

[첫 수동 테스트에서 보류한 두 시나리오](https://github.com/heebaek200/stockflow/issues/242)를 이어받아 격리된 MySQL·Redis 환경에서 확인했습니다. 마지막 재고 1개를 동시에 두 번 판매하자 한 요청만 성공했고 DB에는 판매 1건과 현재고 0개가 남았습니다.

실입고에서는 [a67286268-oss의 재확인 기능](https://github.com/heebaek200/stockflow/pull/161)을 실제 서버와 Edge 브라우저로 검증했습니다. 재고가 0개인 품목에 3개를 입고하고 서버가 저장에 성공한 직후 프록시에서 응답 본문만 끊었습니다. 화면에서 **같은 요청 다시 확인**을 누르자 최초 요청 번호와 입력값이 다시 전송됐고 서버는 기존 입고 ID를 반환했습니다. [응답이 끊긴 직후와 재확인 뒤 모두 입고·상세·재고 변동은 각각 1건, 현재고는 3개](https://github.com/heebaek200/stockflow/pull/270)였습니다.

[↑ 포트폴리오 목차](#contents)

<a id="retrospective"></a>

## 🧪 회고 · 순차 실행에서 보이지 않았던 문제

권한 검사는 한 건씩 실행하면 모두 통과했고, 한 점포에서만 재알림을 확인하면 다른 점포의 누락을 놓치기 쉬웠습니다. 두 경우 모두 **여러 요청이 같은 자원을 기다리는 시점**을 맞춘 뒤에야 문제가 드러났습니다. 다음 검증 과제는 여러 점포의 예약 시각에 출고 요청이 몰릴 때 DB 연결 대기와 알림 누락이 함께 발생하는지 확인하는 일입니다.

<a id="questions"></a>

### 💬 동시 요청과 화면 로딩에 관한 질문

- [권한 검사와 업무 조회의 순서를 바꾸면 DB 연결 대기가 어떻게 달라지나요?](#case-authorization-pool)
- [한 점포에서 일어난 교착이 다음 점포의 재알림까지 막은 이유는 무엇인가요?](#case-reminder-deadlock)
- [3D 모델이 늦게 도착해도 사용자가 먼저 선택한 점포를 어떻게 유지하나요?](#case-store-selection)
- [3D 장면을 불러오는 중 다른 링크로 이동하면 초점을 어디에 두나요?](#case-store-focus-panel)

[↑ 포트폴리오 목차](#contents)

<a id="evidence"></a>

## 🔗 구현 PR과 검증 근거

| 담당 영역 | 직접 진행한 작업 | 관련 PR |
|---|---|---|
| 점포 선택과 첫 설정 | [3D 화면을 불러오는 중에도 점포를 선택](#case-store-selection)하고, [재고가 0개인 점포](#case-onboarding-zero-stock)도 첫 설정을 끝낼 수 있게 했습니다. | [점포 선택 #158](https://github.com/heebaek200/stockflow/pull/158) · [첫 설정 #150](https://github.com/heebaek200/stockflow/pull/150) · [키보드 조작 #251](https://github.com/heebaek200/stockflow/pull/251) |
| 재고 알림 | [출고와 예약 재알림의 충돌](#case-reminder-deadlock)을 해결하고, [업무 저장과 메일 발송](#case-notification-delivery)을 분리했습니다. | [알림 발송 #169](https://github.com/heebaek200/stockflow/pull/169) · [헤더 알림 #199](https://github.com/heebaek200/stockflow/pull/199) |
| 점포 권한과 계정 | [권한 검사를 마친 뒤 DB 연결을 반환](#case-authorization-pool)하고, [비밀번호 변경 중 인증 만료](#case-owner-password-recovery)를 처리했습니다. | [공통 인가 #214](https://github.com/heebaek200/stockflow/pull/214) · [점주 계정 #284](https://github.com/heebaek200/stockflow/pull/284) |
| 재고 통합 테스트 | [예약 작업이 검증 중 알림을 다시 만드는 조건](#case-ci-scheduling)을 찾아 실행 시점을 통제했습니다. | [예약 작업 #190](https://github.com/heebaek200/stockflow/pull/190) |
| 3D 점포 선택 | [정보창과 모델을 분리](#case-store-focus-panel)하고 키보드·스와이프·카드가 같은 매장을 가리키도록 했습니다. | [점포 화면 #299](https://github.com/heebaek200/stockflow/pull/299) · [모델·초점 검증](https://github.com/heebaek200/stockflow/pull/299#pullrequestreview-6527737974) |

**교차 검증 기록**　[계정·인증 #219](https://github.com/heebaek200/stockflow/pull/219) · [거래처·발주 #224](https://github.com/heebaek200/stockflow/pull/224) · [결제·이용권 #240](https://github.com/heebaek200/stockflow/pull/240) · [입고 재시도 #270](https://github.com/heebaek200/stockflow/pull/270)

[↑ 포트폴리오 목차](#contents)
