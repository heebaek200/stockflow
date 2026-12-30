<a id="member-heebaek200"></a>

# 👤 heebaek200 · StockFlow 포트폴리오

[GitHub](https://github.com/heebaek200) · [목차](#contents) · [사례 19건](#toc-heebaek200) · [전체 사례](../troubleshooting/README.md#case-index) · [서비스 소개](../index.md)

**결제 기능이 완성될 때까지 점원 로그인 개발도 기다려야 할까요?** 5인 팀의 팀장으로서 공통 인증과 데이터 접근 계층을 구현하고, 각자 먼저 개발할 일과 함께 검증할 일을 명세와 [GitHub Projects](https://github.com/users/heebaek200/projects/13)에 구분해 표시했습니다.

<a id="highlights"></a>

## 🎯 대표 성과

| 🗂️ [선행 작업과 이슈 종료 기준](#case-dependency-management) | ☁️ [로그인을 유지한 백엔드 순차 배포](#case-alb-rollout) |
| :--- | :--- |
| GitHub Projects에서 이슈 **139건**을 관리하고 이 중 **68건에 선행 관계 279개**를 연결했습니다. 점원 인증은 먼저 병합하고 이용권 연동까지 검증한 뒤 이슈를 닫았습니다. [결제 복구와 화면 개선](#case-billing-qa-handoff)은 담당자와 완료 조건을 분리했습니다. | 내부 ALB에서 백엔드를 한 대씩 교체했습니다. AWS 시연 환경에서 정상 배포 전후 **683건**, [상태 검사 실패를 유도한 복구 시험](#case-alb-recovery)에서 **844건**의 HTTPS 요청이 모두 재로그인 없이 성공했습니다. |

<a id="contents"></a>

## 🗂️ 포트폴리오 목차

| 🎯 [대표 성과](#highlights) · 🧩 [담당 영역과 구현](#implementation) | 🤝 협업과 검증 |
| :--- | :--- |
| [위키 온보딩](#wiki) · [명세와 공통 기반](#specifications) · [일정과 의존 관계](#coordination) · [로드 밸런싱과 순차 배포](#deployment) | [코드 리뷰와 교차 검증](#review) · [회고](#retrospective) · [주요 질문](#questions) · [구현 PR과 검증 근거](#evidence) |

<a id="toc-heebaek200"></a>

### 🧰 heebaek200 · 사례 목차 19건

[🛠️ 트러블슈팅 12건](#troubleshooting)　·　[🧭 기술적 의사 결정 7건](#decisions)

| 📐 명세와 팀 운영 | ☁️ 배포와 장애 복구 |
| :--- | :--- |
| 🧭 [이용권을 기다리지 않고 점원 인증 개발하기](#case-dependency-management)<br><br>🧭 [기술 검증과 공통 구현을 병행한 기준](#case-foundation-delivery)<br><br>🛠️ [점포 목록을 고치다 점원 명세가 바뀐 이유](#case-pagination-contract)<br><br>🛠️ [첫날 위키와 실제 개발 환경의 차이](#case-wiki-onboarding)<br><br>🧭 [빈 점포의 영구 삭제 조건을 정한 기준](#case-store-deletion) | 🧭 [ALB 무중단 배포 전후 683건 연속 성공](#case-alb-rollout)<br><br>🛠️ [상태 검사 실패 후 B만 복구하고 A를 지킨 방법](#case-alb-recovery)<br><br>🛠️ [서버 교체를 막은 두 가지 사전 검사](#case-deployment-preflight)<br><br>🛠️ [Redis 중단 시 인증 응답을 60초에서 5초로 단축](#case-redis-timeout)<br><br>🛠️ [RDS에서 기동을 막은 CHECK 제약](#case-rds-check) |

| 🔎 품질 관리와 검증 | 🏪 업무 인수와 화면 보호 |
| :--- | :--- |
| 🧭 [재고가 맞아도 동시 판매 검증을 보류한 이유](#case-qa-handoff)<br><br>🧭 [복구 검증과 결제 화면 개선을 나눈 기준](#case-billing-qa-handoff)<br><br>🧭 [부족 기준과 재고가 같을 때 알림 판정](#case-feedback-triage)<br><br>🛠️ [현재고와 버전이 함께 되돌아간 오류 검출](#case-seed-ledger)<br><br>🛠️ [인증 실패 가설을 나눠 찾은 계정 격리 결함](#case-account-identity) | 🛠️ [추천 이력 화면을 인수하며 찾은 조회 누락](#case-recommendation-handoff)<br><br>🛠️ [퇴사한 점원이 남긴 인수인계 글 관리](#case-board-moderation)<br><br>🛠️ [다른 탭에서 점포를 바꾼 뒤 이전 매장의 저장 차단](#case-store-switch)<br><br>🛠️ [등록 결과를 단정할 수 없는 408과 201](#case-store-create-uncertain) |

<a id="implementation"></a>

## 🧩 담당 영역과 구현

<a id="wiki"></a>

### 🧭 첫 이슈부터 리뷰까지 위키로 온보딩

서로 다른 팀에서 개발해 온 팀원들이 첫 작업부터 같은 기준을 쓰도록 [협업 위키](https://github.com/heebaek200/stockflow/wiki)를 준비했습니다. 첫날에는 [이슈 확인부터 PR 병합까지의 예시](https://github.com/heebaek200/stockflow/wiki/작업-순서)를 함께 보며 화면과 API를 나눠 맡을 때 요청 경로와 입출력을 어디에 기록할지, PR에 어떤 테스트 결과를 남길지 안내했습니다.

[온보딩](https://github.com/heebaek200/stockflow/wiki/프로젝트-관리-온보딩)에서 강조한 질문은 두 가지였습니다. **AI에 무엇을 구현해 달라고 할 것인가? 그 결과가 맞는지 어떻게 확인할 것인가?** 작업을 맡은 사람이 이슈에 성공 조건과 거절해야 할 요청을 먼저 적고, 리뷰어가 같은 조건으로 구현과 테스트를 대조하도록 했습니다.

공통 기반이 완성된 12월 3일에는 [기존 H2 실행 안내를 개정](https://github.com/heebaek200/stockflow/wiki/최초-개발-절차/_history)해 Docker로 MySQL·Redis·Mailpit을 띄우고 화면과 서버의 통신까지 확인할 수 있게 했습니다. 수동 테스트를 앞두고는 [검증용 계정으로 접속 절차를 재현](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/deployment/issue-130-demo-db-access-setup.md#06-자체-접속-테스트-및-기존-환경-영향-검증)한 뒤 [데모 DB 접속 방법](https://github.com/heebaek200/stockflow/wiki/데모-DB-접속-방법)을 안내했습니다. 이후 [판매 통계 테스트 담당자가 정정과 취소 이력을 직접 조회](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/analytics.md#데모-db-대조--판매-26663)해 대시보드의 재고 수치와 대조했습니다.

[🔎 첫날 위키와 실제 개발 환경의 차이](#case-wiki-onboarding) · [↑ 포트폴리오 목차](#contents)

<a id="specifications"></a>

### 📐 명세를 어디까지 정하고 구현을 시작할까?

첫 사흘 동안 **일괄 설계 프로토콜**에 따라 [팀 전원이 같은 화면을 보며](https://github.com/heebaek200/stockflow/issues/1) 매장 업무를 구체화했습니다. 예를 들어 우유와 원두는 한 번에 사 두는 기간이 다릅니다. [다음 달 수요와 이번에 주문할 양을 구분](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/decision-log.md#2026-12-01-품목별-발주-커버-기간과-재고-정합성)하고, 일평균 소비량이 같아도 확보할 일수에 따라 추천량이 달라져야 한다는 검증 기준을 세웠습니다.

[초기 설계 리뷰](https://github.com/heebaek200/stockflow/pull/15#issuecomment-7338572128)를 반영하다 보니 품목 유형 변경처럼 개별 기능에서 다룰 문제까지 수정 범위가 넓어졌습니다. 그래서 **지금 결정하지 않으면 여러 담당자가 같은 코드를 다시 작성하게 되는가**를 기준으로 우선순위를 정했습니다. [팀원의 인증 검증 자료](https://github.com/heebaek200/stockflow/pull/16)를 보존하면서 결제 승인 중 취소, 이용권 연장과 환불의 처리 순서, 환경별 DB 제약, 가입과 인증을 먼저 보완했습니다. 나머지 7건은 [기능별로 다시 검토할 목록](https://github.com/heebaek200/stockflow/pull/18#issuecomment-7360759355)에 남겼습니다.

#### 🛠️ 기술 검증과 공통 기반 구현을 병행한 방법

12월 2일 [인증·결제·AI 등 기술 검증 과제를 팀원 네 명에게 나눠 맡겼습니다.](https://github.com/heebaek200/stockflow/discussions/8#discussioncomment-20077779) 저는 **고속 구현 프로토콜**에 따라 외부 연동 결과를 기다리지 않아도 되는 공통 기능부터 구현했습니다. 데이터 접근 계층과 공통 응답, 입력 폼을 만들고 이메일 인증부터 가입·로그인·로그아웃까지 연결했습니다. 12월 3일에는 [직접 실행해 확인한 결과](https://github.com/heebaek200/stockflow/issues/19#issuecomment-7361681675)를 남기고 [공통 기반을 병합](https://github.com/heebaek200/stockflow/pull/20)했습니다.

공통 코드는 팀원들이 각자의 검증 결과를 적용할 출발점이 됐습니다. [리뷰에서 확인한 보완점](https://github.com/heebaek200/stockflow/pull/20#issuecomment-7362713233)을 나눠 같은 날 JinwooLeeDev가 [여러 탭의 인증 상태 동기화](https://github.com/heebaek200/stockflow/pull/71), a67286268-oss가 [DB 제약 버전 관리](https://github.com/heebaek200/stockflow/pull/87), life-random이 [공통 오류 처리](https://github.com/heebaek200/stockflow/pull/91)를 보완했습니다.

#### ⚖️ 같은 명세를 구현과 검증에 사용한 사례

재고 실사 도중 점원이 원두를 사용하면 점주가 처음 본 수량은 이미 달라져 있습니다. 저는 [실사 규칙](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/business-rules.md#재고와-판매-규칙)을 서버와 화면의 인수 조건으로 나누고 두 이슈에 같은 기능 번호 `INV-004`를 붙였습니다.

| 담당 | 완료를 판단한 기준 |
|---|---|
| [서버 #46](https://github.com/heebaek200/stockflow/issues/46) · a67286268-oss | 재고 버전이 바뀌면 [저장을 거절하고 재고와 변동 이력을 유지](https://github.com/heebaek200/stockflow/pull/142)합니다. |
| [화면 #47](https://github.com/heebaek200/stockflow/issues/47) · yunah111111 | 실측값은 남겨 두고 [최신 재고와 변동 내역을 보여 준 뒤 재확인](https://github.com/heebaek200/stockflow/pull/185)을 받습니다. |
| [통합 검증 #76](https://github.com/heebaek200/stockflow/issues/76) · heebaek200 | 점주와 점원 계정으로 실사와 출고를 겹쳐 실행하고 [첫 저장과 재확인 직후의 DB 이력](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/inventory.md#검증-항목)을 대조했습니다. |

장부에 원두가 100g일 때 실측값 97g을 입력하고, 저장 전에 점원 계정으로 2g을 출고했습니다. 첫 저장에서는 최신 재고 98g이 표시됐고 실사 기록은 생기지 않았습니다. 재확인 뒤에는 **점원 출고 2g과 실사 조정 1g**이 각각 한 번씩 기록됐습니다.

[🔎 기술 검증과 공통 구현을 병행한 기준](#case-foundation-delivery) · [↑ 포트폴리오 목차](#contents)

<a id="coordination"></a>

### 🗂️ 팀원이 작업 순서를 스스로 조율할 수 있도록

기능별 담당자를 정하고 나니 일정표에 시작일과 마감일만 적어서는 **누구의 작업을 기다리는지, 그동안 무엇을 할 수 있는지** 알기 어려웠습니다. [12월 3일에 선행 관계와 마일스톤을 도입](https://github.com/heebaek200/stockflow/discussions/92#discussioncomment-20103118)하고, 이슈를 작성할 때 다른 사람의 구현이 필요한 조건을 확인해 `Blocked by`로 연결했습니다.

개발 일정을 [공통 기반](https://github.com/heebaek200/stockflow/milestone/1), [담당 영역 개발](https://github.com/heebaek200/stockflow/milestone/2), [통합 테스트와 피드백](https://github.com/heebaek200/stockflow/milestone/3)의 세 단계로 나누고 각각 마감일을 정했습니다. [GitHub Projects](https://github.com/users/heebaek200/projects/13)에서 **이슈 139건**을 관리했습니다. 137건에 마일스톤을 지정하고 이슈 68건에 `Blocked by` 관계 279개를 연결해 담당자가 선행 작업을 직접 확인할 수 있게 했습니다.

| 작업을 결정할 때 필요한 정보 | 제가 구성한 보기 |
|---|---|
| 오늘 내게 남은 일과 우선순위 | [담당자별 목록](https://github.com/users/heebaek200/projects/13/views/3)에서 완료하거나 계획에서 제외한 이슈를 걸러냈습니다. |
| 다른 팀원의 작업이 끝나는 시점 | [프로젝트 일정](https://github.com/users/heebaek200/projects/13/views/4)에 선행 이슈의 완료 예정일과 후속 이슈의 시작일을 나란히 표시했습니다. |
| 한 기능을 처음부터 끝까지 시험할 수 있는지 | [도메인별 보드](https://github.com/users/heebaek200/projects/13/views/5)에 서버·화면·검증 이슈를 모으고 [작업 보드](https://github.com/users/heebaek200/projects/13/views/2)에서는 각 이슈의 진행 상태를 구분했습니다. |

예를 들어 [결제 복구 검증 #296](https://github.com/heebaek200/stockflow/issues/296)에서 DB에 남은 결제와 화면의 내역이 다르다는 사실이 드러났습니다. [화면 개선 #304](https://github.com/heebaek200/stockflow/issues/304)에 검증 이슈를 선행 작업으로 연결했습니다. 저장 실패를 재현한 팀원과 화면을 고칠 팀원이 같은 결제 ID와 증빙을 보고 [서로 다른 완료 조건](#case-billing-qa-handoff)을 확인할 수 있었습니다.

#### 🔗 점원 인증은 먼저 구현하고 이용권 연동까지 확인한 뒤 종료

저는 [점원 계정 #27](https://github.com/heebaek200/stockflow/issues/27)에 [이용권 #67](https://github.com/heebaek200/stockflow/issues/67)을 선행 작업으로 연결했습니다. 인수 조건에는 새 점원의 로그인 성공과 이용권이 없는 점주의 점원 등록 요청 거절을 모두 포함했습니다.

1. **담당자의 제안** — JinwooLeeDev가 [테스트에서만 이용권 판정을 대신 처리하고 인증을 먼저 구현](https://github.com/heebaek200/stockflow/issues/27#issuecomment-7473590584)하겠다고 제안했습니다. 저는 함께 제안한 인증 버전 방식에 동의하고 [여러 서버에서 기존 로그인이 무효화되는지 검증 결과를 남기도록 권했습니다.](https://github.com/heebaek200/stockflow/issues/27#issuecomment-7473697410)
2. **구현과 검증 분리** — [인증 구현 PR #110](https://github.com/heebaek200/stockflow/pull/110)을 병합한 뒤에도 #27은 열어 뒀습니다. yunah111111의 [이용권 PR #116](https://github.com/heebaek200/stockflow/pull/116)이 병합되자 JinwooLeeDev가 테스트 대역을 제거하고 실제 이용권 조회로 다시 검증했습니다.
3. **종료 기준 확인** — [후속 PR #122](https://github.com/heebaek200/stockflow/pull/122)에서 이용권이 유효하면 점원이 생성되고, 미구매·만료·환불 상태라면 요청이 거절되며 계정이나 배정 이력이 남지 않는 것을 확인한 뒤 #27을 닫았습니다.

#### 🧭 필수 검증을 남길 때와 기능을 분리할 때

판단 기준은 **이 작업 없이도 사용자가 약속한 업무를 끝낼 수 있는가**였습니다. 이용권이 없는 점주의 점원 등록을 차단하는 일은 인증 기능의 완료 조건이었습니다. 반면 [점주가 자기 계정을 관리](https://github.com/heebaek200/stockflow/issues/225)하려고 닉네임과 비밀번호를 바꾸는 데 회원 탈퇴까지 필요하지는 않았습니다.

[life-random의 탈퇴 제안](life-random.md#case-withdrawal-scope)을 검토하니 재가입 뒤의 점포 소유권과 예약 알림까지 영향을 받았습니다. [시제품 분석과 DB 실험](https://github.com/heebaek200/stockflow/issues/286)을 별도로 남기고, [기존 세션을 차단하고 변경 응답이 끊긴 경우를 구분하는 시험](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925)까지 확인한 뒤 계정 관리 PR을 승인했습니다.

#### 🤝 발주 추천 화면을 직접 인계받은 이유

발주 추세와 추천 이력 화면이 완성돼야 후속 리팩터링 네 건을 진행할 수 있었습니다. 담당자가 바뀐 12월 18일에 [기존 인수 조건과 제가 이어받을 범위](https://github.com/heebaek200/stockflow/issues/57#issuecomment-7826236129)를 이슈에 남기고 화면 구현과 API 연동 검증을 맡았습니다.

구현 후 a67286268-oss가 [삭제한 품목의 과거 발주량을 화면에서 찾을 수 없다](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827367702)고 지적했습니다. 제가 신규 추천과 과거 추세에 같은 품목 목록을 사용한 탓이었습니다. [검색 조건을 분리하고 화면·API 명세를 함께 수정](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827760165)했습니다. 리뷰어가 [삭제 품목의 발주량 조회와 신규 추천 제한을 재검증](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827851787)한 뒤 같은 날 화면을 병합했습니다.

12월 21일에는 이 화면을 [공통 목록 조회에 연결](https://github.com/heebaek200/stockflow/issues/139#issuecomment-7904360278)했습니다. [회귀 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/recommendations.test.js#L559-L595)에 원두를 선택한 채 우유를 검색하는 상황을 추가해, 이전 페이지의 응답이 뒤늦게 도착해도 선택한 원두와 새 검색 결과가 유지되는지 확인했습니다.

#### 📋 개발 도중 공통 명세가 바뀌었을 때

[점포 목록 리뷰](https://github.com/heebaek200/stockflow/pull/102#issuecomment-7473567563)에서 페이지 번호의 허용 범위가 실제 조회 한계를 넘고, 수정안이 다른 목록의 명세에 반영된 것을 확인했습니다. 모든 담당자가 작업을 멈추고 각자 고치면 같은 규칙을 여러 번 해석해야 했습니다.

그래서 [당시 11개 목록 API의 기준](https://github.com/heebaek200/stockflow/pull/108)을 한곳에 정의해 새 기능부터 적용하고, 진행 중인 기능은 [담당 이슈와 API별로 목록을 작성](https://github.com/heebaek200/stockflow/issues/107)해 병합 뒤 함께 수정하기로 했습니다. 이후 life-random이 [목록 API 15개에 공통 규칙을 적용](https://github.com/heebaek200/stockflow/pull/206)했고, 저는 [화면의 페이지 이동과 검색 조건 처리](https://github.com/heebaek200/stockflow/pull/221)를 통합했습니다. 마지막 페이지의 유일한 항목을 삭제하면 앞 페이지로 돌아가는 동작도 테스트했습니다.

#### 💬 보드에 표시되지 않는 판단을 일일 리포트로 공유

점원 인증이 `In Progress`라는 표시만으로는 다른 팀원이 언제 이용권 연동을 도와야 할지 알 수 없었습니다. [GitHub Discussions에 일일 리포트 글을 올리는 작업](https://github.com/heebaek200/stockflow/pull/5)을 자동화하고, 그날 마친 일과 다음 작업을 댓글로 모았습니다. 실제로 인증 담당자의 [12월 7일 기록](https://github.com/heebaek200/stockflow/discussions/112#discussioncomment-20199559)에는 남은 연동 조건이, [8일 기록](https://github.com/heebaek200/stockflow/discussions/126#discussioncomment-20227529)에는 연동 결과와 다음에 맡을 이슈가 남아 있습니다.

오후 5시로 정한 [예약 실행이 누락되거나 퇴근 후에 시작](https://github.com/heebaek200/stockflow/issues/93)돼 [예약 시각을 앞당기고 예비 실행을 추가](https://github.com/heebaek200/stockflow/pull/94)했습니다. 실행할 때마다 당일 글이 있는지 먼저 확인해 중복 게시를 막고, 오후 5시 50분까지 글이 없을 때는 [수동으로 게시하는 절차](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/.github/daily-report-operations.md)를 정리했습니다. [자동 게시 지연 기록](https://github.com/heebaek200/stockflow/discussions/101#discussioncomment-20131364)

[일일 리포트](https://github.com/heebaek200/stockflow/discussions/categories/일일-리포트) 21편에 팀원들이 남긴 댓글 93개에는 구현 결과와 다음 담당자가 확인할 조건이 함께 담겼습니다. 저도 [통합 테스트 기간의 리포트](https://github.com/heebaek200/stockflow/discussions/287#discussioncomment-20687770)에 병합한 문서와 추가로 점검할 QA 범위를 정리했습니다. [12월 29일 리포트](https://github.com/heebaek200/stockflow/discussions/313#discussioncomment-20864987)에는 시연 DB 재적재와 검증, 기술 문서 정리, 최종 발표 준비 상황을 남겼습니다.

[🔎 이용권을 기다리지 않고 점원 인증 개발하기](#case-dependency-management) · [↑ 포트폴리오 목차](#contents)

<a id="deployment"></a>

### ☁️ 로그인 세션을 유지하며 백엔드 두 대를 순차 배포

[배포 자동화 이슈 #86](https://github.com/heebaek200/stockflow/issues/86)에서 한 서버를 교체하는 동안 다른 서버가 요청을 처리하도록 구성했습니다. 내부 ALB에서 서버 B를 제외하고 진행 중인 요청이 끝나면 새 이미지를 배포합니다. B가 상태 검사를 통과해야 A를 교체합니다.

| 시연 서버에서 확인한 조건 | 서버 동작 | HTTPS 요청 성공 |
|---|---|---:|
| [정상 배포](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/deployment/issue-86-alb-rolling-deployment.md#14-정상-순차-배포) | B가 정상 복귀한 뒤 A 교체 | **683 / 683건** |
| [B의 상태 검사 실패](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/deployment/issue-86-alb-rolling-deployment.md#15-b의-alb-상태-검사-실패와-복구) | B를 이전 이미지로 복구하고 A는 기존 버전 유지 | **844 / 844건** |

두 실험 모두 로그인 화면과 인증이 필요한 대시보드 API를 반복 호출했습니다. 로그인·계정 조회·세션 갱신을 포함한 집계이며 재로그인은 없었습니다. 검증 범위는 백엔드 교체까지입니다. Nginx와 Redis가 있는 서버 A 전체의 중단은 포함하지 않았습니다.

**기존 세션을 그대로 신뢰할 수 없는 변경**도 있었습니다. QA에서 보고된 갱신 직후 401을 토큰 만료·계정 부재·숫자 ID 재사용으로 나눠 실험했습니다. [이전 로그인으로 새 계정에 접근할 수 있는 조건](https://github.com/heebaek200/stockflow/issues/269#issuecomment-8017807038)을 찾아 UUID를 대조하도록 변경했습니다. [이관 절차](../deployment/db-schema-operations.md)에는 인증 요청 중단과 전체 인증 서버 교체, 재로그인을 명시했습니다.

[배포 제어 코드](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/deploy/demo/rollout.py) · [연속 측정 도구](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/deploy/demo/monitor_rollout.py) · [순차 배포 PR #180](https://github.com/heebaek200/stockflow/pull/180) · [검증 PR #184](https://github.com/heebaek200/stockflow/pull/184)

#### 🗃️ 시연 데이터는 왜 서비스를 멈추고 다시 넣었을까?

화면을 배포할 때는 기존 로그인을 이어 가야 했고, 수동 테스트를 끝낸 뒤 시연 데이터를 처음부터 다시 넣을 때는 이전 로그인으로 새 데이터를 볼 수 없어야 했습니다. [시연 환경 초기화](../deployment/aws-demo-operations.md#시연-db-초기화) 때는 두 서버의 쓰기를 모두 멈췄습니다. [Redis에서 로그인·인증 상태를 정리](https://github.com/heebaek200/stockflow/blob/c71a86b643f793ba902f262dbac51adb4b495c08/scripts/demo-data/reset-redis.lua)하고, 대상 DB와 잔여 연결 수 등 [실행 조건을 확인한 뒤에만](https://github.com/heebaek200/stockflow/blob/c71a86b643f793ba902f262dbac51adb4b495c08/scripts/demo-data/reset.sql) 업무 데이터를 비웠습니다. 스키마 적용 이력과 결제사 기준 코드는 남겼습니다.

[시연 데이터 통합 테스트 9건](https://github.com/heebaek200/stockflow/pull/310)에는 평소처럼 적재 파일을 다시 실행했을 때 담당자가 수정한 점포와 추가한 거래처가 유지되는지 확인하는 과정도 넣었습니다. [명시적으로 초기화하고 다시 적재한 시험](https://github.com/heebaek200/stockflow/blob/c71a86b643f793ba902f262dbac51adb4b495c08/src/test/java/com/stockflow/stockflow/demo/DemoSeedIntegrationTest.java#L226-L267)에서는 이전 점주·점원 토큰으로 계정 조회와 재발급이 거절됐습니다. [시연 환경](https://github.com/heebaek200/stockflow/issues/200)에서는 백엔드 두 대와 Nginx를 다시 기동하고 기존 계정으로 새로 로그인해 화면이 열리는지 확인했습니다.

[🔎 ALB 무중단 배포 전후 683건 연속 성공](#case-alb-rollout) · [↑ 포트폴리오 목차](#contents)

<a id="troubleshooting"></a>

## 🛠️ 트러블슈팅 · 12건

<a id="case-pagination-contract"></a>

### 🛠️ 점포 목록을 고치다가 점원 목록의 명세까지 바뀐 이유

> [**heebaek200**](#member-heebaek200) 명세 정비·화면 이관 [#108](https://github.com/heebaek200/stockflow/pull/108) [#221](https://github.com/heebaek200/stockflow/pull/221) · [life-random](life-random.md) 공통 검증 구현 [#206](https://github.com/heebaek200/stockflow/pull/206) · [a67286268-oss](a67286268-oss.md) 게시판 수동 검증 [#255](https://github.com/heebaek200/stockflow/pull/255)

점포 목록의 페이지 상한을 바로잡는 PR에서 정작 **점포 목록은 이전 명세를 유지했고 점원 목록의 기준이 바뀌었습니다.** 팀장으로서 한 문단을 다시 고쳐도 다른 담당자가 같은 문제를 겪을 수 있다고 판단했습니다. 페이지 규칙을 관리하는 위치와 기존 기능에 적용하는 순서를 함께 바꿨습니다.

#### 🔎 구현과 설계가 갈라진 두 지점

[점포 목록 재리뷰](https://github.com/heebaek200/stockflow/pull/102#issuecomment-7473567563) 당시 [API 계약서 변경본](https://github.com/heebaek200/stockflow/blob/f6832316529b3992de35b6f648b9435cb658c8c5/docs/api-design.md#L524-L539)과 실제 응답을 대조했습니다.

| 확인 대상 | 기대한 동작 | 당시 확인한 차이 |
| --- | --- | --- |
| `GET /api/stores` | 구현한 점포 목록의 상한을 명시 | `GET /api/staff`의 설명에 상한이 들어갔습니다. |
| 범위를 벗어난 `page` | 공통 검증 오류와 잘못된 필드를 구분 | 문서에 필드 오류 `OUT_OF_RANGE`를 최상위 오류로 적었습니다. |

페이지 번호가 32비트 정수에 들어와도 페이지 크기를 곱한 조회 시작 위치는 한도를 넘을 수 있습니다. 최대 크기 100을 적용하면 `21,474,836 × 100 = 2,147,483,600`이고, 다음 페이지는 2,147,483,700으로 상한 2,147,483,647을 넘습니다. [상한을 논의한 이슈](https://github.com/heebaek200/stockflow/issues/106#issuecomment-7474013710)에서 페이지 크기를 바꿔도 같은 번호의 유효성이 달라지지 않도록 고정 상한을 택했습니다.

#### 🧭 개발 중인 기능을 어떻게 옮겼나

1. **명세의 기준을 한곳에 뒀습니다.** [설계 변경 #108](https://github.com/heebaek200/stockflow/pull/108)에서 당시 11개 목록 API가 [공통 페이지 조회 규칙](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/api-design.md#공통-페이지-조회)을 참조하도록 했습니다. 각 API에는 해당 업무의 필터와 정렬 조건이 남았습니다.
2. **진행 중인 작업을 추적했습니다.** 새 기능은 변경된 규칙으로 시작하고, 이미 구현 중인 API는 [담당 이슈와 적용 대상 목록 #107](https://github.com/heebaek200/stockflow/issues/107)에 남겼습니다. 여러 개발자가 같은 검증 코드를 동시에 손대는 상황을 피하고 병합 뒤 한 번에 옮길 범위를 정했습니다.
3. **역할을 나눠 적용했습니다.** life-random이 [서버의 15개 목록 API와 화면 상한 검사](https://github.com/heebaek200/stockflow/pull/206)를 공통화했습니다. 저는 [목록별 적용 범위](https://github.com/heebaek200/stockflow/issues/139#issuecomment-7904360278)를 확정하고 [검색 조건과 페이지 이동 처리](https://github.com/heebaek200/stockflow/pull/221)를 통합했습니다. 11개는 명세 정비 시점, 15개는 구현 이관 시점의 대상 수입니다.

고정 상한을 두면 한 페이지에 한 건씩 조회할 때도 더 큰 페이지 번호를 쓸 수 없습니다. 대신 화면에서 표시 건수를 바꿔도 번호의 상한이 일정하고, 서버와 화면 모두 조회 전에 같은 기준으로 요청을 거절할 수 있습니다.

#### 🧪 같은 규칙으로 다시 확인하기

조회 권한이 있는 계정으로 점포·점원 목록에 아래 조건을 적용합니다. 화면의 첫 페이지는 API의 `page=0`입니다.

| 입력 | 확인할 결과 |
| --- | --- |
| `page=21474836&size=100` | 유효한 요청입니다. 해당 구간에 자료가 없으면 `200`과 빈 목록을 받습니다. |
| `page=21474837&size=1` | 크기가 작아도 `400 VALIDATION_FAILED`입니다. `errors[].field`는 `page`, `errors[].code`는 `OUT_OF_RANGE`입니다. |
| `page=abc` | 정수 형식 오류이므로 `400 INVALID_REQUEST`입니다. |

[서버 경계값 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/_core/pagination/PaginationRequestTest.java)와 [화면 상한 검사](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/ownerBoard.test.js)는 최대 페이지와 그다음 페이지를 구분합니다. [게시판 수동 테스트 BOARD-09](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/board.md#board-09-작성자별-초기-건수)에서는 동명 작성자의 글 21건을 찾고 2페이지의 유일한 글을 삭제했습니다. 검색어를 유지한 채 1페이지로 돌아왔습니다.

이 변경은 요청을 처리할 수 있는 범위와 화면 이동을 맞춥니다. 깊은 페이지의 조회 비용은 [게시판 실행 계획과 측정](JinwooLeeDev.md#board-result)에서 별도로 다뤘습니다.

[↑ 사례 목차](#toc-heebaek200) · [명세와 공통 기반](#specifications) · [포트폴리오 목차](#contents)

<a id="case-recommendation-handoff"></a>

### 🛠️ 후속 작업 네 건이 기다리던 화면을 인수하고 놓친 조회 경로 찾기

> [**heebaek200**](#member-heebaek200) 추천 이력 화면 인수·구현 [#211](https://github.com/heebaek200/stockflow/pull/211) · [a67286268-oss](a67286268-oss.md) 삭제 품목 조회 경로 리뷰

발주 추천 화면을 인수해 실제 API까지 연결했지만, 과거에 발주했던 원두를 삭제하자 그 품목의 월별 발주량을 찾을 수 없었습니다. 서버에는 기록이 남아 있었습니다. 인수 조건을 그대로 유지한 덕분에 리뷰어가 **과거 발주 조회와 신규 추천의 대상이 다르다**는 점을 짚을 수 있었습니다.

#### 📋 담당자가 바뀌어도 남겨야 할 기준

12월 18일 당시 [화면 접근 제어](https://github.com/heebaek200/stockflow/issues/120), [비동기 요청](https://github.com/heebaek200/stockflow/issues/138), [목록 조회](https://github.com/heebaek200/stockflow/issues/139), [UI 공통화](https://github.com/heebaek200/stockflow/issues/140)는 대상 화면의 구현과 병합을 기다리고 있었습니다. 각 담당자가 미완성 화면을 전제로 작업하면 통합할 때 기준이 달라질 수 있었습니다.

[인수 기록 #57](https://github.com/heebaek200/stockflow/issues/57#issuecomment-7826236129)에 제가 맡을 범위를 월별 추세와 추천 이력 목록·상세 구현, 실제 API 연결, 오류·권한·빈 상태 검증, PR 작성까지로 남겼습니다. 이전 작업에서 얻은 정보는 별도 브랜치나 이슈 댓글로 공유할 수 있게 했습니다. 인수 이후에도 리뷰 기준은 원래 이슈의 인수 조건을 따랐습니다.

#### 🔍 서버는 찾을 수 있는데 화면은 왜 찾지 못했나

[첫 리뷰](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827367702)에서 a67286268-oss가 삭제 품목을 조회할 수 있는 [발주 추세 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/OrderTrendService.java)와 화면의 선택지를 비교했습니다. 저는 신규 추천을 위한 활성 품목 목록을 추세 화면에서도 사용했습니다. 삭제된 품목은 API에 ID를 보낼 기회조차 없었습니다.

단순히 추천 이력이 있는 품목을 합쳐도 **추천 없이 직접 발주한 원두**는 여전히 빠집니다. [수정 내역](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827760165)에 따라 검색 목적을 세 갈래로 나눴습니다.

| 사용자가 하려는 일 | 선택 가능한 품목 |
| --- | --- |
| 새 발주 추천 받기 | 현재 활성 상태인 품목 |
| 이전 추천 결과 다시 보기 | 해당 점포에 추천 이력이 남은 품목. `purpose=HISTORY`로 검색합니다. |
| 월별 실제 발주량 확인 | 유효한 발주 기록이 있는 품목. `purpose=TREND`로 검색하며 추천을 받은 적이 없어도 됩니다. |

[품목 검색 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/recommendations/HistoryItemSearch.jsx)은 서버에서 한 페이지씩 가져옵니다. [월별 추세 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/recommendations/OrderTrend.jsx)에서 다른 품목을 고르면 앞서 추천한 품목의 권장량은 숨깁니다.

#### 🧪 인수 뒤 다시 확인한 사용자 동선

1. 테스트 점포에서 추천을 받지 않은 품목을 직접 발주하고 그 품목을 삭제합니다.
2. 신규 추천 목록에서 제외됐는지 확인한 뒤 **발주 추세 품목 검색**에서 같은 이름을 찾아 월별 실제 수량을 확인합니다.
3. 마지막 유효 발주까지 삭제하면 추세 검색 후보에서도 빠지는지 확인합니다.

[동료의 재검증](https://github.com/heebaek200/stockflow/pull/211#issuecomment-7827851787)에서 세 조건과 활성 품목이 없는 만료 점주의 조회가 모두 확인됐습니다. 12월 21일 [공통 목록 처리에 연결](https://github.com/heebaek200/stockflow/pull/221)한 뒤에는 [회귀 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/recommendations.test.js)로 원두를 선택한 채 우유를 검색하고, 늦게 도착한 응답이 현재 선택과 새 검색 결과를 덮지 않는지 확인했습니다. 인계에서 정한 범위가 후속 공통화 때도 동작을 비교할 기준이 됐습니다.

[↑ 사례 목차](#toc-heebaek200) · [일정과 의존 관계](#coordination) · [포트폴리오 목차](#contents)

<a id="case-wiki-onboarding"></a>

### 🛠️ 첫날 위키와 공통 기반의 실행 환경이 달라졌습니다

> [**heebaek200**](#member-heebaek200) 위키 개정·예비 계정 검증 [#156](https://github.com/heebaek200/stockflow/pull/156) · [a67286268-oss](a67286268-oss.md) 판매 원장 대조 [#222](https://github.com/heebaek200/stockflow/pull/222)

11월 30일 팀의 최초 개발 안내는 H2를 기준으로 작성했습니다. 12월 3일 공통 기반을 병합할 시점에는 MySQL이 업무 데이터를, Redis가 로그인 상태를, Mailpit이 개발용 인증 메일을 담당했습니다. 팀원이 첫날 안내만 따르면 서버 기동과 가입 완료 사이에 공백이 생겼습니다.

**온보딩 완료 기준을 팀원이 직접 확인할 수 있는 동작으로 바꿨습니다.** 로컬 의존 서비스를 준비하고, 화면에서 API를 호출해 인증 메일을 확인하고, 프로젝트 테스트를 실행하는 순서로 위키를 개정했습니다. 공용 시연 DB 접근은 별도 안내로 분리했습니다.

시연 전에는 팀원과 같은 권한의 예비 계정으로 위키의 접속 절차를 처음부터 따라 했습니다. 검증 계정으로 MySQL Workbench에 접속해 허용 범위를 확인했습니다. 이후 판매 통계 담당자는 화면에 나타난 판매 정정과 취소가 원장에 어떻게 남았는지 직접 대조했습니다. 팀원에게 접속에 필요한 자료를 전달한 뒤 **화면과 원장의 차이를 스스로 확인할 수 있는지**까지 점검한 사례입니다.

[개발 안내 개정 이력](https://github.com/heebaek200/stockflow/wiki/최초-개발-절차/_history) · [위키 온보딩](https://github.com/heebaek200/stockflow/wiki/프로젝트-관리-온보딩) · [예비 계정 검증](../deployment/issue-130-demo-db-access-setup.md#demo-db-access-check) · [판매 원장 대조](../qa/analytics.md#monthly-sales-db-check)

[↑ 사례 목차](#toc-heebaek200) · [위키 온보딩](#wiki) · [포트폴리오 목차](#contents)

<a id="case-board-moderation"></a>

### 🛠️ 퇴사한 점원이 남긴 인수인계 글은 누가 관리할까?

> [**heebaek200**](#member-heebaek200) 관리 권한 설계·구현 [#264](https://github.com/heebaek200/stockflow/pull/264) · [a67286268-oss](a67286268-oss.md) 계정 삭제 후 게시판 검증 [#255](https://github.com/heebaek200/stockflow/pull/255)

계정을 삭제해도 다음 근무자에게 필요한 인수인계 기록은 남습니다. 처음에는 작성자만 글을 고치거나 삭제할 수 있도록 설계했습니다. 그런데 작성자가 더 이상 로그인할 수 없으면 **점포 안에 해당 글을 정리할 수 있는 사람이 한 명도 남지 않았습니다.**

#### 🔎 테스트가 통과했는데도 정책에 빈틈이 있었습니다

a67286268-oss가 [게시판 QA #255](https://github.com/heebaek200/stockflow/pull/255)에서 점원으로 글과 댓글을 남기고 계정을 삭제했습니다. [BOARD-08](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/board.md#board-08-점원-계정-삭제)에서는 이전 세션이 차단되고, 이름이 같은 새 점원이 과거 기록을 수정하지 못했습니다. 기존 요구사항대로 동작했지만, 잘못된 인수인계가 남았을 때 누구에게 삭제를 요청해야 할지는 정해 두지 않았습니다.

[정책 검토 #256](https://github.com/heebaek200/stockflow/issues/256)에서 작성자인 것처럼 내용을 고치는 권한과 자기 점포에서 글을 내릴 권한을 분리했습니다. [설계 변경 #260](https://github.com/heebaek200/stockflow/pull/260)을 먼저 반영하고 [구현 #261](https://github.com/heebaek200/stockflow/issues/261)에서 화면·서버·저장 기록을 같은 기준에 맞췄습니다.

#### ⚖️ 원문과 삭제 책임을 함께 보존하기

| 행위 | 정책과 확인 결과 |
| --- | --- |
| 소유 점주가 다른 사람의 글·댓글을 수정 | 여전히 작성자만 수정할 수 있어 `403`으로 거절했습니다. |
| 소유 점주가 자기 점포의 점원 글·댓글을 삭제 | 작성자 계정이 삭제돼도 `204`로 처리했습니다. 첫 결제 전·유효·만료 모두 같습니다. |
| 다른 점포의 글이나 부모가 다른 댓글을 삭제 | `404`로 거절했습니다. 같은 이름의 새 점원도 이전 작성자의 권한을 받지 않습니다. |

화면은 `mine`과 `canDelete`로 두 버튼을 구분합니다. [게시판 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/board/service/HandoverBoardService.java)는 글과 아직 남은 댓글을 한 트랜잭션에서 논리 삭제합니다. 원문과 작성자는 유지하고, 점주가 삭제하면 삭제한 점주 ID와 시각을 남깁니다. 이미 삭제된 댓글의 기록은 덮어쓰지 않습니다.

#### 🧪 동시 삭제까지 검증한 방법

[권한·동시성 통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/HandoverBoardApiIntegrationTest.java)에서는 작성 점원과 소유 점주가 같은 글 또는 댓글을 삭제하게 했습니다. 첫 요청이 커밋되기 전 다음 요청이 잠금을 기다리도록 만들고 먼저 실행할 사람을 바꿨습니다. [PR #264의 검증표](https://github.com/heebaek200/stockflow/pull/264)에서 대상 두 종류와 선행 계정 두 종류를 조합해 각각 5회 실행했습니다. 첫 요청은 `204`, 기다리던 요청은 `404`였고 처음 삭제한 사람과 시각이 유지됐습니다.

#### 🗓️ 과거 QA 결과를 고치지 않은 이유

정책을 바꾸면서 최초 QA 문서에 새 권한과 앞으로 확인할 조건을 덧붙이자, 실제 시험한 시점과 적용한 정책을 구별하기 어려워졌습니다. 기존 문서를 복원하고 [수동 테스트 가이드](../qa/README.md)에 원본 보존 원칙을 명시했습니다. 변경 후의 권한 검증표는 #264에 남겼습니다.

저장소 루트에서 아래 두 시점을 비교하면 최초 QA와 정책 적용 후의 원본이 같은지 확인할 수 있습니다. 비교 결과 변경된 줄은 없었습니다.

```sh
git diff 542d197 50ddb60 -- docs/qa/board.md
```

이렇게 해야 당시 통과한 계정 분리 검사와 새로 추가한 점주 관리 권한의 검증을 각각 추적할 수 있습니다. [12월 23일 작업 기록](https://github.com/heebaek200/stockflow/discussions/276#discussioncomment-20653893)

[↑ 사례 목차](#toc-heebaek200) · [구현 PR과 검증 근거](#evidence) · [포트폴리오 목차](#contents)

<a id="case-store-create-uncertain"></a>

### 🛠️ 점포 등록 응답이 201인데 왜 성공 화면으로 보내지 않을까?

> [**heebaek200**](#member-heebaek200) 점포 등록 명세 [#229](https://github.com/heebaek200/stockflow/issues/229#issuecomment-8022325878) · 구현과 검증 [#289](https://github.com/heebaek200/stockflow/pull/289)

점주가 가입 직후 점포를 등록했습니다. 저장 중 응답이 끊겼을 때 입력값을 복원해 주면 편리하지만, 저장된 사실을 모른 채 다시 등록하면 같은 점포가 두 개 생길 수 있습니다. [등록 성공 뒤 연속 클릭을 막는 처리](life-random.md#case-store-create)는 성공 여부를 알 수 있을 때 작동합니다.

화면 테스트 604건이 통과한 뒤 life-random이 [모의 응답 두 가지로 문제를 재현](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8134432704)했습니다. 저는 모든 4xx를 확정 실패로 보고, 반대로 성공 응답에 객체만 있으면 점포가 생성됐다고 가정했습니다.

| 모의 응답 | 기존 화면 | 수정한 판단 |
|---|---|---|
| HTML 본문의 408 | 점포 목록 확인 안내가 사라짐 | 저장 여부 미확정. 입력과 목록 링크 유지 |
| 점포 ID 없는 201 | 잘못된 성공 안내와 첫 설정 이동 | 저장 여부 미확정. 이동하지 않고 목록에서 확인 |
| 계약과 일치하는 등록 거절 | 입력 보존 | 거절 사유를 고쳐 재제출 가능 |
| 유효한 점포 ID를 포함한 정상 등록 | 첫 설정으로 이동 | 양의 64비트 정수 범위와 정밀도를 지켜 전달 |

[등록 화면](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/pages/stores/StoreCreatePage.jsx)에서 응답의 상태·오류 코드와 ID를 확인하도록 바꿨습니다. 미확정일 때 같은 탭으로 돌아와도 입력과 확인 경로를 유지하고 앱에서 요청을 다시 보내지 않습니다. [회귀 검사 16건을 추가](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8135037269)한 뒤 [같은 리뷰어가 두 실패 조건과 화면 620건·서버 24건을 재검증](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8135224898)했습니다.

**남은 경계**도 확인했습니다. 브라우저가 연결을 재사용할 때 408을 자체 재시도할 수 있고, 등록 API에는 중복 방지 키가 없습니다. 유효한 ID를 담은 202나 본문과 HTTP 상태가 모순되는 201은 여전히 성공으로 처리될 수 있습니다.

[↑ 사례 목차](#toc-heebaek200) · [구현 PR과 검증 근거](#evidence) · [포트폴리오 목차](#contents)

<a id="case-account-identity"></a>

### 🛠️ 갱신 직후 401을 조사하다 새 계정으로 이어지는 이전 로그인을 찾았습니다

> [**heebaek200**](#member-heebaek200) 계정 격리 검증 설계 [#269](https://github.com/heebaek200/stockflow/issues/269) · 세션 검증과 이관 [#280](https://github.com/heebaek200/stockflow/pull/280)

로컬 QA에서 토큰 갱신은 200이었지만 바로 이어진 계정 조회는 401이었습니다. [앞선 인증 시험](https://github.com/heebaek200/stockflow/pull/267)에서는 토큰이 만료돼도 복구됐습니다. 두 결과의 차이를 좁히기 위해 **토큰의 수명과 계정의 수명을 따로 바꿔 봤습니다.**

격리된 MySQL 8.4와 Redis 7.4에서 점주와 점원으로 로그인한 뒤 Redis 세션을 유지하고 DB의 계정 상태를 바꿨습니다. 새 계정을 만들 때는 이전과 같은 숫자 ID를 받도록 했습니다.

| 조건 | 수정 전 | UUID 대조 후 |
|---|---|---|
| 액세스 토큰만 만료 | 두 역할 모두 조회 401 → 갱신 200 → 원래 계정 조회 200 | 같은 경로로 정상 복구 |
| 계정 삭제 | 점주는 갱신 200 뒤 조회 401, 점원은 갱신부터 401 | 두 역할 모두 이전 세션의 조회·갱신 거절 |
| 같은 숫자 ID로 새 계정 생성 | 두 역할 모두 이전 세션에서 새 계정 조회 가능 | 이전 세션은 401, 새 로그인으로 갱신·조회 성공 |

점주 갱신은 Redis만 확인했고 점원 갱신은 DB의 인증 버전도 읽었습니다. 하지만 새 계정은 같은 초기 버전을 받을 수 있습니다. [수정 전 시험](https://github.com/heebaek200/stockflow/issues/269#issuecomment-8017807038)에서 두 역할의 계정 분리 검사가 모두 실패해 **같은 ID를 다시 사용해도 이전 로그인이 새 계정에 접근할 수 없을 것**을 인수 조건에 추가했습니다. 처음 보고된 401의 계정 유형과 토큰은 남아 있지 않아 당시 원인은 단정할 수 없습니다.

계정 생성 때마다 `account_uuid`를 발급하고 조회와 갱신 모두에서 [로그인 당시의 값과 대조](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/account/security/AccountAuthentication.java)했습니다. [수정 후 재현 시험 8건](https://github.com/heebaek200/stockflow/issues/269#issuecomment-8017979004)이 통과했고, [life-random의 독립 검증](https://github.com/heebaek200/stockflow/pull/280#pullrequestreview-6491637487)에서는 UUID가 없는 세션도 갱신 쿠키를 교체하지 않고 거절했습니다. [기존 DB 이관](../deployment/db-schema-operations.md)에는 전체 인증 서버 교체와 재로그인을 포함했습니다.

[↑ 사례 목차](#toc-heebaek200) · [구현 PR과 검증 근거](#evidence) · [포트폴리오 목차](#contents)

<a id="case-store-switch"></a>

### 🛠️ 판매 확인창을 띄운 채 다른 탭에서 매장을 바꾸면?

> [**heebaek200**](#member-heebaek200) 점포 전환 시 요청 제어 [#209](https://github.com/heebaek200/stockflow/pull/209) · 두 탭에서 판매·점포 전환 검증 [#218](https://github.com/heebaek200/stockflow/pull/218)

본점에서 수량을 입력하고 판매 확인창을 연 뒤 다른 탭에서 지점을 선택할 수 있습니다. 점주가 두 점포를 모두 소유하면 두 곳 모두 쓰기 권한이 있습니다. 서버에서 소유권을 검사해도 지금 점주가 어느 점포에 입력하려 했는지는 알 수 없습니다.

**확인창을 열었던 업무 화면이 여전히 유효한지** 요청 직전과 응답 처리 시점에 확인했습니다. 다른 점포로 전환하면 이전 탭을 점포 선택으로 돌려보냅니다. 같은 점포로 돌아와도 이전 화면에서 시작한 요청이 다시 유효해지지 않도록 화면마다 검사 함수를 새로 등록합니다.

브라우저 테스트에서 재고 42개인 품목의 판매 수량을 2개로 입력한 뒤 확인창에서 다른 탭의 점포를 바꿨습니다. 이전 점포에 판매 저장 요청은 한 번도 전송되지 않았습니다. 점포 수동 검증에서는 다른 점포로 전환하면 기존 탭이 점포 선택으로 이동하고, 같은 점포를 다시 선택하면 기존 화면과 로그인이 유지됐습니다.

[공통 화면 #209](https://github.com/heebaek200/stockflow/pull/209) · [다중 탭 수정](https://github.com/heebaek200/stockflow/commit/e089919) · [화면별 유효성 검사](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/auth/requestScope.js) · [브라우저 검증](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/e2e/storeSelection.mjs) · [점포 QA 02a·02b](../qa/store.md)

[↑ 사례 목차](#toc-heebaek200) · [구현 PR과 검증 근거](#evidence) · [포트폴리오 목차](#contents)

<a id="case-seed-ledger"></a>

### 🛠️ 현재고의 수량과 버전이 함께 되돌아가면 검사를 통과하는 문제

> [**heebaek200**](#member-heebaek200) 원장 대조 SQL·회귀 검증 [#197](https://github.com/heebaek200/stockflow/pull/197) · 시연 DB의 현재고 125건 대조

시연 데이터를 적재한 뒤 각 품목의 현재고와 재고 변동 원장을 대조했습니다. 현재고에 적힌 버전으로 원장을 검색하면, 현재고의 수량과 버전이 함께 과거 값으로 되돌아간 상황을 놓칩니다. 과거 버전에 실제로 그 수량이 있었기 때문입니다.

예를 들어 2번 변동 후에 8개, 3번 변동 후에 12개가 된 품목을 가정합니다. 현재고가 2번·8개로 되돌아갔을 때 2번 기록과의 비교는 통과합니다. **원장에서 품목별 최대 버전을 먼저 구하고**, 그 행의 버전과 변동 후 수량이 현재고와 모두 일치해야 통과하도록 바꿨습니다. 원장 자체가 없는 경우도 불일치로 집계합니다.

수량과 버전을 함께 되돌린 회귀 사례로 누락 조건을 검증했습니다. 시연 DB에 이 검사를 적용한 결과 현재고 **125건 중 불일치 0건**이었습니다. 과거 값으로 되돌린 것은 테스트 조건이며 실제 시연 DB에서 손상이 발견된 사례는 아닙니다.

[검증 기준 논의 #88](https://github.com/heebaek200/stockflow/issues/88#issuecomment-7754826003) · [회귀 검증 #197](https://github.com/heebaek200/stockflow/pull/197#issuecomment-7763900502) · [대조 SQL](../deployment/issue-88-demo-seed.md#seed-check) · [최초 적재 결과](../deployment/issue-88-demo-seed.md#demo-record)

[↑ 사례 목차](#toc-heebaek200) · [코드 리뷰와 교차 검증](#review) · [포트폴리오 목차](#contents)

<a id="case-rds-check"></a>

### 🛠️ 로컬과 같은 제약인데 RDS에서만 첫 배포가 멈췄습니다

> [**heebaek200**](#member-heebaek200) 제약식 비교 로직 보완 [#104](https://github.com/heebaek200/stockflow/pull/104) · 격리 MySQL 테스트·RDS 기동 확인

첫 배포에서 DB 연결까지 성공한 뒤 스키마 검증기가 `Unsupported schema expression`으로 기동을 중단했습니다. 검사를 생략하면 실제 허용값이 다른 경우에도 앱이 시작될 수 있어, 첫 실패 지점인 점주 가입 방식의 CHECK 제약을 기준 SQL과 대조했습니다.

허용하는 업무 코드는 같았지만 RDS의 제약 16개에 문자열의 문자 집합을 나타내는 `_latin1` 접두사가 있었습니다. **동일한 ASCII 업무 코드로 해석할 수 있는 표기**를 검증기가 비교하도록 바꿨습니다. DB에 저장된 제약과 배포 시 검증 절차는 유지했습니다.

표현식 테스트 6건과 격리 MySQL 스키마 테스트 15건에서 같은 값의 두 표기는 통과하고 값이 다르거나 지원 범위를 벗어난 표현은 거절되는지 확인했습니다. 기존 RDS에 연결한 앱이 기동했고 미인증 계정 조회가 예상한 `401`을 반환했습니다.

[첫 배포 #104](https://github.com/heebaek200/stockflow/pull/104) · [기동 실패와 EC2 재검증](../deployment/issue-83-aws-demo-first-deploy.md#rds-check-validation) · [당시 표현식 테스트](https://github.com/heebaek200/stockflow/blob/be10be6b33e6c85bda163deaabcbd7bf16e4d218/src/test/java/com/stockflow/stockflow/_core/config/CommonSchemaExpressionTests.java)

[↑ 사례 목차](#toc-heebaek200) · [로드 밸런싱과 순차 배포](#deployment) · [포트폴리오 목차](#contents)

<a id="case-redis-timeout"></a>

### 🛠️ 45초를 기다려도 인증 실패 응답을 받지 못한 이유

> [**heebaek200**](#member-heebaek200) 인증 대기 시간 조정 [#250](https://github.com/heebaek200/stockflow/pull/250) · 격리 Redis 중단·복구 시험

다중 서버의 공유 세션을 검증하다가 격리한 Redis를 정지했습니다. 로그인한 상태로 계정 정보를 요청했더니 측정 도구가 서버 응답을 받기 전에 45초 제한에 걸렸습니다. 이 결과만으로는 서버가 요청을 거절했는지조차 확인할 수 없었습니다.

측정 제한을 90초로 늘려 다시 요청했습니다. 서버 로그에 재연결과 `QueryTimeoutException`이 남았고, 약 60초 뒤에야 `500`이 도착했습니다. 인증을 확인할 수 없을 때 보호 데이터를 내주지 않는 조건을 유지하면서 **Redis 연결 대기를 3초, 명령 대기를 5초**로 설정했습니다.

같은 액세스 토큰으로 다시 측정했습니다. 정지 전에는 118ms에 계정을 조회했고 정지 중에는 **5,031ms에 오류 응답**을 받았습니다. 본문의 `data`는 `null`이었습니다. 같은 Redis를 다시 시작하자 3,257ms에 같은 계정이 조회됐습니다. 이 결과는 로컬 Redis 정지·재기동 시험에서 측정한 값입니다.

[최초 검증 #241](https://github.com/heebaek200/stockflow/pull/241) · [개선 #250](https://github.com/heebaek200/stockflow/pull/250) · [설정](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/resources/application.yaml) · [03c와 재검증 표](../qa/infrastructure.md)

[↑ 사례 목차](#toc-heebaek200) · [로드 밸런싱과 순차 배포](#deployment) · [포트폴리오 목차](#contents)

<a id="case-alb-recovery"></a>

### 🛠️ 새 이미지가 떴는데 로드 밸런서가 복귀를 거부하면?

> [**heebaek200**](#member-heebaek200) 순차 배포·복구 검증 [#184](https://github.com/heebaek200/stockflow/pull/184) · AWS 시연 환경에서 상태 검사 실패 유도

새 이미지가 서버 안에서 실행돼도 ALB를 통해 실제 요청을 받을 수 있어야 다음 서버를 교체할 수 있습니다. 이 차이를 검증하려고 **시연 환경에서 B의 상태 검사 실패를 의도적으로 재현**했습니다. 같은 커밋을 정상 배포했을 때의 기록을 비교 기준으로 삼았습니다.

#### 🧯 남아 있는 서버를 먼저 보호했습니다

| 시각 | 배포 제어 기록 | 판단 |
| --- | --- | --- |
| 15:48:54 | B 이미지 적용 성공 후 대상 그룹에 재등록 | A가 요청을 계속 받도록 유지 |
| 15:52:55~56 | 240초 동안 B가 정상 상태로 돌아오지 못함 | A의 정상 상태를 확인한 뒤 B를 다시 제외 |
| 15:58:34 | B에서 이전 이미지 복원 후 재등록 | 복원 명령의 성공과 ALB 복귀를 각각 확인 |
| 15:58:43 | B가 `Healthy`로 복귀 | A 교체를 건너뛰고 배포 실행은 실패로 종료 |

복구에 성공했더라도 새 버전이 배포됐다고 기록하면 다음 담당자가 잘못된 버전을 기준으로 작업하게 됩니다. 그래서 **서비스가 복구된 상태와 배포 목표를 달성한 상태를 구분**했습니다. 원격 명령의 최종 결과가 불명확하면 추가 교체도 멈추고 실행 기록과 실제 대상 상태를 대조합니다.

#### 🧪 사용자가 받은 응답

첫 재등록부터 시간 초과까지 로그인 화면과 대시보드를 각각 72번 조회했습니다. 이 구간을 포함한 전체 실험에서 화면·대시보드 각 420건, 로그인과 계정 조회 각 1건, 세션 갱신 2건까지 **844건 모두 HTTP 200**이었습니다. 재로그인과 연결 실패, 시간 초과, 서버 오류는 모두 0건이었습니다.

[장애 재현과 검증 #184](https://github.com/heebaek200/stockflow/pull/184) · [실행 기록](https://github.com/heebaek200/stockflow/actions/runs/49481321279) · [중단·복구 기준](../deployment/issue-86-alb-rolling-deployment.md#alb-recovery) · [시험 시각과 요청 수](../deployment/issue-86-alb-rolling-deployment.md#alb-recovery-test) · [배포 제어 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/deploy/demo/test_rollout.py)

[↑ 사례 목차](#toc-heebaek200) · [로드 밸런싱과 순차 배포](#deployment) · [포트폴리오 목차](#contents)

<a id="case-deployment-preflight"></a>

### 🛠️ 같은 커밋의 배포가 서버 교체 전에 두 번 멈춘 이유

> [**heebaek200**](#member-heebaek200) [배포 자동화](https://github.com/heebaek200/stockflow/pull/180) · [시연 환경 재적재](https://github.com/heebaek200/stockflow/pull/310) · [배포 실행 기록](https://github.com/heebaek200/stockflow/actions/runs/52428990040)

시연 데이터를 정비한 커밋 `4c1a2c8`을 배포할 때 GitHub Actions에 실패가 두 차례 표시됐습니다. 어느 서버가 새 버전을 받았는지에 따라 대응이 달라집니다. 서버를 한 대라도 교체했다면 이전 이미지로 복구할지 판단해야 하고, 교체 전이라면 먼저 배포를 막은 조건을 확인해야 합니다.

| 실행 | 중단 지점 | 실제로 진행한 작업 |
|---|---|---|
| [첫 번째](https://github.com/heebaek200/stockflow/actions/runs/52427681107/job/162179127722) | 대상 커밋의 `main` CI 성공 기록을 찾지 못함 | AWS 접근 검사와 서버 교체를 모두 건너뛰었습니다. |
| [두 번째](https://github.com/heebaek200/stockflow/actions/runs/52428069010/job/162180537267) | CI 검사는 통과했지만 두 서버의 공통 복구 이미지를 확인하는 사전 명령이 실패 | 빌드는 성공했지만 이미지 게시와 배포는 실행하지 않았습니다. |
| [세 번째](https://github.com/heebaek200/stockflow/actions/runs/52428990040/job/162184445387) | 두 사전 검사 통과 | B를 교체해 복귀를 확인한 뒤 A를 교체하고 공개 HTTPS 검사를 마쳤습니다. |

두 번째 실행의 기록만으로는 명령이 실패한 원인을 특정할 수 없습니다. 확인할 수 있었던 사실은 두 번 모두 **서버 교체 단계에 진입하지 않았다**는 점입니다. [B를 교체한 뒤 상태 검사가 실패한 시험](#case-alb-recovery)과 구분하면, 같은 실패 표시를 보고도 어느 시점부터 복구가 필요한지 판단할 수 있습니다.

[↑ 사례 목차](#toc-heebaek200) · [순차 배포](#deployment) · [포트폴리오 목차](#contents)

<a id="decisions"></a>

## 🧭 기술적 의사 결정 · 7건

<a id="case-dependency-management"></a>

### 🧭 이용권 개발을 기다리는 동안 점원 인증은 어디까지 끝낼 수 있을까?

> [**heebaek200**](#member-heebaek200) 인수 조건·일정 관리 [#27](https://github.com/heebaek200/stockflow/issues/27) · [JinwooLeeDev](JinwooLeeDev.md) 인증 구현·연동 검증 [#122](https://github.com/heebaek200/stockflow/pull/122) · [yunah111111](yunah111111.md) 이용권 구현 [#116](https://github.com/heebaek200/stockflow/pull/116)

점원이 로그인하려면 먼저 점주가 계정을 만들어야 합니다. 계정을 만들 때는 점주가 이용권을 보유했는지 확인합니다. 점원 인증과 이용권을 서로 다른 팀원이 맡았기 때문에 **코드를 먼저 작성할 수 있는 시점**과 **기능 전체를 완료했다고 판단할 시점**을 구분해야 했습니다.

#### 🗓️ 일정표에 나오지 않는 의존 관계

[마일스톤과 선행 관계를 도입](https://github.com/heebaek200/stockflow/discussions/92#discussioncomment-20103118)하면서 먼저 병합할 수 있는 범위와 이슈를 닫기 전에 함께 검증할 범위를 구분했습니다. [작업 보드와 담당자별 일정](#coordination)에 같은 이슈를 표시했습니다.

[작업 보드](https://github.com/users/heebaek200/projects/13/views/2)에서는 단계별 진척을, [담당자별 목록](https://github.com/users/heebaek200/projects/13/views/3)에서는 개인별로 남은 일을 살폈습니다. [일정표](https://github.com/users/heebaek200/projects/13/views/4)로 선후 관계를 확인하고 [도메인별 보드](https://github.com/users/heebaek200/projects/13/views/5)에서 한 기능의 서버·화면·검증이 모두 준비됐는지 비교했습니다.

#### 🧭 선행 이슈가 있어도 진행할 수 있는 작업

[점원 계정 #27](https://github.com/heebaek200/stockflow/issues/27)에 [이용권 #67](https://github.com/heebaek200/stockflow/issues/67)을 선행 작업으로 연결했습니다. 이용권 구현을 전부 기다리면 계정 생성과 로그인 검증도 늦어집니다. 반대로 테스트에서만 통하는 판정으로 이슈를 닫으면 미구매 점주의 요청을 실제로 거절하는지 확인할 기회를 잃습니다.

| 단계 | 담당자와 판단 | 남겨 둔 완료 조건 |
| --- | --- | --- |
| 인수 조건 확정 | heebaek200이 정상 로그인과 이용권이 없는 점주의 등록 거절을 같은 이슈에 담았습니다. | 계정과 배정이 잘못 남지 않아야 합니다. |
| 인증 먼저 구현 | JinwooLeeDev가 [테스트에서만 이용권 판정을 대신하는 방법](https://github.com/heebaek200/stockflow/issues/27#issuecomment-7473590584)을 제안했습니다. [인증 버전 검증 방향](https://github.com/heebaek200/stockflow/issues/27#issuecomment-7473697410)을 맞춘 뒤 [#110](https://github.com/heebaek200/stockflow/pull/110)을 병합했습니다. | 실제 이용권 구현과 연결할 때까지 #27을 열어 두었습니다. |
| 실제 데이터로 검증 | yunah111111의 [이용권 구현 #116](https://github.com/heebaek200/stockflow/pull/116)이 병합되자 JinwooLeeDev가 [#122](https://github.com/heebaek200/stockflow/pull/122)에서 테스트 대역을 제거했습니다. | 실제 조회 결과와 DB 변경 여부를 확인한 뒤 #27을 닫았습니다. |

[12월 7일 일지](https://github.com/heebaek200/stockflow/discussions/112#discussioncomment-20199559)와 [8일 일지](https://github.com/heebaek200/stockflow/discussions/126#discussioncomment-20227529)에는 인증 담당자가 남은 연동 작업을 파악하고 다음 작업으로 옮겨 간 과정이 남아 있습니다.

#### 🧪 실제 연동을 완료했다고 판단한 기준

[점원 계정 통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/account/StaffAccountIntegrationTest.java)에서 격리된 MySQL에 이용권 상태를 준비하고 같은 점원 등록 요청을 비교했습니다.

- **유효한 이용권**에서 계정·배정·최초 변경 이력이 저장됐고 새 ID로 로그인해 본인의 점포와 권한을 확인했습니다.
- **미구매·만료·환불**에서는 관리 요청이 `403 ENTITLEMENT_REQUIRED`로 거절됐습니다. 계정·배정·이력이 생기지 않았습니다.
- **조회 자체가 실패하는 상황**은 저장소에 예외를 주입했습니다. `500 INTERNAL_ERROR`로 차단되고 기존 상태가 유지됐습니다.

인증 담당자는 #110을 병합한 뒤에도 #27에서 남은 검증을 추적했습니다. 이용권 구현이 병합되자 같은 담당자가 두 기능을 연결하고 거절 시나리오까지 확인했습니다. [여러 서버에서 기존 로그인 권한을 회수하는 구현](JinwooLeeDev.md#case-staff-token-version)은 인증 담당자의 별도 사례입니다.

#### 🗂️ 검증을 기다릴 때와 범위를 분리할 때

점원 등록에는 실제 이용권으로 거절되는지 확인하는 단계까지 필요했습니다. 반면 [점주 계정 관리](https://github.com/heebaek200/stockflow/issues/225)에서는 탈퇴와 재가입을 추가하려면 과거 결제와 점포 소유 기록의 처리 방침부터 정해야 했습니다. 저는 두 경우를 **해당 검증 없이도 지금 약속한 업무를 끝까지 수행할 수 있는지**로 구분했습니다.

[life-random이 제안한 탈퇴 기능](life-random.md#case-withdrawal-scope)은 별도 이슈에 설계와 실험을 보존했습니다. 닉네임 변경·비밀번호 변경·로그아웃은 기존 세션 차단과 응답 유실까지 확인한 뒤 [먼저 병합했습니다](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925).

[↑ 사례 목차](#toc-heebaek200) · [일정과 의존 관계](#coordination) · [포트폴리오 목차](#contents)

<a id="case-foundation-delivery"></a>

### 🧭 기술 검증과 공통 기반 구현을 병행할 때 정한 착수 기준

> [**heebaek200**](#member-heebaek200) 팀 설계 조율·공통 기반 구현 [#20](https://github.com/heebaek200/stockflow/pull/20) · [JinwooLeeDev](JinwooLeeDev.md) 세션 검증 [#16](https://github.com/heebaek200/stockflow/pull/16) · [a67286268-oss](a67286268-oss.md) DB 제약 [#87](https://github.com/heebaek200/stockflow/pull/87) · [life-random](life-random.md) 오류 처리 [#91](https://github.com/heebaek200/stockflow/pull/91)

다섯 명이 기능을 나눠 맡기 전에 어떤 계약을 함께 확정해야 할지부터 정했습니다. 외부 결제와 AI의 검증이 끝날 때까지 기다리면 가입·인증부터 필요한 동료도 출발하기 어렵습니다. 반대로 인증이나 오류 규칙을 임시로 정하면 여러 팀원이 같은 부분을 다시 고쳐야 합니다.

#### 📐 어떤 결정을 먼저 확정했나

첫 사흘은 [일괄 설계](https://github.com/heebaek200/stockflow/issues/1)로 점주와 점원의 업무 동선을 맞추고, 업무 규칙이 DB·API·화면에 어떻게 나타나야 할지 검토했습니다. [초기 리뷰 #15](https://github.com/heebaek200/stockflow/pull/15#issuecomment-7338572128)에서 개별 기능의 예외와 공통 계약의 누락이 함께 나왔습니다. 수정 범위가 계속 커지자 **이 결정을 미루면 여러 담당자가 서로 다른 전제로 구현하게 되는가**를 착수 기준으로 삼았습니다.

| 먼저 확정한 계약 | 담당자가 공유해야 하는 이유 |
| --- | --- |
| 가입·인증 | 이메일 확인, 비밀번호 조건, 로그인 갱신 방식이 서버와 입력 화면에 모두 영향을 줍니다. |
| 결제·이용권 | 승인 도중 취소되거나 연장과 환불이 겹칠 때 처리 순서가 달라지면 같은 점주의 이용 가능 기간이 달라집니다. |
| 환경별 DB 제약 | 각자의 개발 DB와 통합 환경에서 같은 데이터를 허용하고 거절해야 합니다. |

[설계 보완 #18](https://github.com/heebaek200/stockflow/pull/18)에서 먼저 필요한 계약을 확정하고 [동료가 먼저 병합한 인증 검증 자료](https://github.com/heebaek200/stockflow/pull/16)를 유지했습니다. 품목 유형 변경처럼 담당 기능에서 구체화할 사항은 [후속 검토 목록](https://github.com/heebaek200/stockflow/pull/18#issuecomment-7360759355)에 남겼습니다.

#### 🛠️ 처음부터 끝까지 실행할 수 있는 범위로 구현

[12월 2일 작업 분담](https://github.com/heebaek200/stockflow/discussions/8#discussioncomment-20077779)에 따라 네 명이 인증·결제·AI 등을 검증하는 동안 저는 공통 기반을 빠르게 구현했습니다. 팀원이 화면과 서버를 함께 실행할 수 있도록 초기 데이터 구조와 공통 응답, 오류 추적 ID, Redis 로그인 상태, React 입력 폼을 한 흐름에 연결했습니다.

[공통 기반 실행 기록 #19](https://github.com/heebaek200/stockflow/issues/19#issuecomment-7361681675)에는 MySQL 8.4·Redis 자동 테스트 5건과 프런트엔드 빌드 통과가 남아 있습니다. 브라우저에서는 테스트 메일 수신부터 가입·로그인·로그아웃을 확인했고, 두 탭에서 동시에 갱신할 때 요청 한 건을 관찰했습니다. AWS 두 서버와 공용 SMTP는 이 로컬 실행의 범위에서 제외했습니다.

#### 🔄 최초 병합 뒤 남은 작업은 어떻게 닫았나

12월 3일 [공통 기반 #20](https://github.com/heebaek200/stockflow/pull/20)을 병합할 때 [자체 리뷰](https://github.com/heebaek200/stockflow/pull/20#issuecomment-7362713233)에서 발견한 보완점의 담당자와 완료 조건을 나눴습니다.

| 후속 과제 | 확인할 실패 조건 | 완료 근거 |
| --- | --- | --- |
| [인증 갱신 #21](https://github.com/heebaek200/stockflow/issues/21) | 다른 탭에서 갱신된 뒤 도착한 인증 실패가 새 로그인을 종료하지 않는가 | JinwooLeeDev의 [#71](https://github.com/heebaek200/stockflow/pull/71) · [계정 전환과 갱신 분리](JinwooLeeDev.md#case-session-renewal) |
| [DB 제약 #22](https://github.com/heebaek200/stockflow/issues/22) | 두 인스턴스가 동시에 뜨거나 적용이 중간에 끊겨도 성공 이력을 신뢰할 수 있는가 | a67286268-oss의 [#87](https://github.com/heebaek200/stockflow/pull/87) · [버전 적용과 복구](a67286268-oss.md#case-schema-versions) |
| [공통 오류 #23](https://github.com/heebaek200/stockflow/issues/23) | 지원하지 않는 HTTP 메서드의 요청을 서버 장애와 구별하는가 | life-random의 [#91](https://github.com/heebaek200/stockflow/pull/91) |

세 후속 PR은 같은 날 병합됐습니다. 가입 흐름을 시작점으로 공유하면서도 개별 검증에 남은 실패 조건은 각 이슈와 PR에서 다시 확인할 수 있었습니다.

[↑ 사례 목차](#toc-heebaek200) · [명세와 공통 기반](#specifications) · [포트폴리오 목차](#contents)

<a id="case-qa-handoff"></a>

### 🧭 재고가 0개로 맞아도 동시 판매 검증을 보류한 이유

> [**heebaek200**](#member-heebaek200) 최초 검증·추가 시험 설계 [#242](https://github.com/heebaek200/stockflow/issues/242) · [life-random](life-random.md) 동시 판매·응답 유실 재현 [#270](https://github.com/heebaek200/stockflow/pull/270)

품목·재고 수동 테스트에서 마지막 한 개가 팔리고 두 번째 판매가 거절됐습니다. 현재고도 0개였습니다. 하지만 첫 거래가 끝난 뒤 두 번째 요청이 들어간 경우에도 같은 결과가 나옵니다. 화면에서 응답 유실을 흉내 낸 테스트 역시 서버가 커밋한 뒤 실제 응답이 끊기는 조건을 증명할 수 없었습니다.

**확인한 결과와 아직 입증하지 못한 조건을 나눠 인계**했습니다. 최초 기록에는 수동 19건과 화면 자동 테스트 17건을 통과로, 두 추가 시나리오는 보류로 남겼습니다. 후속 이슈에서 격리 환경과 확인할 DB 기록을 지정해 life-random에게 검증을 맡겼습니다.

| 인계한 조건 | 후속 검증에서 확인한 결과 |
| --- | --- |
| 마지막 재고 1개에 두 판매 요청이 겹친 경우 | 판매 한 건만 성공하고 현재고가 0개로 유지됐습니다. |
| 실입고 저장 직후 브라우저에 응답이 오지 않는 경우 | 같은 요청을 다시 확인해도 입고 3개가 한 번만 반영됐습니다. |

기존 QA 문서에는 당시의 한계를 보존하고 새 결과를 후속 PR로 연결했습니다. 요청 번호를 구현한 담당자, 최초 테스트에서 보류를 결정한 담당자, 실제 장애 조건을 재현한 담당자의 역할도 각 기록에서 구분할 수 있습니다.

[최초 QA #237](https://github.com/heebaek200/stockflow/pull/237) · [보류한 두 조건](../qa/inventory.md) · [후속 이슈 #242](https://github.com/heebaek200/stockflow/issues/242) · [격리 검증 #270](https://github.com/heebaek200/stockflow/pull/270) · [실입고 재전송 구현](a67286268-oss.md#case-receipt-retry)

[↑ 사례 목차](#toc-heebaek200) · [코드 리뷰와 교차 검증](#review) · [포트폴리오 목차](#contents)

<a id="case-billing-qa-handoff"></a>

### 🧭 서버 복구 시험은 통과했는데 점주는 왜 다시 결제하려 할까?

> [**heebaek200**](#member-heebaek200) 검증 범위 분리·후속 이슈 설계·재검증 · [a67286268-oss](a67286268-oss.md#case-payment-rollback) 장애 재현 · [yunah111111](yunah111111.md#case-approval-refresh) 화면 수정

시연 환경에서 결제 승인 직후 DB 저장을 실패시키면 다른 팀원의 테스트에도 영향을 줄 수 있습니다. [공통 QA](../qa/billing.md)에서 실행하지 못한 조건을 [별도 검증 과제](https://github.com/heebaek200/stockflow/issues/296)로 분리했습니다. 격리한 DB와 결제사 응답 대역으로 같은 결제를 여러 번 확인해도 이용권이 한 번만 지급되는지 보는 과제였습니다.

#### 🧾 검증 결과를 덮어쓰지 않은 이유

[첫 제출본](https://github.com/heebaek200/stockflow/blob/4277d811089b89b0837e3de8008bee213c94991f/docs/qa/billing.md#L9-L19)에서는 시연 환경의 ‘미실행’이 ‘통과’로 바뀌었습니다. 그대로 두면 나중에 같은 시연 환경에서 장애까지 재현했다고 읽힙니다. 저는 [기존 결과를 복원하고 실행 환경별로 증빙을 나누도록 요청](https://github.com/heebaek200/stockflow/pull/301#issuecomment-8142578213)했습니다. 담당자가 [원본을 복원하고 화면 증빙 5개를 별도 기록으로 분리](https://github.com/heebaek200/stockflow/pull/301#issuecomment-8142631196)했습니다.

#### 🔎 다음 담당자에게 넘긴 완료 조건

[격리 시험](../qa/billing-recovery.md)에서 서버는 같은 결제를 복구했지만, 첫 결제에 실패한 화면은 목록이 **0건**이었습니다. 점주라면 새 결제를 시작할 수 있었습니다. 검증 PR은 그 발견까지 기록해 [승인](https://github.com/heebaek200/stockflow/pull/301#pullrequestreview-6527211740)하고, [화면 개선 #304](https://github.com/heebaek200/stockflow/issues/304)의 선행 작업에 #296을 연결했습니다. 화면 담당자에게는 목록이 비어 있을 때 같은 결제를 찾는 조건과 재확인을 허용할 상태를 명시했습니다.

[화면 리뷰](https://github.com/heebaek200/stockflow/pull/306#issuecomment-8144836908)에서는 재확인으로 승인을 받은 직후 목록 조회마저 실패시키자 승인 결과가 사라졌습니다. 수정 후에는 승인과 실패 두 상태에 목록·이용권·두 조회 동시 실패를 조합했습니다. [여섯 조건 모두](https://github.com/heebaek200/stockflow/pull/306#pullrequestreview-6538387439) 확정 상태가 유지됐고 추가 승인 요청 없이 새로고침으로 복구했습니다.

[↑ 사례 목차](#toc-heebaek200) · [코드 리뷰와 교차 검증](#review) · [포트폴리오 목차](#contents)

<a id="case-feedback-triage"></a>

### 🧭 재고가 부족 기준과 정확히 같으면 알림을 보내야 할까?

> [**heebaek200**](#member-heebaek200) 부족·과잉 경계값 합의 및 명세 보완 [#252](https://github.com/heebaek200/stockflow/pull/252) · 수동 테스트 피드백 [#243](https://github.com/heebaek200/stockflow/issues/243)

팀원들이 수동 테스트 중 부족 기준을 10개로 설정했습니다. 재고가 10개일 때 알림이 오지 않자 기준에 닿으면 알려야 하는지, 그보다 적어야 알려야 하는지 질문이 나왔습니다. 구현이 먼저 답을 정하면 화면과 알림이 서로 다른 기준으로 바뀔 위험이 있었습니다.

현장 경험이 있는 팀원과 사용 상황을 확인하고 **상태 판정과 발송 횟수를 분리**해 결정했습니다. 부족 기준이 10개일 때 10개는 정상, 9개는 부족입니다. 10개로 회복했다가 같은 날 다시 9개가 되면 상태는 다시 부족이지만 같은 품목에 같은 부족 알림을 한 번 더 보내지 않습니다. 과잉도 기준을 초과해야 성립합니다.

기존 구현이 합의한 조건을 만족해 업무 규칙을 보완했습니다. 반면 퇴사자 게시물 관리는 실제로 권한이 빠져 있어 별도 설계와 구현으로 연결했습니다. 이처럼 팀이 받은 제안마다 **업무 규칙만 명확히 하면 되는지, 권한과 동작도 바꿔야 하는지** 구분해 후속 작업을 정했습니다.

[질문 #243](https://github.com/heebaek200/stockflow/issues/243) · [팀 논의 기록](https://github.com/heebaek200/stockflow/discussions/253#discussioncomment-20618822) · [판정 기준 확정](https://github.com/heebaek200/stockflow/issues/243#issuecomment-7940180660) · [명세 보완 #252](https://github.com/heebaek200/stockflow/pull/252) · [권한을 변경한 사례](#case-board-moderation)

팀 내부 테스트에서 나온 [QA 피드백 27건](https://github.com/heebaek200/stockflow/issues?q=is%3Aissue+in%3Atitle+%22QA피드백%22+created%3A2026-12-21..2026-12-23) 중 24건은 기능 개선, 명세 보완 또는 추가 검증으로 마무리했습니다. [life-random이 제안한 나머지 세 건](life-random.md#qa-deferred-proposals)은 기존 검색으로 해결할 수 있는지, 바꿔야 하는 화면과 데이터가 어디까지인지, 기존 계정에 어떤 영향이 있는지 검토하고 보류했습니다.

[↑ 사례 목차](#toc-heebaek200) · [코드 리뷰와 교차 검증](#review) · [포트폴리오 목차](#contents)

<a id="case-store-deletion"></a>

### 🧭 품목이 하나도 보이지 않는 점포를 영구 삭제해도 될까?

> [**heebaek200**](#member-heebaek200) [점포 삭제 범위 합의](https://github.com/heebaek200/stockflow/issues/229#issuecomment-8022325878) · [동시 저장 및 이력 보존 시험](https://github.com/heebaek200/stockflow/pull/289)

실수로 만든 점포는 지울 수 있어야 합니다. 그런데 점포 목록에 품목이 0개로 보이는 상황에는 등록만 한 점포와 모든 품목을 삭제한 점포가 섞여 있습니다. 두 점포에 똑같은 삭제 버튼을 제공하면 과거 기록까지 잃을 수 있습니다.

그래서 **등록 외의 기록이 남았는지**를 [삭제 기준](../business-rules.md#store-deletion)으로 정했습니다. 회수한 점원 배정이나 논리 삭제된 글도 이력입니다. 재고 알림 설정이 기본값에서 달라졌거나 첫 설정의 진행 기록이 있어도 거절합니다.

1. 목록·상세 조회 시점에 삭제할 수 있는 점포만 `deletable=true`를 내려 화면에 삭제 메뉴를 표시합니다.
2. 삭제 요청이 오면 [점포를 잠근 뒤](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/store/service/StoreService.java) 소유권과 삭제 조건을 다시 확인합니다. 화면을 연 뒤 업무 이력이 생겼다면 `409 CONFLICT`로 거절하고 이유를 알려 줍니다.
3. 소유 점주는 이용권이 만료됐어도 조건을 충족한 마지막 점포를 지울 수 있습니다. 계정에 속한 결제와 이용권은 보존합니다.

격리 환경에서 논리 삭제된 품목만 있는 점포와 인수인계 글만 있는 점포를 따로 만들었습니다. 두 점포 모두 목록과 상세에서 삭제 불가로 표시됐고 직접 요청해도 409가 반환됐습니다. 점포와 원래 기록이 남았으며, 마지막 빈 점포 삭제 시험에서는 결제 이력이 유지됐습니다.

[↑ 사례 목차](#toc-heebaek200) · [구현 PR과 검증 근거](#evidence) · [포트폴리오 목차](#contents)

<a id="case-alb-rollout"></a>

### 🧭 ALB 로드 밸런싱으로 로그인 세션을 유지하며 무중단 배포하기

> [**heebaek200**](#member-heebaek200) 배포 설계·자동화 [#180](https://github.com/heebaek200/stockflow/pull/180) · AWS 시연 환경에서 백엔드 순차 교체 시험

팀원들이 시연 서버에서 실입고와 결제를 검증하는 동안에도 새 버전을 배포해야 했습니다. 배포 때마다 로그인이 풀리면 점원이 작성하던 거래를 처음부터 다시 확인해야 합니다. 그래서 **기존 HTTPS 주소로 접속해 로그인한 사람이 배포 도중에도 대시보드를 계속 조회할 수 있는가**를 무중단 배포의 완료 기준으로 삼았습니다.

#### 🔀 접속 경로와 교체 단위를 나눴습니다

기존 도메인과 인증서, 소셜 로그인에 등록한 복귀 주소를 유지했습니다. A의 Nginx가 화면을 제공하고 `/api/` 요청을 내부 AWS Application Load Balancer(ALB)로 보냅니다. ALB는 정상 상태인 A·B 백엔드에 요청을 분산합니다. 두 서버가 Redis의 세션과 RDS의 업무 데이터를 공유해 다음 요청을 다른 서버가 받아도 같은 계정으로 처리할 수 있습니다.

- **분산 확인** · 같은 주소로 보낸 미인증 계정 조회 12건이 모두 예상한 `401`을 반환했습니다. 두 서버의 테스트 패킷 필터가 각각 6건을 수신했습니다. 양쪽 경로가 열렸는지 확인한 시험이고 분산 비율을 고정한 것은 아닙니다.
- **교체 순서** · A가 정상일 때 B를 대상에서 빼고 처리 중인 요청이 끝날 시간을 둡니다. B에 새 이미지를 적용한 뒤 ALB가 다시 `Healthy`로 판정해야 A 교체를 시작합니다. 공개 화면과 Redis가 있는 A는 마지막에 백엔드만 교체합니다.

#### 📊 배포 성공과 사용자 요청 성공을 따로 측정했습니다

| 순차 배포 측정 구간 | 로그인 화면 응답 200 | 인증 대시보드 응답 200 |
| --- | ---: | ---: |
| 배포 전 | 69 | 69 |
| 배포 중 | 256 | 256 |
| 배포 후 | 15 | 15 |

B가 정상 복귀하고 4초 뒤 A의 등록 해제가 시작됐습니다. 화면과 대시보드 각 340건에 최초 로그인·계정 조회·세션 갱신 각 1건을 더해 **683건 모두 성공**했습니다. 재로그인은 없었습니다. 검증 범위는 백엔드를 한 대씩 교체하는 동안의 서비스 연속성입니다. Nginx와 Redis가 있는 A 전체가 중단되면 공개 접속과 로그인 유지를 보장할 수 없습니다.

[배포 구현 #180](https://github.com/heebaek200/stockflow/pull/180) · [분산 측정](../deployment/issue-86-alb-rolling-deployment.md#alb-request-distribution) · [배포 제어](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/deploy/demo/rollout.py) · [연속 측정 도구](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/deploy/demo/monitor_rollout.py) · [정상 배포 실측](../deployment/issue-86-alb-rolling-deployment.md#alb-rollout-test) · [실패했을 때의 복구](#case-alb-recovery)

**구버전이 새 인증 규칙을 검사할 수 없는 경우**에는 교체 순서가 달라집니다. [계정 UUID 이관](#case-account-identity)에서는 인증 요청을 중단하고 모든 인증 서버가 같은 규칙을 적용한 뒤 재개합니다. 683건의 연속 요청은 두 버전이 공존할 수 있는 순차 교체 환경에서 시험했습니다.

[↑ 사례 목차](#toc-heebaek200) · [로드 밸런싱과 순차 배포](#deployment) · [포트폴리오 목차](#contents)

<a id="review"></a>

## 🤝 코드 리뷰와 교차 검증

[일일 리포트](https://github.com/heebaek200/stockflow/discussions/290#discussioncomment-20824730)에 기록한 리뷰 중에는 새 기능의 테스트가 통과해도 기존 화면에서 문제가 남은 경우가 있었습니다. [다국어 PR](https://github.com/heebaek200/stockflow/pull/302#issuecomment-8143190454)에서 신규 통합 테스트 93건을 확인한 뒤 번역 전후의 수량과 단위를 대조했습니다. 부호가 사라지거나 수량과 단위의 짝이 바뀌어도 검사를 통과했습니다. [점포 선택 화면](https://github.com/heebaek200/stockflow/pull/299#pullrequestreview-6527737974)은 정보창이 모델을 가린 너비를 포함해 일곱 가지 크기로 다시 검증했습니다.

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

[↑ 포트폴리오 목차](#contents)

<a id="retrospective"></a>

## 🧭 회고 · 팀이 작업을 끝냈다고 판단하는 기준

점원 인증에서는 구현을 먼저 병합해도 됐지만, 재고 동시 판매에서는 마지막 수량만 맞는다고 검증을 끝낼 수 없었습니다. 두 요청이 실제로 겹쳤다는 증거가 필요했습니다. 다음 프로젝트에서는 의존 관계를 등록할 때 **먼저 병합할 범위, 통합 검증 담당자, 종료에 필요한 증거**를 함께 명시하면 이런 확인을 더 일찍 시작할 수 있습니다.

<a id="questions"></a>

### 💬 팀 운영과 배포에 관한 질문

- [일괄 설계에서 어떤 결정을 먼저 내리고, 어떤 일은 기술 검증과 병행했나요?](#case-foundation-delivery)
- [마지막 재고 1개가 정확히 팔렸는데도 동시 판매 검증을 보류한 이유는 무엇인가요?](#case-qa-handoff)
- [배포는 실패했는데 HTTPS 요청 844건은 어떻게 모두 성공했나요?](#case-alb-recovery)
- [DB 복구 검증과 화면 개선은 왜 다른 팀원에게 맡겼나요?](#case-billing-qa-handoff)

[↑ 포트폴리오 목차](#contents)

<a id="evidence"></a>

## 🔗 구현 PR과 검증 근거

| 담당 영역 | 직접 진행한 작업 | 관련 PR |
|---|---|---|
| 팀 운영과 설계 | [프로젝트 보드](https://github.com/users/heebaek200/projects/13)에서 일정을 관리하고, 업무 규칙을 화면·API·DB 계약으로 구체화했습니다. [일일 리포트 게시](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/.github/workflows/daily-report.yml)를 자동화했습니다. | [설계 #15](https://github.com/heebaek200/stockflow/pull/15) · [자동화 #5](https://github.com/heebaek200/stockflow/pull/5) |
| 공통 개발 기반 | MySQL·Redis 개발 환경, 공통 응답과 오류 처리, 이메일 가입과 [JWT 세션 관리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/security/LoginSessions.java), React 공통 입력 폼과 CI를 구성했습니다. | [공통 기반 #20](https://github.com/heebaek200/stockflow/pull/20) |
| 공통 UI와 추천 이력 | 라이트·다크 모드 전환 시 입력값을 유지하고, [추천 이력 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/recommendations/RecommendationHistoryPage.jsx)에서 산정 당시의 수량과 근거를 다시 볼 수 있게 했습니다. | [화면 통합 #209](https://github.com/heebaek200/stockflow/pull/209) · [추천 이력 #211](https://github.com/heebaek200/stockflow/pull/211) |
| 인수인계 관리 | 소유 점주의 삭제 권한과 작성자의 수정 권한을 분리했습니다. [동시 삭제 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/HandoverBoardApiIntegrationTest.java)로 최초 삭제자와 삭제 시각이 유지되는지 검증했습니다. | [권한 설계 #260](https://github.com/heebaek200/stockflow/pull/260) · [구현 #264](https://github.com/heebaek200/stockflow/pull/264) |
| 인증과 점포 운영 | 계정 생성 단위 UUID를 확인하고 점포 등록 결과가 불확실하면 입력값을 보존했습니다. 삭제 시점에는 업무 이력을 다시 검사합니다. | [계정 분리 #280](https://github.com/heebaek200/stockflow/pull/280) · [점포 등록과 삭제 #289](https://github.com/heebaek200/stockflow/pull/289) |
| 발주 이력 | 검색한 품목만 표시해도 페이지와 발주 건수를 유지하고, 상세·수정에는 모든 품목을 남겼습니다. | [화면 개선 #282](https://github.com/heebaek200/stockflow/pull/282) |
| AWS 배포 | [ALB에서 서버를 한 대씩 교체](#case-alb-rollout)하고 [상태 검사 실패 시 복구](#case-alb-recovery)를 검증했습니다. | [순차 배포 #180](https://github.com/heebaek200/stockflow/pull/180) |
| 결제 복구와 교차 검증 | [검증 환경을 분리](#case-billing-qa-handoff)하고 승인 이후의 조회 실패까지 재현했습니다. | [저장 실패 검증 리뷰](https://github.com/heebaek200/stockflow/pull/301#issuecomment-8142578213) · [화면 재검증](https://github.com/heebaek200/stockflow/pull/306#pullrequestreview-6538387439) |
| 시연 환경과 인수인계 | [데이터 재적재](https://github.com/heebaek200/stockflow/issues/200)와 [배포 전 검사](#case-deployment-preflight)를 구분했습니다. 팀의 구현 근거는 시연 영상과 [개인 포트폴리오](https://github.com/heebaek200/stockflow/pull/309)로 연결했습니다. | [시연 환경 #310](https://github.com/heebaek200/stockflow/pull/310) · [업무별 시연 #307](https://github.com/heebaek200/stockflow/pull/307) · [자막 영상 #308](https://github.com/heebaek200/stockflow/pull/308) |

**교차 검증 기록**　[품목·재고 #237](https://github.com/heebaek200/stockflow/pull/237) · [동시 저장과 응답 유실 #270](https://github.com/heebaek200/stockflow/pull/270)

[↑ 포트폴리오 목차](#contents)
