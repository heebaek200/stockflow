# 👤 heebaek200 · StockFlow 개인 기여

[GitHub 프로필](https://github.com/heebaek200) · [팀원별 대표 사례](../troubleshooting/README.md#case-index) · [서비스 소개와 팀원별 기여](../index.md)

**결제 기능이 완성될 때까지 점원 로그인 개발도 기다려야 할까요?** 5인 팀의 팀장으로서 공통 인증과 데이터 접근 계층을 구현하고, 각자 먼저 개발할 일과 함께 검증할 일을 명세와 [GitHub Projects](https://github.com/users/heebaek200/projects/13)에 구분해 표시했습니다.

## 🎯 대표 성과

| 🗂️ [먼저 병합할 일과 끝까지 확인할 일](../troubleshooting/README.md#case-dependency-management) | ☁️ [로그인을 유지한 백엔드 순차 배포](../troubleshooting/README.md#case-alb-rollout) |
| :--- | :--- |
| 점원 인증은 실제 이용권으로 등록 거절까지 검증한 뒤 이슈를 닫았습니다. 점주 계정 관리에서는 업무 이력 보존 설계가 필요한 [탈퇴를 분리](https://github.com/heebaek200/stockflow/issues/286)하고 닉네임·비밀번호 변경과 로그아웃을 먼저 마쳤습니다. | 내부 ALB에서 백엔드를 한 대씩 교체했습니다. AWS 시연 환경에서 정상 배포 전후 **683건**, [상태 검사 실패를 유도한 복구 시험](../troubleshooting/README.md#case-alb-recovery)에서 **844건**의 HTTPS 요청이 모두 재로그인 없이 성공했습니다. |

## 🧰 트러블슈팅과 기술적 의사 결정

🛠️ 트러블슈팅 **11건**　·　🧭 기술적 의사 결정 **6건**　·　[팀 전체 사례](../troubleshooting/README.md#case-index)

| 📐 명세와 팀 운영 | ☁️ 배포와 장애 복구 |
| :--- | :--- |
| 🧭 [이용권을 기다리지 않고 점원 인증 개발하기](../troubleshooting/README.md#case-dependency-management)<br><br>🧭 [기술 검증과 공통 구현을 병행한 기준](../troubleshooting/README.md#case-foundation-delivery)<br><br>🛠️ [점포 목록을 고치다 점원 명세가 바뀐 이유](../troubleshooting/README.md#case-pagination-contract)<br><br>🛠️ [첫날 위키와 실제 개발 환경의 차이](../troubleshooting/README.md#case-wiki-onboarding)<br><br>🧭 [빈 점포의 영구 삭제 조건을 정한 기준](../troubleshooting/README.md#case-store-deletion) | 🧭 [ALB 무중단 배포 전후 683건 연속 성공](../troubleshooting/README.md#case-alb-rollout)<br><br>🛠️ [상태 검사 실패 후 B만 복구하고 A를 지킨 방법](../troubleshooting/README.md#case-alb-recovery)<br><br>🛠️ [Redis 중단 시 인증 응답을 60초에서 5초로 단축](../troubleshooting/README.md#case-redis-timeout)<br><br>🛠️ [RDS에서 기동을 막은 CHECK 제약](../troubleshooting/README.md#case-rds-check) |

| 🔎 품질 관리와 검증 | 🏪 업무 인수와 화면 보호 |
| :--- | :--- |
| 🧭 [재고가 맞아도 동시 판매 검증을 보류한 이유](../troubleshooting/README.md#case-qa-handoff)<br><br>🧭 [부족 기준과 재고가 같을 때 알림 판정](../troubleshooting/README.md#case-feedback-triage)<br><br>🛠️ [현재고와 버전이 함께 되돌아간 오류 검출](../troubleshooting/README.md#case-seed-ledger)<br><br>🛠️ [인증 실패 가설을 나눠 찾은 계정 격리 결함](../troubleshooting/README.md#case-account-identity) | 🛠️ [추천 이력 화면을 인수하며 찾은 조회 누락](../troubleshooting/README.md#case-recommendation-handoff)<br><br>🛠️ [퇴사한 점원이 남긴 인수인계 글 관리](../troubleshooting/README.md#case-board-moderation)<br><br>🛠️ [다른 탭에서 점포를 바꾼 뒤 이전 매장의 저장 차단](../troubleshooting/README.md#case-store-switch)<br><br>🛠️ [등록 결과를 단정할 수 없는 408과 201](../troubleshooting/README.md#case-store-create-uncertain) |

## 🧭 첫 이슈부터 리뷰까지 위키로 온보딩

서로 다른 팀에서 개발해 온 팀원들이 첫 작업부터 같은 기준을 쓰도록 [협업 위키](https://github.com/heebaek200/stockflow/wiki)를 준비했습니다. 첫날에는 [이슈 확인부터 PR 병합까지의 예시](https://github.com/heebaek200/stockflow/wiki/작업-순서)를 함께 보며 화면과 API를 나눠 맡을 때 요청 경로와 입출력을 어디에 기록할지, PR에 어떤 테스트 결과를 남길지 안내했습니다.

[온보딩](https://github.com/heebaek200/stockflow/wiki/프로젝트-관리-온보딩)에서 강조한 질문은 두 가지였습니다. **AI에 무엇을 구현해 달라고 할 것인가? 그 결과가 맞는지 어떻게 확인할 것인가?** 작업을 맡은 사람이 이슈에 성공 조건과 거절해야 할 요청을 먼저 적고, 리뷰어가 같은 조건으로 구현과 테스트를 대조하도록 했습니다.

공통 기반이 완성된 12월 3일에는 [기존 H2 실행 안내를 개정](https://github.com/heebaek200/stockflow/wiki/최초-개발-절차/_history)해 Docker로 MySQL·Redis·Mailpit을 띄우고 화면과 서버의 통신까지 확인할 수 있게 했습니다. 수동 테스트를 앞두고는 [검증용 계정으로 접속 절차를 재현](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/deployment/issue-130-demo-db-access-setup.md#06-자체-접속-테스트-및-기존-환경-영향-검증)한 뒤 [데모 DB 접속 방법](https://github.com/heebaek200/stockflow/wiki/데모-DB-접속-방법)을 안내했습니다. 이후 [판매 통계 테스트 담당자가 정정과 취소 이력을 직접 조회](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/analytics.md#데모-db-대조--판매-26663)해 대시보드의 재고 수치와 대조했습니다.

## 📐 명세를 어디까지 정하고 구현을 시작할까?

첫 사흘 동안 **일괄 설계 프로토콜**에 따라 [팀 전원이 같은 화면을 보며](https://github.com/heebaek200/stockflow/issues/1) 매장 업무를 구체화했습니다. 예를 들어 우유와 원두는 한 번에 사 두는 기간이 다릅니다. [다음 달 수요와 이번에 주문할 양을 구분](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/decision-log.md#2026-12-01-품목별-발주-커버-기간과-재고-정합성)하고, 일평균 소비량이 같아도 확보할 일수에 따라 추천량이 달라져야 한다는 검증 기준을 세웠습니다.

[초기 설계 리뷰](https://github.com/heebaek200/stockflow/pull/15#issuecomment-7338572128)를 반영하다 보니 품목 유형 변경처럼 개별 기능에서 다룰 문제까지 수정 범위가 넓어졌습니다. 그래서 **지금 결정하지 않으면 여러 담당자가 같은 코드를 다시 작성하게 되는가**를 기준으로 우선순위를 정했습니다. [팀원의 인증 검증 자료](https://github.com/heebaek200/stockflow/pull/16)를 보존하면서 결제 승인 중 취소, 이용권 연장과 환불의 처리 순서, 환경별 DB 제약, 가입과 인증을 먼저 보완했습니다. 나머지 7건은 [기능별로 다시 검토할 목록](https://github.com/heebaek200/stockflow/pull/18#issuecomment-7360759355)에 남겼습니다.

### 🛠️ 기술 검증과 공통 기반 구현을 병행한 방법

12월 2일 [인증·결제·AI 등 기술 검증 과제를 팀원 네 명에게 나눠 맡겼습니다.](https://github.com/heebaek200/stockflow/discussions/8#discussioncomment-20077779) 저는 **고속 구현 프로토콜**에 따라 외부 연동 결과를 기다리지 않아도 되는 공통 기능부터 구현했습니다. 데이터 접근 계층과 공통 응답, 입력 폼을 만들고 이메일 인증부터 가입·로그인·로그아웃까지 연결했습니다. 12월 3일에는 [직접 실행해 확인한 결과](https://github.com/heebaek200/stockflow/issues/19#issuecomment-7361681675)를 남기고 [공통 기반을 병합](https://github.com/heebaek200/stockflow/pull/20)했습니다.

공통 코드는 팀원들이 각자의 검증 결과를 적용할 출발점이 됐습니다. [리뷰에서 확인한 보완점](https://github.com/heebaek200/stockflow/pull/20#issuecomment-7362713233)을 나눠 같은 날 JinwooLeeDev가 [여러 탭의 인증 상태 동기화](https://github.com/heebaek200/stockflow/pull/71), a67286268-oss가 [DB 제약 버전 관리](https://github.com/heebaek200/stockflow/pull/87), life-random이 [공통 오류 처리](https://github.com/heebaek200/stockflow/pull/91)를 보완했습니다.

### ⚖️ 같은 명세를 구현과 검증에 사용한 사례

재고 실사 도중 점원이 원두를 사용하면 점주가 처음 본 수량은 이미 달라져 있습니다. 저는 [실사 규칙](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/business-rules.md#재고와-판매-규칙)을 서버와 화면의 인수 조건으로 나누고 두 이슈에 같은 기능 번호 `INV-004`를 붙였습니다.

| 담당 | 완료를 판단한 기준 |
|---|---|
| [서버 #46](https://github.com/heebaek200/stockflow/issues/46) · a67286268-oss | 재고 버전이 바뀌면 [저장을 거절하고 재고와 변동 이력을 유지](https://github.com/heebaek200/stockflow/pull/142)합니다. |
| [화면 #47](https://github.com/heebaek200/stockflow/issues/47) · yunah111111 | 실측값은 남겨 두고 [최신 재고와 변동 내역을 보여 준 뒤 재확인](https://github.com/heebaek200/stockflow/pull/185)을 받습니다. |
| [통합 검증 #76](https://github.com/heebaek200/stockflow/issues/76) · heebaek200 | 점주와 점원 계정으로 실사와 출고를 겹쳐 실행하고 [첫 저장과 재확인 직후의 DB 이력](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/inventory.md#검증-항목)을 대조했습니다. |

장부에 원두가 100g일 때 실측값 97g을 입력하고, 저장 전에 점원 계정으로 2g을 출고했습니다. 첫 저장에서는 최신 재고 98g이 표시됐고 실사 기록은 생기지 않았습니다. 재확인 뒤에는 **점원 출고 2g과 실사 조정 1g**이 각각 한 번씩 기록됐습니다.

## 🗂️ 팀원이 작업 순서를 스스로 조율할 수 있도록

기능별 담당자를 정하고 나니 일정표에 시작일과 마감일만 적어서는 **누구의 작업을 기다리는지, 그동안 무엇을 할 수 있는지** 알기 어려웠습니다. [12월 3일에 선행 관계와 마일스톤을 도입](https://github.com/heebaek200/stockflow/discussions/92#discussioncomment-20103118)하고, 이슈를 작성할 때 다른 사람의 구현이 필요한 조건을 확인해 `Blocked by`로 연결했습니다.

개발 일정을 [공통 기반](https://github.com/heebaek200/stockflow/milestone/1), [담당 영역 개발](https://github.com/heebaek200/stockflow/milestone/2), [통합 테스트와 피드백](https://github.com/heebaek200/stockflow/milestone/3)의 세 단계로 나누고 각각 마감일을 정했습니다. [GitHub Projects](https://github.com/users/heebaek200/projects/13)에서 **이슈 138건**을 관리했습니다. 136건에 마일스톤을 지정하고 이슈 67건에 `Blocked by` 관계 278개를 연결해 담당자가 선행 작업을 직접 확인할 수 있게 했습니다.

| 작업을 결정할 때 필요한 정보 | 제가 구성한 보기 |
|---|---|
| 오늘 내게 남은 일과 우선순위 | [담당자별 목록](https://github.com/users/heebaek200/projects/13/views/3)에서 완료하거나 계획에서 제외한 이슈를 걸러냈습니다. |
| 다른 팀원의 작업이 끝나는 시점 | [프로젝트 일정](https://github.com/users/heebaek200/projects/13/views/4)에 선행 이슈의 완료 예정일과 후속 이슈의 시작일을 나란히 표시했습니다. |
| 한 기능을 처음부터 끝까지 시험할 수 있는지 | [도메인별 보드](https://github.com/users/heebaek200/projects/13/views/5)에 서버·화면·검증 이슈를 모으고 [작업 보드](https://github.com/users/heebaek200/projects/13/views/2)에서는 각 이슈의 진행 상태를 구분했습니다. |

### 🔗 점원 인증은 먼저 구현하고 이용권 연동까지 확인한 뒤 종료

저는 [점원 계정 #27](https://github.com/heebaek200/stockflow/issues/27)에 [이용권 #67](https://github.com/heebaek200/stockflow/issues/67)을 선행 작업으로 연결했습니다. 인수 조건에는 새 점원의 로그인 성공과 이용권이 없는 점주의 점원 등록 요청 거절을 모두 포함했습니다.

1. **담당자의 제안** — JinwooLeeDev가 [테스트에서만 이용권 판정을 대신 처리하고 인증을 먼저 구현](https://github.com/heebaek200/stockflow/issues/27#issuecomment-7473590584)하겠다고 제안했습니다. 저는 함께 제안한 인증 버전 방식에 동의하고 [여러 서버에서 기존 로그인이 무효화되는지 검증 결과를 남기도록 권했습니다.](https://github.com/heebaek200/stockflow/issues/27#issuecomment-7473697410)
2. **구현과 검증 분리** — [인증 구현 PR #110](https://github.com/heebaek200/stockflow/pull/110)을 병합한 뒤에도 #27은 열어 뒀습니다. yunah111111의 [이용권 PR #116](https://github.com/heebaek200/stockflow/pull/116)이 병합되자 JinwooLeeDev가 테스트 대역을 제거하고 실제 이용권 조회로 다시 검증했습니다.
3. **종료 기준 확인** — [후속 PR #122](https://github.com/heebaek200/stockflow/pull/122)에서 이용권이 유효하면 점원이 생성되고, 미구매·만료·환불 상태라면 요청이 거절되며 계정이나 배정 이력이 남지 않는 것을 확인한 뒤 #27을 닫았습니다.

### 🧭 필수 검증을 남길 때와 기능을 분리할 때

판단 기준은 **이 작업 없이도 사용자가 약속한 업무를 끝낼 수 있는가**였습니다. 이용권이 없는 점주의 점원 등록을 차단하는 일은 인증 기능의 완료 조건이었습니다. 반면 [점주가 자기 계정을 관리](https://github.com/heebaek200/stockflow/issues/225)하려고 닉네임과 비밀번호를 바꾸는 데 회원 탈퇴까지 필요하지는 않았습니다.

[life-random의 탈퇴 제안](../troubleshooting/README.md#case-withdrawal-scope)을 검토하니 재가입 뒤의 점포 소유권과 예약 알림까지 영향을 받았습니다. [시제품 분석과 DB 실험](https://github.com/heebaek200/stockflow/issues/286)을 별도로 남기고, [기존 세션을 차단하고 변경 응답이 끊긴 경우를 구분하는 시험](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925)까지 확인한 뒤 계정 관리 PR을 승인했습니다.

### 🤝 발주 추천 화면을 직접 인계받은 이유

발주 추세와 추천 이력 화면이 완성돼야 후속 리팩터링 네 건을 진행할 수 있었습니다. 담당자가 바뀐 12월 18일에 [기존 인수 조건과 제가 이어받을 범위](https://github.com/heebaek200/stockflow/issues/57#issuecomment-7826236129)를 이슈에 남기고 화면 구현과 API 연동 검증을 맡았습니다.

구현 후 a67286268-oss가 [삭제한 품목의 과거 발주량을 화면에서 찾을 수 없다](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827367702)고 지적했습니다. 제가 신규 추천과 과거 추세에 같은 품목 목록을 사용한 탓이었습니다. [검색 조건을 분리하고 화면·API 명세를 함께 수정](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827760165)했습니다. 리뷰어가 [삭제 품목의 발주량 조회와 신규 추천 제한을 재검증](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827851787)한 뒤 같은 날 화면을 병합했습니다.

12월 21일에는 이 화면을 [공통 목록 조회에 연결](https://github.com/heebaek200/stockflow/issues/139#issuecomment-7904360278)했습니다. [회귀 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/recommendations.test.js#L559-L595)에 원두를 선택한 채 우유를 검색하는 상황을 추가해, 이전 페이지의 응답이 뒤늦게 도착해도 선택한 원두와 새 검색 결과가 유지되는지 확인했습니다.

### 📋 개발 도중 공통 명세가 바뀌었을 때

[점포 목록 리뷰](https://github.com/heebaek200/stockflow/pull/102#issuecomment-7473567563)에서 페이지 번호의 허용 범위가 실제 조회 한계를 넘고, 수정안이 다른 목록의 명세에 반영된 것을 확인했습니다. 모든 담당자가 작업을 멈추고 각자 고치면 같은 규칙을 여러 번 해석해야 했습니다.

그래서 [당시 11개 목록 API의 기준](https://github.com/heebaek200/stockflow/pull/108)을 한곳에 정의해 새 기능부터 적용하고, 진행 중인 기능은 [담당 이슈와 API별로 목록을 작성](https://github.com/heebaek200/stockflow/issues/107)해 병합 뒤 함께 수정하기로 했습니다. 이후 life-random이 [목록 API 15개에 공통 규칙을 적용](https://github.com/heebaek200/stockflow/pull/206)했고, 저는 [화면의 페이지 이동과 검색 조건 처리](https://github.com/heebaek200/stockflow/pull/221)를 통합했습니다. 마지막 페이지의 유일한 항목을 삭제하면 앞 페이지로 돌아가는 동작도 테스트했습니다.

### 💬 보드에 표시되지 않는 판단을 일일 리포트로 공유

점원 인증이 `In Progress`라는 표시만으로는 다른 팀원이 언제 이용권 연동을 도와야 할지 알 수 없었습니다. [GitHub Discussions에 일일 리포트 글을 올리는 작업](https://github.com/heebaek200/stockflow/pull/5)을 자동화하고, 그날 마친 일과 다음 작업을 댓글로 모았습니다. 실제로 인증 담당자의 [12월 7일 기록](https://github.com/heebaek200/stockflow/discussions/112#discussioncomment-20199559)에는 남은 연동 조건이, [8일 기록](https://github.com/heebaek200/stockflow/discussions/126#discussioncomment-20227529)에는 연동 결과와 다음에 맡을 이슈가 남아 있습니다.

오후 5시로 정한 [예약 실행이 누락되거나 퇴근 후에 시작](https://github.com/heebaek200/stockflow/issues/93)돼 [예약 시각을 앞당기고 예비 실행을 추가](https://github.com/heebaek200/stockflow/pull/94)했습니다. 실행할 때마다 당일 글이 있는지 먼저 확인해 중복 게시를 막고, 오후 5시 50분까지 글이 없을 때는 [수동으로 게시하는 절차](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/.github/daily-report-operations.md)를 정리했습니다. [자동 게시 지연 기록](https://github.com/heebaek200/stockflow/discussions/101#discussioncomment-20131364)

[일일 리포트](https://github.com/heebaek200/stockflow/discussions/categories/일일-리포트)에 남긴 80개 이상의 댓글에는 구현 결과와 다음 담당자가 확인할 조건이 함께 담겼습니다. 저도 [통합 테스트 기간의 리포트](https://github.com/heebaek200/stockflow/discussions/287#discussioncomment-20687770)에 병합한 문서와 추가로 점검할 QA 범위를 정리했습니다.

## ☁️ 로그인 세션을 유지하며 백엔드 두 대를 순차 배포

[배포 자동화 이슈 #86](https://github.com/heebaek200/stockflow/issues/86)에서 한 서버를 교체하는 동안 다른 서버가 요청을 처리하도록 구성했습니다. 내부 ALB에서 서버 B를 제외하고 진행 중인 요청이 끝나면 새 이미지를 배포합니다. B가 상태 검사를 통과해야 A를 교체합니다.

| 시연 서버에서 확인한 조건 | 서버 동작 | HTTPS 요청 성공 |
|---|---|---:|
| [정상 배포](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/deployment/issue-86-alb-rolling-deployment.md#14-정상-순차-배포) | B가 정상 복귀한 뒤 A 교체 | **683 / 683건** |
| [B의 상태 검사 실패](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/deployment/issue-86-alb-rolling-deployment.md#15-b의-alb-상태-검사-실패와-복구) | B를 이전 이미지로 복구하고 A는 기존 버전 유지 | **844 / 844건** |

두 실험 모두 로그인 화면과 인증이 필요한 대시보드 API를 반복 호출했습니다. 로그인·계정 조회·세션 갱신을 포함한 집계이며 재로그인은 없었습니다. 검증 범위는 백엔드 교체까지입니다. Nginx와 Redis가 있는 서버 A 전체의 중단은 포함하지 않았습니다.

**기존 세션을 그대로 신뢰할 수 없는 변경**도 있었습니다. QA에서 보고된 갱신 직후 401을 토큰 만료·계정 부재·숫자 ID 재사용으로 나눠 실험했습니다. [이전 로그인으로 새 계정에 접근할 수 있는 조건](https://github.com/heebaek200/stockflow/issues/269#issuecomment-8017807038)을 찾아 UUID를 대조하도록 변경했습니다. [이관 절차](../deployment/db-schema-operations.md)에는 인증 요청 중단과 전체 인증 서버 교체, 재로그인을 명시했습니다.

[배포 제어 코드](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/deploy/demo/rollout.py) · [연속 측정 도구](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/deploy/demo/monitor_rollout.py) · [순차 배포 PR #180](https://github.com/heebaek200/stockflow/pull/180) · [검증 PR #184](https://github.com/heebaek200/stockflow/pull/184)

## 🛠️ 설계와 구현 범위

| 담당 영역 | 직접 진행한 작업 | 관련 PR |
|---|---|---|
| 팀 운영과 설계 | [프로젝트 보드](https://github.com/users/heebaek200/projects/13)에서 일정을 관리하고, 업무 규칙을 화면·API·DB 계약으로 구체화했습니다. [일일 리포트 게시](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/.github/workflows/daily-report.yml)를 자동화했습니다. | [설계 #15](https://github.com/heebaek200/stockflow/pull/15) · [자동화 #5](https://github.com/heebaek200/stockflow/pull/5) |
| 공통 개발 기반 | MySQL·Redis 개발 환경, 공통 응답과 오류 처리, 이메일 가입과 [JWT 세션 관리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/security/LoginSessions.java), React 공통 입력 폼과 CI를 구성했습니다. | [공통 기반 #20](https://github.com/heebaek200/stockflow/pull/20) |
| 공통 UI와 추천 이력 | 라이트·다크 모드 전환 시 입력값을 유지하고, [추천 이력 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/recommendations/RecommendationHistoryPage.jsx)에서 산정 당시의 수량과 근거를 다시 볼 수 있게 했습니다. | [화면 통합 #209](https://github.com/heebaek200/stockflow/pull/209) · [추천 이력 #211](https://github.com/heebaek200/stockflow/pull/211) |
| 인수인계 관리 | 소유 점주의 삭제 권한과 작성자의 수정 권한을 분리했습니다. [동시 삭제 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/HandoverBoardApiIntegrationTest.java)로 최초 삭제자와 삭제 시각이 유지되는지 검증했습니다. | [권한 설계 #260](https://github.com/heebaek200/stockflow/pull/260) · [구현 #264](https://github.com/heebaek200/stockflow/pull/264) |
| 인증과 점포 운영 | 계정 생성 단위 UUID를 확인하고 점포 등록 결과가 불확실하면 입력값을 보존했습니다. 삭제 시점에는 업무 이력을 다시 검사합니다. | [계정 분리 #280](https://github.com/heebaek200/stockflow/pull/280) · [점포 등록과 삭제 #289](https://github.com/heebaek200/stockflow/pull/289) |
| 발주 이력 | 검색한 품목만 표시해도 페이지와 발주 건수를 유지하고, 상세·수정에는 모든 품목을 남겼습니다. | [화면 개선 #282](https://github.com/heebaek200/stockflow/pull/282) |

## 🤝 코드 리뷰와 교차 검증

- **실입고 리뷰**에서 입력 내용이 같은 별도 배송과 동일 요청의 재전송을 구분하도록 [검토 의견](https://github.com/heebaek200/stockflow/pull/161#issuecomment-7615329735)을 남겼습니다. [a67286268-oss](a67286268-oss.md)가 요청 번호를 적용한 뒤 [재전송 결과](https://github.com/heebaek200/stockflow/pull/161#issuecomment-7685295869)와 [저장 거절 후 입력값 보존](https://github.com/heebaek200/stockflow/pull/161#pullrequestreview-6324573466)을 확인했습니다.
- **팀 공통 QA**를 준비하며 [구현 이슈 43건과 초기 수동 테스트 이슈 9건](https://github.com/heebaek200/stockflow/issues/72)을 연결했습니다. [영역별 체크리스트](https://github.com/heebaek200/stockflow/pull/73)에 선행 작업과 기대 결과를 적고, 팀원마다 신규 매장과 60일 이력이 있는 본점을 짝지은 [시연 데이터](https://github.com/heebaek200/stockflow/pull/192)를 준비했습니다. 직접 맡은 [품목·재고 검증](https://github.com/heebaek200/stockflow/pull/237)에서는 수동 19건과 화면 자동 테스트 17건이 통과했고, 추가 시나리오 2건은 보류로 기록했습니다.
- **보류한 검증 인계** — 첫 테스트 때는 [동시 저장과 실제 응답 유실을 확인하지 못했습니다.](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/inventory.md#검증-항목) 두 조건을 [후속 이슈 #242](https://github.com/heebaek200/stockflow/issues/242)로 분리해 life-random에게 맡겼습니다. [다음 날 격리 환경에서 검증한 결과](https://github.com/heebaek200/stockflow/pull/270) 마지막 재고 1개에 대한 동시 판매는 한 건만 성공했고, 입고 응답을 끊은 뒤 같은 요청으로 다시 확인해도 입고 3개가 한 번만 반영됐습니다.

### 🔔 부족 기준이 10개라면 재고가 10개일 때도 알릴까?

[알림 테스트에서 나온 질문](https://github.com/heebaek200/stockflow/issues/243)을 검토해 보니 기준과 같은 수량을 어떻게 판정할지 명세가 모호했습니다. [현장 경험이 있는 팀원과 상의](https://github.com/heebaek200/stockflow/discussions/253#discussioncomment-20618822)한 뒤 재고 화면과 알림 모두 기준과 같으면 정상으로 보고, 부족 기준보다 적거나 과잉 기준보다 많을 때만 해당 상태로 판정하기로 했습니다.

현재 구현이 합의한 조건을 충족해 [판정 기준과 같은 날 재알림 여부를 이슈에 확정](https://github.com/heebaek200/stockflow/issues/243#issuecomment-7940180660)하고 [업무 규칙을 보완](https://github.com/heebaek200/stockflow/pull/252)했습니다. 부족 기준이 10개라면 10개는 정상, 9개부터 부족입니다. 정상으로 회복했다가 같은 날 다시 부족해져도 같은 점포와 품목에는 부족 알림을 한 번만 보냅니다.

### 🔎 여러 기능에서 반복된 이용권 만료를 어떻게 리뷰했을까?

[저장 중 이용권 만료](https://github.com/heebaek200/stockflow/pull/271#issuecomment-8017259128)를 검토하면서 **화면을 열 때 권한이 있어도 저장 직전에는 다를 수 있다**는 조건을 반복해 확인했습니다. yunah111111이 초기 재고와 정정·취소까지 [보완](https://github.com/heebaek200/stockflow/pull/271#issuecomment-8018586758)한 뒤에도 새 기능이 저장보다 먼저 API를 호출하면서 같은 문제가 다른 단계에 나타났습니다.

| 확인한 경로 | 새로 생긴 실패 지점과 리뷰 결과 |
|---|---|
| [a67286268-oss의 수량 비교](https://github.com/heebaek200/stockflow/pull/281#issuecomment-8019016474) | 저장 전 비교 요청에서 권한이 거절되면 기존 저장 화면의 안내까지 도달하지 못했습니다. [권한 거절과 비교 장애를 구별하는 회귀 시험](https://github.com/heebaek200/stockflow/pull/281#pullrequestreview-6490536521)을 확인했습니다. |
| [추천량을 옮긴 뒤 발주 저장](https://github.com/heebaek200/stockflow/pull/300#issuecomment-8138870231) | 저장 직전 재검사에서 권한 오류를 입력 오류로 바꾸고 있었습니다. [만료 사유와 결제 경로, 입력 보존과 추가 저장 차단](https://github.com/heebaek200/stockflow/pull/300#pullrequestreview-6526381860)을 확인했습니다. |

저도 [점포 등록](https://github.com/heebaek200/stockflow/pull/289) 때 응답 상태만 보고 결과를 판단했다가 [동료가 두 예외를 재현](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8134432704)해 [회귀 검사 16건을 추가](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8135037269)했습니다. [재검증](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8135224898)에서 통과한 조건과 여전히 남은 예외를 구분했습니다.

## 🧭 회고 · 팀이 작업을 끝냈다고 판단하는 기준

점원 인증에서는 구현을 먼저 병합해도 됐지만, 재고 동시 판매에서는 마지막 수량만 맞는다고 검증을 끝낼 수 없었습니다. 두 요청이 실제로 겹쳤다는 증거가 필요했습니다. 다음 프로젝트에서는 의존 관계를 등록할 때 **먼저 병합할 범위, 통합 검증 담당자, 종료에 필요한 증거**를 함께 명시하면 이런 확인을 더 일찍 시작할 수 있습니다.

### 💬 팀 운영과 배포에 관한 질문

- [일괄 설계에서 어떤 결정을 먼저 내리고, 어떤 일은 기술 검증과 병행했나요?](../troubleshooting/README.md#case-foundation-delivery)
- [마지막 재고 1개가 정확히 팔렸는데도 동시 판매 검증을 보류한 이유는 무엇인가요?](../troubleshooting/README.md#case-qa-handoff)
- [배포는 실패했는데 HTTPS 요청 844건은 어떻게 모두 성공했나요?](../troubleshooting/README.md#case-alb-recovery)
