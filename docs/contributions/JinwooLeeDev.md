<a id="member-jinwooleedev"></a>

# 👤 JinwooLeeDev · StockFlow 포트폴리오

[GitHub](https://github.com/JinwooLeeDev) · [목차](#contents) · [사례 14건](#toc-jinwooleedev) · [전체 사례](../troubleshooting/README.md#case-index) · [서비스 소개](../index.md)

**글 목록을 읽는 SQL은 1.22ms까지 줄었는데, 왜 API 응답에는 651.82ms가 걸렸을까요?** 게시판을 구현하면서 첫 페이지에 표시할 글 20건과 전체 글 수를 구하는 비용을 따로 측정했습니다.

인증·점원 권한, 거래처·발주, 판매 통계와 게시판의 서버와 화면을 맡았습니다. 발주 추천 수식을 검증하고 설정·소비 마감·추천 결과 화면도 구현했습니다.

<a id="highlights"></a>

## 🎯 대표 성과

| 🔬 [목록 조회 뒤에 남은 건수 계산 비용](#case-board-query-plan) | 🌐 [번역과 발주 추천의 호출량 관리](#case-translation-budget) |
| :--- | :--- |
| 가상 게시글 30만 건을 단일 클라이언트로 조회했습니다. 전체 목록 첫 페이지 응답 중앙값이 **964.33ms**에서 작성자 조회와 건수 계산을 분리한 뒤 **365.80ms**, 복합 인덱스 3개를 적용한 뒤 **46.05ms**로 줄었습니다. | 외부 모델로 **세 언어 21개 시나리오**를 검증했습니다. 다국어 PR에서는 두 서버의 사용량을 Redis에 합산하고, 대역 시험에서 이미 처리한 제목을 다시 표시할 때 추가 번역 호출이 **0회**임을 확인했습니다. |

<a id="contents"></a>

## 🗂️ 포트폴리오 목차

| 🎯 [대표 성과](#highlights) · 🧩 [담당 영역과 구현](#implementation) | 🤝 협업과 검증 |
| :--- | :--- |
| [게시판 조회와 접근 권한](#boards) · [인증과 점원 권한](#authentication) · [발주와 실입고](#orders) · [매출과 회전율](#analytics) · [추천 결과와 설정](#recommendation) · [다국어 번역 검증](#translations) | [코드 리뷰와 교차 검증](#review) · [회고](#retrospective) · [주요 질문](#questions) · [구현 PR과 검증 근거](#evidence) |

<a id="toc-jinwooleedev"></a>

### 🧰 JinwooLeeDev · 사례 목차 14건

[🛠️ 트러블슈팅 8건](#troubleshooting)　·　[🧭 기술적 의사 결정 6건](#decisions)

| 📊 게시판과 다국어 검증 | 🔐 로그인과 점원 권한 |
| :--- | :--- |
| 🛠️ [게시판 응답 중앙값 964.33ms → 46.05ms](#case-board-query-plan)<br><br>🛠️ [조회 방식 변경 후 9시간 밀린 작성 시각](#case-board-utc)<br><br>🛠️ [타 점포 접근 거절 후 사라진 복귀 메뉴](#case-handover-access)<br><br>🧭 [번역 한 건이 실패해도 이미 받은 결과를 지키는 방법](#case-translation-validation)<br><br>🧭 [두 서버의 번역 호출과 추천 예산 분리](#case-translation-budget) | 🧭 [비밀번호 변경 후 다른 서버의 로그인 무효화](#case-staff-token-version)<br><br>🧭 [같은 이메일로 만든 세 계정의 매장과 이용권 분리](#case-social-identity)<br><br>🧭 [다른 탭에서 갱신한 뒤 도착한 인증 실패 처리](#case-session-renewal) |

| 📦 거래처와 발주 | 📈 판매 분석과 발주 추천 |
| :--- | :--- |
| 🛠️ [발주와 실입고가 품목을 잠그는 순서 통일](#case-item-lock-order)<br><br>🛠️ [발주 20건의 SQL 실행 횟수 45회 → 4회](#case-order-batch)<br><br>🛠️ [단위 기록이 없는 과거 발주의 원래 수량 복원](#case-order-unit-snapshot) | 🛠️ [늦게 입력한 입고의 실제 날짜로 회전율 복원](#case-backdated-turnover)<br><br>🛠️ [35일로 저장한 참조 기간이 28일로 바뀐 이유](#case-settings-refresh)<br><br>🧭 [품목 단위가 바뀌어도 추천 이력은 한 건만 유지](#case-recommendation-unit-refresh) |

📎 [게시판 성능 측정 원자료](#점주-전체-게시판-트러블슈팅) · [증빙 읽는 법](#증빙-읽는-법) · [성능 퇴행](#board-regression) · [최종 결과](#board-result) · [재현과 교차 리뷰](#board-reproduce) · [기존 쿼리](#board-before) · [개선 쿼리](#board-after)

<a id="implementation"></a>

## 🧩 담당 영역과 구현

<a id="boards"></a>

### 📊 점주 게시판에서 글 30만 건 중 첫 20건을 보여 주기까지

[점주 게시판 #175](https://github.com/heebaek200/stockflow/issues/175)는 최신 글 20건과 함께 전체 건수와 작성자 이름도 보여 줍니다. 처음에는 최신 글을 빨리 찾는 데 집중했습니다. 정렬에 맞는 인덱스를 추가해 [목록 SQL을 498.39ms에서 1.22ms로 단축](https://github.com/heebaek200/stockflow/pull/183)했는데도 API 응답은 651.82ms가 걸렸습니다. 전체 건수를 세는 동안 작성자 정보를 27만 번 조회하고 있었습니다.

그래서 **어떤 글을 보여 줄지 먼저 결정하고, 그 글의 작성자만 한 번에 조회**하도록 바꿨습니다. [전체·제목 검색](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/board/repository/OwnerPostRepository.java)에서는 건수를 셀 때 작성자 테이블을 제외했습니다. 작성자명 검색은 동명이인을 놓치지 않도록 이름이 일치하는 점주 ID를 모두 구한 뒤 글을 조회했습니다. [게시판 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/board/service/OwnerBoardService.java)에서 한 페이지의 글과 작성자 정보를 같은 트랜잭션 안에서 조합했습니다.

| 목록 API 응답 시간 중앙값 | 변경 전 | 쿼리 변경 후 | 복합 인덱스 3개 적용 후 |
|---|---:|---:|---:|
| 전체 최신순 · 첫 페이지 | 964.33ms | 365.80ms | **46.05ms** |
| 전체 최신순 · 페이지 번호 1000 | 941.26ms | 348.32ms | **69.86ms** |
| 제목에 ‘교대’ 포함 · 첫 페이지 | 364.42ms | 402.49ms | **66.43ms** |

제목 검색은 쿼리만 바꿨을 때 오히려 느려졌습니다. 삭제 여부와 제목을 함께 담은 인덱스에서 건수를 세도록 해 비용을 줄였습니다. 다만 제목 중간에 들어간 단어까지 찾으려면 삭제되지 않은 글 27만 건을 여전히 검사합니다.

[측정 조건](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/board-performance.md)을 맞추기 위해 격리된 MySQL 8.4.13에 가상 점주 901명과 글 30만 건을 준비했고, 이 중 3만 건은 논리 삭제 상태였습니다. 단일 클라이언트로 각 조건을 5회 예열하고 30회씩 순차 측정했습니다. 변경 전후의 글 순서와 전체 건수, 공개 필드도 대조했습니다. [전체 결과와 실행 계획](#board-result)은 이 데이터 분포에서 얻은 값이며 동시 접속 부하는 측정하지 않았습니다.

#### 🏪 인수인계 글은 점주와 해당 점포의 점원에게만

[점주 전체 게시판 화면](https://github.com/heebaek200/stockflow/pull/191)은 로그인한 점주가 점포를 고르기 전에도 사용할 수 있습니다. 반면 교대할 점원에게 남긴 글은 다른 점포에 보이면 안 됩니다. [인수인계 API](https://github.com/heebaek200/stockflow/pull/193)에서 목록과 건수, 글 상세를 모두 점포별로 조회하고 댓글은 부모 글까지 대조했습니다.

[인수인계 화면](https://github.com/heebaek200/stockflow/pull/196)에서는 점포를 바꾸거나 접근 권한을 잃으면 기존 글과 댓글, 작성 중인 내용, 검색 결과를 지우고 이전 요청의 응답을 폐기했습니다. [화면 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/handoverBoard.test.js)로 타 점포 주소를 직접 열어도 점포명과 글이 보이지 않고, 배정 회수 후에는 기존 내용이 사라지는지 확인했습니다. 이후 [소유 점주의 글·댓글 삭제 권한](https://github.com/heebaek200/stockflow/pull/264)은 heebaek200이 추가했습니다.

[🔎 게시판 응답 중앙값 964.33ms → 46.05ms](#case-board-query-plan) · [↑ 포트폴리오 목차](#contents)

<a id="authentication"></a>

### 🔐 로그인 유지와 권한 회수를 함께 처리한 방법

#### 🪟 두 탭에서 동시에 인증이 만료되면

[Redis와 JWT 기술 검증](https://github.com/heebaek200/stockflow/pull/16)을 거쳐 **같은 계정의 토큰 갱신과 다른 계정의 새 로그인**을 구분했습니다. 같은 로그인에서 갱신만 일어났다면 입력 중이던 내용을 유지해야 합니다. 반면 다른 탭에서 계정을 바꾸면 이전 점주의 요청을 새 점주의 권한으로 재시도해서는 안 됩니다.

[다중 탭 인증 보완](https://github.com/heebaek200/stockflow/pull/71)에서 요청을 시작한 로그인과 현재 로그인이 일치할 때만 인증 재시도를 허용했습니다. 같은 로그인에서 두 탭이 동시에 갱신하면 한 탭이 갱신을 맡고 결과를 공유합니다. 테스트용 토큰의 만료 시간을 5초로 줄여 실제 백엔드에 동시에 요청한 결과, **두 요청이 모두 401을 받은 뒤 갱신은 한 번만 실행됐고 재시도 두 건은 모두 200**으로 응답했습니다.

[Google·네이버 인증](https://github.com/heebaek200/stockflow/pull/99)에서는 같은 이메일로 직접 가입한 계정과 각 소셜 계정을 구분했습니다. [소셜 로그인 화면](https://github.com/heebaek200/stockflow/pull/103)도 기존 인증 흐름에 연결해 콜백이 돌아오면 현재 계정을 다시 확인한 뒤 계정 화면으로 이동하게 했습니다.

#### 🔑 같은 JWT로 서버 두 곳에서 점원 권한 확인

[점원 계정 #27](https://github.com/heebaek200/stockflow/issues/27)을 맡았을 때 이용권 기능은 개발 중이었습니다. 저는 [테스트에서만 이용권 판정을 대신 처리하는 방식](https://github.com/heebaek200/stockflow/issues/27#issuecomment-7473590584)을 제안하고 [12월 7일 인증을 먼저 구현](https://github.com/heebaek200/stockflow/discussions/112#discussioncomment-20199559)했습니다. 12월 8일 yunah111111의 [이용권 서비스](https://github.com/heebaek200/stockflow/pull/116)가 병합되자 [테스트 대역을 실제 서비스로 교체](https://github.com/heebaek200/stockflow/discussions/126#discussioncomment-20227529)하고 [미구매·만료·환불 상태에서 점원 등록이 거절되는지](https://github.com/heebaek200/stockflow/pull/122) 확인했습니다.

점주가 점원의 비밀번호를 재설정하면 점원 계정의 [인증 버전](https://github.com/heebaek200/stockflow/pull/110)을 올렸습니다. 이후 점원이 보낸 요청에서 Redis에 저장한 로그인 당시 버전과 DB의 최신 버전이 다르면 기존 로그인을 거절했습니다. 반면 점주의 배정·권한 변경은 [요청마다 최신 배정과 개별 권한을 확인](https://github.com/heebaek200/stockflow/pull/117)하도록 했습니다. 대시보드를 볼 수 있는 점원이라도 실입고 정정 권한까지 갖는 것은 아니기 때문입니다.

[두 HTTP 서버를 띄운 통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/account/StoreAuthorizationIntegrationTest.java#L159-L185)에서 점원의 JWT를 재발급하지 않고 권한만 바꿨습니다. 배정을 회수하자 두 서버 모두 대시보드 접근을 거절했습니다. 배정을 복원한 뒤의 [공통 권한 검사 결과](https://github.com/heebaek200/stockflow/pull/124)도 양쪽이 같았습니다.

| 점주가 부여한 권한 | 대시보드 조회 | 실입고 정정 |
|---|---|---|
| 배정 복원 후 실입고 정정만 허용 | 403 거절 | 200 허용 |
| 대시보드 조회만 허용하도록 변경 | 200 허용 | 403 거절 |

이후 heebaek200은 [숫자 ID를 재사용한 새 계정](heebaek200.md#case-account-identity)을 UUID로 구별했고, life-random은 [점주 비밀번호 변경](life-random.md#case-owner-password-recovery)에도 인증 버전 검사를 적용했습니다.

[🔎 비밀번호 변경 후 다른 서버의 로그인 무효화](#case-staff-token-version) · [↑ 포트폴리오 목차](#contents)

<a id="orders"></a>

### 📦 발주와 실입고가 같은 두 품목을 처리한다면

발주는 주문한 수량을 남기는 일이고 실입고는 실제 받은 만큼 재고를 늘리는 일입니다. [거래처·발주 #48](https://github.com/heebaek200/stockflow/issues/48)에서 주문 정보와 상세 품목을 한 트랜잭션으로 저장하고, 주문을 수정하거나 삭제해도 현재고와 실입고 기록은 유지했습니다.

[리뷰에서 지적된 잠금 순서](https://github.com/heebaek200/stockflow/pull/149#issuecomment-7573932976)를 확인했습니다. 발주가 우유와 원두를 입력 순서대로 잠그고, 실입고는 원두와 우유 순서로 잠그면 각 요청이 상대가 보유한 품목을 기다릴 수 있습니다. 격리한 MySQL에서 두 요청이 첫 품목을 잠근 시점을 맞춰 실행하자 한 요청이 500으로 실패했습니다.

[발주도 품목 ID 오름차순으로 잠그도록 변경](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/ordering/service/PurchaseService.java#L203-L218)했습니다. **잠금 순서만 통일하고 사용자의 입력 순서는 유지**했습니다. 두 번째로 고른 품목을 발주할 수 없다면 화면에서도 두 번째 행에 오류를 표시해야 하기 때문입니다. [같은 조건으로 다시 실행](https://github.com/heebaek200/stockflow/pull/149#issuecomment-7574238564)하자 역순으로 입력한 두 발주와 발주·실입고 조합에서 각각 두 요청이 모두 201로 성공했습니다.

발주 목록에서는 거래처와 상세 품목을 한 건씩 읽는 비용도 컸습니다. [한 페이지의 발주 ID를 모아 상세 품목을 일괄 조회](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/ordering/service/PurchaseService.java#L154-L172)하고 발주별로 묶었습니다. 거래처 20곳에 품목 두 개씩 발주한 20건을 조회할 때 **서비스의 SQL 실행 횟수가 45회에서 4회**로 줄었습니다. 인증 처리는 측정에서 제외했습니다.

[🔎 발주와 실입고가 품목을 잠그는 순서 통일](#case-item-lock-order) · [↑ 포트폴리오 목차](#contents)

<a id="analytics"></a>

### 📈 매출과 회전율은 어느 날짜를 기준으로 계산할까?

#### 🗓️ 지난달 매출과 이번 달 취소 금액 구분

[판매 통계 API](https://github.com/heebaek200/stockflow/pull/151)는 최초 판매를 원래 업무 월에 남겨 두고 정정·취소 차액을 처리한 달에 합산합니다. 단가가 바뀌어도 이전 매출이 달라지지 않도록 판매 당시 기록한 금액을 사용했습니다. [대시보드 화면](https://github.com/heebaek200/stockflow/pull/153)에서는 이번 달 판매보다 취소가 많으면 음수 순판매량도 표시했습니다.

a67286268-oss가 진행한 [교차 검증](https://github.com/heebaek200/stockflow/pull/222)에서는 11월에 판매한 레몬 파운드 19개를 12월에 10개로 정정한 뒤 취소했습니다. [DB 대조 결과](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/analytics.md#데모-db-대조--판매-26663) 11월 매출은 유지됐고 12월 매출에서 정정분 40,500원과 취소분 45,000원이 각각 차감됐습니다.

[a67286268-oss가 반영한 후속 개선](https://github.com/heebaek200/stockflow/pull/272)에서는 제가 구현한 월별 집계를 유지하면서, 순매출이 음수인 달에도 연도별 색상을 구분하고 매출과 회전율의 집계 기간을 따로 표시했습니다.

#### 📉 어제 받은 입고를 오늘 입력해도 어제 마감에 반영

[회전율 계산](https://github.com/heebaek200/stockflow/pull/160)에서는 판매 품목의 순판매량 또는 원재료의 소비 출고량을 일별 마감 재고의 평균으로 나눴습니다. [리뷰 사례](https://github.com/heebaek200/stockflow/pull/160#issuecomment-7612007520)를 통해 각 기록에 저장된 변경 직후 수량이 해당 업무일의 마감 수량과 달라질 수 있음을 확인했습니다.

12월 1일 초기 재고가 10개인 품목을 3일에 2개 판매한 뒤, 2일에 받은 5개를 늦게 입력한 경우입니다.

| 12월 2~3일 조회 | 2일 마감 | 3일 마감 | 평균 재고 | 회전율 |
|---|---:|---:|---:|---:|
| 각 기록의 처리 직후 수량 사용 | 13개 | 8개 | 10.5개 | 0.1905회 |
| 업무일 순서로 증감량 누적 | 15개 | 13개 | 14개 | **0.1429회** |

[기간 시작 전 재고에 업무일별 증감량을 더하고](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/TurnoverService.java#L98-L118) 변동이 없는 날에는 전날 마감 재고를 이월했습니다. [통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/recommendation/TurnoverApiIntegrationTest.java#L173-L203)에서 이틀간 순판매량 2개를 평균 재고 14개로 나눈 값과 기간을 바꾼 결과를 함께 검증했습니다.

[🔎 늦게 입력한 입고의 실제 날짜로 회전율 복원](#case-backdated-turnover) · [↑ 포트폴리오 목차](#contents)

<a id="recommendation"></a>

### 🧮 추천 결과에서 ‘0개’와 ‘계산할 수 없음’을 구분한 이유

점주에게 0개는 지금 더 주문할 필요가 없다는 판단입니다. 소비 자료가 부족할 때 0개라고 표시하면 발주를 건너뛸 수 있습니다. [추천 수식 검증](https://github.com/heebaek200/stockflow/pull/40)에서 고정 입력과 손으로 계산한 기대값을 준비해 두 상황을 분리했습니다.

- **추가 발주량 0개** — [검증 사례 T15-가](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/technical-validation/reorder-formula.md#4-테스트-사례별-검증-결과)에서 예상 소비량 8개와 안전재고 2개를 합치면 현재고 10개로 충당할 수 있습니다. 최소 주문 수량이 12개여도 권장량은 0개입니다.
- **산출 불가** — 매장 이력과 상권 참고량을 모두 사용할 수 없는 경우에는 수량을 비워 두고 [추천 화면에 사유와 함께 ‘—’를 표시](https://github.com/heebaek200/stockflow/pull/207)했습니다.

a67286268-oss가 구현한 [추천량 산정 API](https://github.com/heebaek200/stockflow/pull/181)와 [AI 설명](https://github.com/heebaek200/stockflow/pull/194)을 화면에 연결했습니다. 다음 달 수요와 예정 입고일부터 필요한 발주량을 나눠 보여 주고, AI 설명이 없어도 서버가 계산한 수량과 근거는 남겼습니다. [응답의 단위가 선택 당시와 달라지면](https://github.com/heebaek200/stockflow/pull/207#issuecomment-7797570615) 품목 정보만 다시 조회해 이미 성공한 추천을 두 번 저장하지 않도록 했습니다.

이후 a67286268-oss는 [추천을 산출할 수 없는 경우](https://github.com/heebaek200/stockflow/pull/293)에 유효 입고 횟수와 참조 기간, 실제 소비 관측일을 함께 표시하도록 서버 설명을 보완했습니다.

#### 💾 품목 목록을 다시 읽어도 작성 중인 설정 유지

[추천 설정과 소비 마감 화면](https://github.com/heebaek200/stockflow/pull/202)에서 회전율과 추천 설정이 같은 품목 목록을 사용합니다. 한쪽에서 삭제된 품목을 조회해 목록을 새로 읽는 동안 다른 쪽에서 입력한 참조 기간까지 기본값으로 돌아가는 경우가 있었습니다.

[최초 로딩과 목록 갱신을 구분](https://github.com/heebaek200/stockflow/pull/202#issuecomment-7793555998)해 삭제된 품목만 정리하고 남은 품목의 입력과 저장 요청을 유지했습니다. [화면 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/recommendationReview.test.js)에서 참조 기간 35일을 저장하던 중 목록을 다시 조회한 뒤 확보 기간만 9일로 바꿔도, 참조 기간이 기본값 28일로 덮이지 않고 35일로 남는 것을 확인했습니다.

[🔎 35일로 저장한 참조 기간이 28일로 바뀐 이유](#case-settings-refresh) · [↑ 포트폴리오 목차](#contents)

<a id="translations"></a>

### 🌐 번역 응답을 기다리는 동안 원문을 읽을 수 있을까?

게시판을 열 때마다 같은 제목을 다시 번역하면 읽는 사람은 기다리고, 발주 추천과 함께 쓰는 외부 호출 한도도 소모됩니다. 저는 [합성 데이터로 일곱 단계의 검증](https://github.com/heebaek200/stockflow/issues/141#issuecomment-7938496326)을 진행한 뒤, 실제 모델의 응답 형식과 처리 시간을 확인하려고 [별도 무료 프로젝트로 Spring AI와 Gemini를 연결](https://github.com/heebaek200/stockflow/issues/141#issuecomment-8135039391)했습니다.

영어·일본어·중국어 간체를 일곱 조건씩 시험했습니다. 성공한 21회의 평균 응답 시간은 **2,497ms**였습니다. 최초 JSON 필드 불일치는 응답 스키마를 지정해 바로잡았고, 일본어 목록 요청이 실패했을 때는 기존 성공 결과를 남겨 둔 채 재개했습니다. 후자의 HTTP 상태와 원인은 당시 기록에서 확인할 수 없었습니다.

원문을 먼저 제공하고 번역은 비동기로 받아 재사용하는 안을 제안했습니다. [팀장과 합의한 초기 기준](https://github.com/heebaek200/stockflow/issues/141#issuecomment-8135167707)은 실패·재시도를 포함해 두 서버의 호출량을 합산하는 것입니다. 이 결과는 **사전 기술 검증**이며 실제 사용자 데이터나 서비스 운영 부하를 대상으로 측정하지 않았습니다.

[다국어 구현 브랜치](https://github.com/heebaek200/stockflow/pull/302)에서는 화면 고정 문구와 사용자 데이터를 나눴습니다. 한국어·영어·일본어·중국어 간체로 제공할 고정 문구는 언어별 리소스에서 찾습니다. 게시글과 품목명은 원문 버전별로 번역을 보관합니다. 다른 언어로 바꾼 뒤 늦게 도착한 응답은 버리고, 번역이 없으면 원문으로 업무를 이어 가도록 했습니다. [추천과 번역이 공유하는 호출량](#case-translation-budget)은 별도로 검증했습니다.

[🔎 번역 한 건이 실패해도 이미 받은 결과를 지키는 방법](#case-translation-validation) · [↑ 포트폴리오 목차](#contents)

<a id="troubleshooting"></a>

## 🛠️ 트러블슈팅 · 8건

<a id="case-board-query-plan"></a>

### 🛠️ 점주 게시판에서 목록 조회는 1ms인데 응답은 왜 650ms를 넘었을까?

> [**JinwooLeeDev**](#member-jinwooleedev) 조회 최적화·30만 건 측정 [#183](https://github.com/heebaek200/stockflow/pull/183) · [heebaek200](heebaek200.md) 실행 계획·응답 대조 및 표본 검산

점주가 게시판을 열면 최신 글 20건과 전체 글 수, 작성자 이름이 함께 표시됩니다. 최신 글을 빨리 찾도록 인덱스를 추가하자 목록 SQL은 498.39ms에서 1.22ms로 줄었습니다. 그런데 첫 페이지 API는 여전히 651.82ms가 걸렸고, 작성자 검색을 위해 인덱스를 하나 더 추가하니 **1,500.04ms로 느려졌습니다.**

#### 🔬 같은 데이터에서 목록과 건수를 따로 측정했습니다

[측정 명세](../qa/board-performance.md)에 맞춰 격리된 MySQL 8.4.13에 점주 901명과 글 30만 건을 만들었습니다. 이 중 3만 건은 논리 삭제 상태였습니다. 단일 클라이언트가 검색어 없이 최신순으로 첫 페이지를 조회했습니다. 각 조건에서 5회 예열한 뒤 30회 순차 측정했습니다.

| 실험 단계 | 목록 SQL 중앙값 | 건수 SQL 중앙값 | API 중앙값 |
| --- | ---: | ---: | ---: |
| 기본 키와 외래 키만 사용 | 498.39ms | 295.71ms | 964.33ms |
| 최신순 인덱스 추가 | 1.22ms | 611.87ms | 651.82ms |
| 작성자별 인덱스까지 추가 | 881.91ms | 605.19ms | 1,500.04ms |

세 열은 [각각 독립적으로 측정한 값](#board-before)입니다. SQL 두 개의 중앙값을 더해서 API 시간을 구하지 않았습니다.

#### 🔍 실행 계획에서 두 가지 병목을 찾았습니다

1. **목록은 20건에서 멈췄지만 건수 계산에는 작성자 조인이 남았습니다.** 검색 조건에 작성자가 없어도 활성 글 27만 건마다 점주 테이블의 기본 키를 조회했습니다.
2. **두 번째 인덱스를 추가하자 조인 순서가 바뀌었습니다.** 작성자 901명을 먼저 읽고 작성자별로 글을 찾았습니다. 작성자 한 명당 예상 9.55행과 달리 실제로는 평균 300행이 나왔고, 다시 27만 건을 모아 정렬해야 했습니다.

[수정 전 실행 계획](../troubleshooting/evidence/before-plans.csv)의 실제 행 수와 반복 횟수를 대조했습니다. [초기 실험 기록](#board-regression)에는 같은 인덱스를 다시 적용한 결과도 남겼습니다.

#### 🧩 먼저 한 페이지를 정하고 그 글의 작성자만 조회했습니다

[게시글 조회 코드](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/board/repository/OwnerPostRepository.java)에서 전체 목록과 제목 검색은 게시글만으로 목록과 건수를 구하게 했습니다. 작성자명으로 검색할 때는 이름이 일치하는 모든 점주 ID를 먼저 구해 동명이인의 글도 포함했습니다.

[게시판 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/board/service/OwnerBoardService.java)는 페이지에 담긴 작성자를 한 번에 읽습니다. 조회가 여러 번으로 나뉘면서 건수와 글 내용이 어긋날 수 있어 한 요청을 같은 `REPEATABLE_READ` 트랜잭션으로 묶었습니다. [통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/OwnerBoardApiIntegrationTest.java)에서는 건수 조회 직후 다른 연결에서 글과 이름을 바꾸고 새 글을 추가했습니다. 진행 중인 조회는 기존 글 1건을, 다음 요청은 변경된 내용과 새 글을 포함한 2건을 읽었습니다.

#### 📈 쿼리와 인덱스의 효과를 나눠 확인했습니다

| API 측정 조건 | 최초 | 쿼리만 변경 | 복합 인덱스 3개 적용 후 |
| --- | ---: | ---: | ---: |
| 전체 첫 페이지 중앙값 | 964.33ms | 365.80ms | **46.05ms** |
| 전체 첫 페이지 p95 | 1,524.97ms | 427.41ms | **49.70ms** |
| 제목에 ‘교대’ 포함, 첫 페이지 중앙값 | 364.42ms | 402.49ms | 66.43ms |

쿼리만 바꿨을 때는 제목 검색이 느려졌습니다. 최신순·작성자별 인덱스에 삭제 여부와 제목을 담은 인덱스를 추가하자 제목 포함 검색의 건수 계산 비용이 줄었습니다. 다만 검색어가 제목 중간에 올 수 있어 활성 글 27만 건을 여전히 검사합니다. [최종 인덱스와 실행 계획](#board-result)에 조건별로 남은 비용을 기록했습니다.

속도를 비교하기 전에 [응답 시각이 9시간 달라진 문제](#case-board-utc)부터 고쳤습니다. HTTP 200을 받은 8개 조건에서 글 순서와 건수뿐 아니라 작성 시각까지 일치해야 같은 결과를 더 빠르게 조회했다고 판단할 수 있었습니다.

#### 🧪 수치와 결과를 다시 확인하는 방법

- [저장된 표본](../troubleshooting/evidence/samples.csv)에서 `all-p0`와 `api`를 고릅니다. `original`, `after-baseline`, `after-final123` 각각의 6~35번째 값을 정렬해 중앙값과 29번째 값인 p95를 비교합니다.
- [재현 절차와 교차 리뷰 기록](#board-reproduce)에서 별도 환경으로 확인한 실행 계획, 응답 8개 조건의 글 순서·전체 건수·작성일시와 제출 표본을 검산한 범위를 구분했습니다. 이 수치로 동시 접속 환경의 처리량까지 추정할 수는 없습니다.

[이슈 #175](https://github.com/heebaek200/stockflow/issues/175) · [PR #183](https://github.com/heebaek200/stockflow/pull/183) · [독립 검증 댓글](https://github.com/heebaek200/stockflow/pull/183#issuecomment-7727934255) · [12월 15일 일일 리포트](https://github.com/heebaek200/stockflow/discussions/188#discussioncomment-20415563)

이후 yunah111111은 배정이 회수된 점원이 인수인계 상세 주소를 새로고침했을 때 [확인 중과 접근 거절이 겹치는 안내](https://github.com/heebaek200/stockflow/pull/291)를 수정했습니다. 접근 거절 시 점포명·글·댓글이 가려지는지 확인했습니다. [다시 확인을 연달아 누를 때의 중복 조회](https://github.com/heebaek200/stockflow/pull/291#issuecomment-8135114292)는 별도로 남은 문제입니다.

[↑ 사례 목차](#toc-jinwooleedev) · [게시판 조회와 접근 권한](#boards) · [포트폴리오 목차](#contents)

<a id="case-board-utc"></a>

### 🛠️ 조회 성능을 개선하다가 작성 시각이 다음 날로 바뀌었습니다

> [**JinwooLeeDev**](#member-jinwooleedev) 시각 변환 수정 [#183](https://github.com/heebaek200/stockflow/pull/183) · 격리 DB에서 시간대별 응답 검증

[#175](https://github.com/heebaek200/stockflow/issues/175) · [#90](https://github.com/heebaek200/stockflow/issues/90) · [재현 및 검토](#board-reproduce)

#### 🔎 응답 본문 대조

게시글 목록에 필요한 열만 조회하도록 바꾼 뒤 기존 응답과 대조했습니다. 전체 목록, 작성자 두 명의 목록, 제목 검색에서 각각 두 페이지씩 모두 HTTP 200을 받았습니다. 순서와 건수도 같았지만 **게시글 160건의 작성 시각이 9시간씩 밀렸습니다.** 같은 데이터를 비교할 수 없어 이 단계의 성능 측정을 중단했습니다.

| 글 300000 | UTC 응답 |
|---|---|
| [기존 엔티티](../troubleshooting/evidence/utc.json) | 2026-12-01T16:39:59Z |
| [전환 직후](../troubleshooting/evidence/utc.json) | 2026-12-02T01:39:59Z |
| [수정 후](../troubleshooting/evidence/utc.json) | 2026-12-01T16:39:59Z |

#### 🛠️ 시각 변환이 달라진 구간

MySQL의 `DATETIME(6)`에 UTC로 저장했고 DB 세션과 Hibernate JDBC의 시간대도 UTC였습니다. JDBC 시간 직접 매핑을 켠 상태에서 JVM은 `Asia/Seoul`을 사용했습니다. 격리 DB에서 16:39:59.123456을 직접 조회한 결과와 엔티티의 `LocalDateTime`은 일치했지만, 네이티브 조회 결과는 접근 메서드를 호출하기 전부터 다음 날 01:39:59.123456이었습니다. 서비스가 여기에 UTC 오프셋을 붙여 차이가 그대로 노출됐습니다. JVM 시간대 차이와 일치하지만 드라이버의 내부 변환 경로 전체까지 확인한 것은 아닙니다.

[수정 전 SELECT](../troubleshooting/evidence/utc.json)와 [수정 후 SELECT](../troubleshooting/evidence/queries.json)를 비교해 변환 지점을 좁혔습니다. [PostRow](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/board/repository/OwnerPostRepository.java)는 SELECT에서 작성일시만 문자로 받아 `LocalDateTime`으로 파싱합니다. 정렬에는 원래 DATETIME 열을 사용했습니다. 이 방식으로 저장값과 전역 설정을 유지하면서 시간대별 보정값을 코드에 넣지 않아도 됐습니다.

#### 🧪 시간대별 재검증

[통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/OwnerBoardApiIntegrationTest.java)의 `listProjectionMatchesEntityUtcTimestamp`로 마이크로초까지 비교했습니다. 수정 전 서울 시간대에서 실패했던 검사가 수정 후 UTC와 Asia/Seoul 모두에서 통과했습니다. 실제 API 8개 조건의 전체 `data` 객체가 기존 응답과 일치한 뒤 성능 측정을 재개했습니다.

[↑ 사례 목차](#toc-jinwooleedev) · [게시판 조회와 접근 권한](#boards) · [포트폴리오 목차](#contents)

<a id="case-handover-access"></a>

### 🛠️ 다른 점포의 인수인계 주소를 열면 자기 점포로 돌아갈 메뉴까지 사라진 문제

> [**JinwooLeeDev**](#member-jinwooleedev) 점포별 화면 접근·복귀 처리 [#196](https://github.com/heebaek200/stockflow/pull/196) · 점원 배정 상태별 화면 검증

점원이 배정받지 않은 점포의 인수인계 주소를 열면 접근을 거절했습니다. 이때 점포 메뉴까지 모두 지우면 정상적으로 일할 수 있는 자기 매장으로 돌아갈 길도 사라집니다. 반대로 이전 메뉴를 그대로 두면 배정이 회수된 뒤에도 점포명과 업무 링크가 남을 수 있습니다.

접근이 거절되면 먼저 기존 점포명과 글·댓글을 지우고 현재 계정의 배정과 이용권을 다시 확인했습니다. **다른 점포 주소를 잘못 연 경우에만 확인된 자기 점포의 복귀 메뉴**를 제공하고, 대시보드 링크는 별도 권한에 따라 표시했습니다.

화면 테스트에서 21번 점포의 점원이 22번 점포의 목록·작성·상세·수정 주소를 열어도 22번 점포 API 호출은 없었습니다. 21번 점포의 업무·인수인계 링크는 유지됐고, 배정 회수나 이용권 비활성 상태에서는 이 링크도 사라졌습니다.

[인수인계 화면 #178](https://github.com/heebaek200/stockflow/issues/178) · [구현 PR #196](https://github.com/heebaek200/stockflow/pull/196) · [점포 접근 확인](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/board/HandoverRouteFrame.jsx) · [권한별 복귀 경로 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/handoverBoard.test.js)

[↑ 사례 목차](#toc-jinwooleedev) · [게시판 조회와 접근 권한](#boards) · [포트폴리오 목차](#contents)

<a id="case-item-lock-order"></a>

### 🛠️ 발주와 실입고가 같은 두 품목을 처리하면 한쪽이 실패했습니다

> [**JinwooLeeDev**](#member-jinwooleedev) 발주 잠금 순서 수정 [#149](https://github.com/heebaek200/stockflow/pull/149) · 격리 MySQL에서 동시 발주·실입고 재현

점주는 원두와 우유를 발주하고, 점원은 방금 도착한 같은 두 품목을 입고할 수 있습니다. [발주와 실입고 규칙](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/business-rules.md#발주와-실입고)에 따르면 두 기록이 모두 남고 재고는 실제 받은 만큼만 늘어야 합니다. [리뷰에서 제기된 잠금 순서 문제](https://github.com/heebaek200/stockflow/pull/149#issuecomment-7573932976)를 재현하자 한 요청이 HTTP 500으로 끝났습니다.

#### 🔄 각자 품목 하나를 잡은 뒤 상대방을 기다렸습니다

같은 점포에서 ID가 낮은 품목을 A, 높은 품목을 B로 두었습니다. 발주는 화면 입력 순서로, 실입고는 품목 ID 오름차순으로 행을 잠갔습니다.

| 진행 시점 | 발주 요청의 입력 순서 B → A | 실입고 요청의 처리 순서 A → B |
| --- | --- | --- |
| 첫 번째 잠금 | B를 잠급니다. | A를 잠급니다. |
| 두 번째 잠금 | 실입고가 A를 놓을 때까지 기다립니다. | 발주가 B를 놓을 때까지 기다립니다. |

두 요청이 모두 상대방의 작업이 끝나야 진행할 수 있는 교착 상태가 됐습니다. 격리한 MySQL에서 오류 `1213`과 SQLState `40001`을 확인했습니다. 거래처가 서로 다른 발주 두 건도 품목을 반대 순서로 입력하면 같은 문제가 생겼습니다.

#### 🧪 두 번째 잠금 직전에 실행 시점을 맞췄습니다

[동시 요청 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/ordering/PurchaseReviewIntegrationTest.java)의 `reverseOrders`와 `orderAndReceipt`에서 두 스레드가 각각 독립된 트랜잭션으로 MockMvc 요청을 보냈습니다.

1. 같은 점포에 재고가 0인 A와 B를 준비합니다. 발주끼리 비교할 때는 거래처도 두 곳으로 나눠 거래처 잠금에서 먼저 직렬화되지 않게 합니다.
2. 수정 전에는 Hibernate의 `StatementInspector`로 두 번째 품목 잠금 직전에 두 스레드를 기다리게 했습니다. SQL은 그대로 두고 첫 번째 품목을 서로 다르게 확보한 시점을 맞췄습니다.
3. 수정 후에는 두 요청 모두 먼저 A를 잠급니다. 다른 요청은 첫 잠금부터 대기하므로 두 번째 잠금 앞에서 양쪽을 기다리면 테스트 자체가 멈춥니다. 대신 첫 요청을 잠시 지연해 경합을 만들었습니다.

#### 🔧 잠금은 ID 순으로 얻고 저장은 입력 순서로 했습니다

[발주 저장](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/ordering/service/PurchaseService.java)에서 요청의 품목 ID만 정렬해 [실입고](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/inventory/service/StockReceiptService.java)와 같은 순서로 잠갔습니다. 잠근 품목은 ID로 찾아올 수 있게 보관했습니다.

실제 저장·검증은 원래 배열 순서대로 진행합니다. B 3개와 A 7개를 입력했다면 응답에도 그 순서와 수량이 남아야 합니다. 두 번째 품목이 유효하지 않을 때 오류가 가리키는 위치도 `items[1].itemId`로 유지됩니다.

#### ✅ 응답과 DB 기록을 함께 대조했습니다

| 동시에 보낸 요청 | 수정 전 HTTP | 수정 후 HTTP | 추가 확인 |
| --- | --- | --- | --- |
| 거래처가 다른 발주 두 건 | 201, 500 | **201, 201** | 발주 상세 4건이 저장되고 역순 발주의 품목과 수량이 B 3개, A 7개로 유지됐습니다. |
| 발주와 실입고 | 500, 201 | **201, 201** | 실입고한 A 5개와 B 9개만 현재고에 반영됐습니다. |

[기존 경합과 수정 뒤 결과](https://github.com/heebaek200/stockflow/pull/149#issuecomment-7574238564)는 위 두 조합에서 관찰했습니다. 현재 코드는 [격리된 통합 테스트 환경](../qa/backend-integration-tests.md)에서 두 테스트를 실행해 다시 확인할 수 있습니다. 기존 발주 헤더와 거래처 잠금은 유지했으며 다른 종류의 교착이나 장시간 부하의 발생 빈도는 이 실험에서 측정하지 않았습니다.

[이슈 #48](https://github.com/heebaek200/stockflow/issues/48) · [PR #149 리뷰](https://github.com/heebaek200/stockflow/pull/149#pullrequestreview-6273459415) · [12월 10일 일일 리포트](https://github.com/heebaek200/stockflow/discussions/154#discussioncomment-20284069)

[↑ 사례 목차](#toc-jinwooleedev) · [발주와 실입고](#orders) · [포트폴리오 목차](#contents)

<a id="case-order-batch"></a>

### 🛠️ 발주 20건을 보여 주는 데 SQL이 45회 실행됐습니다

> [**JinwooLeeDev**](#member-jinwooleedev) 발주 목록 일괄 조회 [#149](https://github.com/heebaek200/stockflow/pull/149) · 인증을 제외한 서비스 SQL 측정

발주 이력은 한 행에 거래처와 여러 품목을 표시합니다. 목록을 20건으로 제한해도 화면에 필요한 거래처와 상세 품목을 하나씩 읽어 오면 SQL 실행 횟수는 계속 늘어납니다. 반대로 상세 행을 기준으로 페이지를 나누면 품목이 많은 발주 하나가 두 페이지에 걸칠 수 있습니다.

**한 페이지에 들어갈 발주를 먼저 정했습니다.** 발주 조회에 거래처를 포함하고, 그 페이지의 발주 ID만 모아 상세 행과 품목을 일괄 조회했습니다. 발주 ID별로 상세를 묶어 원래 발주 순서에 맞춰 응답을 만들고 비어 있는 페이지에서는 상세 조회를 생략합니다.

거래처 20곳에 각각 두 품목을 발주한 조건에서 날짜와 품목 필터, 페이지 크기를 맞춰 비교했습니다. 서비스의 SQL 실행 횟수가 **45회에서 4회**로 줄었습니다. 점포 소유 범위 확인은 포함했고 JWT와 Redis를 이용한 인증 처리는 제외했습니다.

[발주 구현 #149](https://github.com/heebaek200/stockflow/pull/149#issuecomment-7574238564) · [조회 및 조립 코드](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/ordering/service/PurchaseService.java#L154-L172) · [12월 10일 리포트](https://github.com/heebaek200/stockflow/discussions/154#discussioncomment-20284069)

[↑ 사례 목차](#toc-jinwooleedev) · [발주와 실입고](#orders) · [포트폴리오 목차](#contents)

<a id="case-order-unit-snapshot"></a>

### 🛠️ 발주 수정 중 품목을 다시 고르자 원래 수량이 사라진 문제

> [**JinwooLeeDev**](#member-jinwooleedev) 과거 발주 수량 복원 [#163](https://github.com/heebaek200/stockflow/pull/163) · 수정 화면과 전송한 수량 대조

과거 발주에 수량은 7로 기록됐지만 당시 단위가 없는 품목이 있었습니다. 현재 단위가 mL여도 과거에 7mL를 주문했다고 단정할 수 없습니다. 그래서 수량 입력을 잠갔지만, 행을 지웠다가 추가하거나 다른 품목에 99를 입력한 뒤 원래 품목으로 돌아오면 잘못된 값이 잠겨 사용자가 직접 고칠 수도 없었습니다.

발주를 열 때 저장된 품목별 단위를 우선하고 단위가 없으면 ‘단위 확인 불가’로 표시했습니다. 품목을 다시 선택할 때는 **행의 위치와 관계없이 원본 발주에서 품목 ID로 수량을 찾아 복원**합니다. 저장 직전에도 원본과 수량이 같은지 검사합니다.

화면 테스트에서 행을 제거한 뒤 다른 위치에 다시 추가한 경우와 수량 99를 입력한 다른 품목에서 돌아온 경우 모두 입력란에 7이 복원됐습니다. 실제 수정 요청에 담긴 해당 품목의 수량도 7이었습니다.

[거래처·발주 화면 #49](https://github.com/heebaek200/stockflow/issues/49) · [구현 PR #163](https://github.com/heebaek200/stockflow/pull/163) · [발주 수정 폼](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/purchase/PurchaseForms.jsx) · [재선택 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/purchaseFlows.test.js)

[↑ 사례 목차](#toc-jinwooleedev) · [발주와 실입고](#orders) · [포트폴리오 목차](#contents)

<a id="case-backdated-turnover"></a>

### 🛠️ 어제 받은 입고를 오늘 기록하면 회전율이 왜 틀릴까?

> [**JinwooLeeDev**](#member-jinwooleedev) 일별 재고 복원·회전율 계산 [#160](https://github.com/heebaek200/stockflow/pull/160) · 소급 입력 전후 마감 재고 검증

12월 3일에 상품 2개를 판매한 뒤 전날 받은 상품 5개를 뒤늦게 입력했습니다. 현재고는 정확히 13개였지만 12월 2~3일의 재고 회전율은 **기대값 0.1429회보다 높은 0.1905회**로 계산됐습니다. 순판매량은 같았고 두 날짜의 평균 재고가 달랐습니다.

#### 🧾 입력 순서와 실제 영업일이 달랐습니다

[재현 사례](https://github.com/heebaek200/stockflow/pull/160#issuecomment-7612007520)에서 초기 재고를 등록하고 판매를 처리한 뒤 12월 4일에 소급 입고를 등록했습니다.

| 입력 순서 | 한국 업무일 | 처리 내용 | 저장 직후 현재고 |
| ---: | --- | --- | ---: |
| 1 | 12월 1일 | 초기 재고 +10 | 10개 |
| 2 | 12월 3일 | 판매 −2 | 8개 |
| 3 | 12월 2일 | 실입고 +5 | 13개 |

기존 계산은 각 이력에 저장된 `quantityAfter`를 업무일 순서로 정렬한 뒤 그날 마지막 값을 마감 재고로 사용했습니다. 입력 순서를 보면 **12월 2일 입고 행에 이미 다음 날 판매가 반영**돼 있습니다. 반대로 3일 판매 행에는 전날의 입고가 빠져 있습니다. 정렬만 바꿔서는 두 행의 값이 달라지지 않습니다.

#### 🧮 기초 재고에서 업무일별 증감량을 누적했습니다

[재고 변동 조회](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/inventory/repository/StockMovementRepository.java)에서 시작일 이전의 `quantityDelta` 합계로 기초 재고를 구합니다. 기초 재고와 기간 내 이력은 조회한 재고 버전을 상한으로 삼습니다. [회전율 계산](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/TurnoverService.java)에서는 이 기초 재고에 각 업무일의 증감량을 더했습니다.

| 계산 방법 | 12월 2일 마감 | 12월 3일 마감 | 평균 재고 | 순판매량 ÷ 평균 재고 |
| --- | ---: | ---: | ---: | ---: |
| 처리 직후 수량을 사용 | 13 | 8 | 10.5 | 2 ÷ 10.5 = 0.1905 |
| 업무일별 증감을 누적 | 10 + 5 = 15 | 15 − 2 = 13 | **14** | **2 ÷ 14 = 0.1429** |

변동이 없는 날은 직전 마감 재고를 이월하고, 오늘을 포함할 때는 조회 시점의 현재고를 사용합니다. 평균 재고가 화면에서 소수점 아래 네 자리로 보이더라도 [회전율 산식](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/business-rules.md#재고-회전율)에는 반올림 전 값을 넣습니다.

#### 🧪 같은 이력에서 시작일과 종료일을 바꿔 확인했습니다

[소급 입고 통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/recommendation/TurnoverApiIntegrationTest.java)의 `backdatedReceipt`가 위 세 건을 입력합니다. 입고 시각은 UTC 12월 1일 15시 30분으로, 한국 시간으로는 12월 2일 0시 30분입니다. [테스트 전용 DB](../qa/backend-integration-tests.md)에서 이 사례를 실행할 때 다음 값을 대조합니다.

| 조회 기간 | 확인한 결과 | 검증하는 조건 |
| --- | --- | --- |
| 12월 2일만 | 평균 15개 | 실제 입고 시각을 한국 업무일에 반영합니다. |
| 12월 3일만 | 평균 13개, 회전율 0.1538회 | 기간 밖의 소급 입고도 기초 재고에 들어갑니다. |
| 12월 2~3일 | 평균 14개, 회전율 0.1429회 | 같은 순판매량 2개로 두 날짜의 마감을 검산합니다. |
| 12월 2~4일 | 평균 13.6667개 | 조회 당일 재고 13개를 포함해 세 날짜를 평균합니다. |

실제 판매량과 현재고를 그대로 두고도 각 영업일의 마감 재고를 복원하자 회전율이 매장 기록과 일치했습니다.

[이슈 #60](https://github.com/heebaek200/stockflow/issues/60) · [기초 재고 쿼리 보완](https://github.com/heebaek200/stockflow/pull/160#issuecomment-7612907264) · [PR #160 리뷰](https://github.com/heebaek200/stockflow/pull/160#pullrequestreview-6294530409) · [12월 11일 일일 리포트](https://github.com/heebaek200/stockflow/discussions/162#discussioncomment-20311446)

[↑ 사례 목차](#toc-jinwooleedev) · [매출과 회전율](#analytics) · [포트폴리오 목차](#contents)

<a id="case-settings-refresh"></a>

### 🛠️ 회전율 품목을 다시 읽자 추천 설정 35일이 기본값으로 돌아간 문제

> [**JinwooLeeDev**](#member-jinwooleedev) 추천 설정 화면 구현 [#202](https://github.com/heebaek200/stockflow/pull/202) · 응답 순서를 바꾼 저장 회귀 테스트

추천 설정과 회전율 설정은 같은 점포의 품목 목록을 공유합니다. 한쪽에서 삭제된 품목을 조회해 목록을 새로 읽으면 다른 쪽에서 열어 둔 편집기까지 초기화됐습니다. 소비량 참조 기간을 35일로 저장하는 도중이었다면 다음에 확보 기간만 바꿔도 참조 기간에 기본값 28일이 전송될 수 있었습니다.

**최초 조회와 이미 열린 목록의 갱신**을 구분했습니다. 갱신 중에는 기존 목록과 편집기를 유지하고, 새 목록에서 사라진 품목의 선택만 정리합니다. 두 편집기가 같은 품목의 삭제를 동시에 감지해도 목록은 한 번만 다시 읽습니다.

화면 테스트에서는 추천 설정 저장 응답을 늦춘 뒤 회전율 쪽에서 목록 갱신을 일으켰습니다. 저장이 끝나고 확보 기간만 9일로 바꿔 다시 저장하자 요청에 참조 기간 35일과 확보 기간 9일이 함께 남았습니다.

[추천 설정 #51](https://github.com/heebaek200/stockflow/issues/51) · [PR #202 리뷰 보완](https://github.com/heebaek200/stockflow/pull/202#issuecomment-7793555998) · [공유 목록 조회](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/useStoreSettingsItems.js) · [편집 상태 회귀 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/recommendationReview.test.js)

[↑ 사례 목차](#toc-jinwooleedev) · [추천 결과와 설정](#recommendation) · [포트폴리오 목차](#contents)

<a id="decisions"></a>

## 🧭 기술적 의사 결정 · 6건

<a id="case-staff-token-version"></a>

### 🧭 비밀번호가 바뀌면 다른 서버의 점원 로그인도 언제 끊어야 할까?

> [**JinwooLeeDev**](#member-jinwooleedev) 점원 인증·권한 구현 [#110](https://github.com/heebaek200/stockflow/pull/110) [#117](https://github.com/heebaek200/stockflow/pull/117) · 두 HTTP 서버 통합 테스트 [#124](https://github.com/heebaek200/stockflow/pull/124) · [life-random](life-random.md) 실입고 권한 재검증 [#267](https://github.com/heebaek200/stockflow/pull/267)

점원이 매장 PC와 태블릿에 동시에 로그인해 있다고 가정했습니다. 비밀번호를 재설정하면 두 기기 모두 기존 로그인을 사용할 수 없어야 합니다. 반면 점주가 대시보드 조회 권한만 회수했다면 점원은 입고와 판매 업무를 계속할 수 있어야 합니다.

[매장별 권한 규칙](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/business-rules.md#매장별-권한)을 적용하려면 **지금도 유효한 로그인인지**와 **이 점포에서 이 작업을 해도 되는지**를 따로 판단해야 했습니다.

#### ⚖️ 변경한 상태에 따라 다시 검사할 값을 정했습니다

| 점주 또는 점원의 조치 | 다음 요청에서 확인하는 값 | 기존 로그인으로 가능한 일 |
| --- | --- | --- |
| 비밀번호 변경·재설정 | 로그인 당시 인증 버전과 DB의 현재 버전 | 이전 로그인으로는 요청과 토큰 갱신 모두 거절됩니다. |
| 점원 계정 삭제 | 삭제되지 않은 계정의 현재 버전 조회 결과 | 더 이상 인증되지 않으며 기존 업무 이력은 남습니다. |
| 점포 배정 회수·복원 | 해당 점포의 최신 배정 상태 | 계정 확인은 가능하며 매장 접근 여부만 달라집니다. |
| 개별 업무 권한 변경 | 대시보드 조회와 실입고 정정의 독립된 권한 값 | 현재 허용된 작업만 수행할 수 있습니다. |

브라우저 한 곳에서만 로그아웃하면 다른 기기의 로그인이 남습니다. 반대로 권한 변경 때마다 모든 기기에서 새로 로그인하게 하면 허용된 업무도 끊깁니다. [점원 인증 버전 도입 제안](https://github.com/heebaek200/stockflow/issues/27#issuecomment-7473590584)에서 계정 전체에 영향을 주는 변경의 기준을 정하고 [팀과 적용 범위를 확인](https://github.com/heebaek200/stockflow/issues/27#issuecomment-7473697410)했습니다.

#### 🧩 로그인 시점의 버전과 커밋된 버전을 비교했습니다

1. [점원 로그인](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/service/AccountService.java)에서 비밀번호를 검증할 때 읽은 `authVersion`을 Redis의 로그인 정보에 저장했습니다. 인증을 시작한 뒤 비밀번호가 바뀌어도 이전 비밀번호로 새 버전을 부여받을 수 없습니다.
2. [점원 계정](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/entity/Staff.java)의 비밀번호와 인증 버전을 같은 트랜잭션에서 변경했습니다. 기존 값이 0이고 변경이 커밋되면 1이 됩니다. 변경을 롤백하면 버전도 0으로 돌아갑니다.
3. [인증과 갱신](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/security/LoginSessions.java) 양쪽에서 로그인 당시 버전과 [현재 버전](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/security/StaffAuthentication.java)을 대조합니다. 요청이 이미 읽은 오래된 계정 정보가 남을 수 있어 별도 읽기 트랜잭션으로 커밋된 값을 조회합니다.
4. 인증이 유효하면 [점포 권한 검사](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/service/StoreAuthorization.java)에서 점포의 소속과 배정, 개별 권한, 이용권을 확인합니다.

최신 상태를 확인하는 만큼 DB 조회가 늘어납니다. 이후 life-random이 [여러 업무에 공통 인가를 적용한 PR #214](https://github.com/heebaek200/stockflow/pull/214)에서는 검사와 업무 트랜잭션이 연결을 동시에 점유하는 상황까지 검증했습니다.

#### 🧪 한 가지 조건씩 바꾸며 확인했습니다

**비밀번호 변경.** [다중 서버 통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/account/StaffMultiServerIntegrationTest.java)에서 같은 MySQL과 Redis를 공유하는 HTTP 서버 두 개를 띄웠습니다. 같은 점원 토큰으로 두 서버의 계정 조회가 모두 200인 상태에서 두 번째 서버를 통해 비밀번호를 변경했습니다. 커밋 후 두 서버 모두 기존 토큰으로 계정 조회 시 401을 반환했습니다. 두 로그인에서 발급한 갱신 쿠키도 양쪽에서 401로 거절했습니다.

**배정과 개별 권한.** [권한 통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/account/StoreAuthorizationIntegrationTest.java)에서는 같은 JWT를 유지했습니다. 배정을 회수하자 두 서버에서 모두 대시보드 접근이 403으로 거절됐습니다. 배정을 복원하고 권한만 바꾸자 다음 결과가 양쪽에서 일치했습니다.

| 배정 복원 후의 권한 | 대시보드 검사 | 실입고 정정 검사 |
| --- | --- | --- |
| 실입고 정정만 허용 | 403 | 200 |
| 대시보드만 허용하도록 변경 | 200 | 403 |

두 서버는 통합 테스트에서 띄운 독립 HTTP 환경이며 표의 응답은 공통 권한 검사 전용 경로의 결과입니다. [실제 이용권 서비스 연동](https://github.com/heebaek200/stockflow/pull/122)은 별도로 확인했습니다. [점원 계정 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/account/StaffAccountIntegrationTest.java)에서는 비밀번호 재설정을 롤백하면 기존 로그인과 갱신이 유지되고, 이용권 미구매·만료·환불 상태에서 점원 생성이 거절되면 계정과 배정 기록이 남지 않는지도 검증했습니다.

**실제 업무 경로에서의 재검증.** [점원 권한 QA #267](https://github.com/heebaek200/stockflow/pull/267)에서는 신규 실입고가 성공해 정정 권한이 우회된 것처럼 보였습니다. life-random이 원장을 대조하니 신규 입고 1건에 정정 기록은 0건이었습니다. 정정 권한을 끈 점원으로도 새 입고 5개를 등록할 수 있지만, 그 입고를 4개로 고치면 `403`이었습니다. 권한 로직을 유지하고 두 작업을 구분하는 회귀 테스트를 추가했습니다.

[점원 계정 PR #110](https://github.com/heebaek200/stockflow/pull/110) · [배정과 권한 PR #117](https://github.com/heebaek200/stockflow/pull/117) · [권한 검사 PR #124](https://github.com/heebaek200/stockflow/pull/124) · [12월 8일 일일 리포트](https://github.com/heebaek200/stockflow/discussions/126#discussioncomment-20227529)

이후 heebaek200은 [같은 숫자 ID로 만들어진 새 계정](heebaek200.md#case-account-identity)을 구별하는 UUID를 추가했습니다. 비밀번호 변경으로 인증 버전이 올라가는 경우와 계정 자체가 바뀌는 경우를 따로 검사합니다.

[↑ 사례 목차](#toc-jinwooleedev) · [인증과 점원 권한](#authentication) · [포트폴리오 목차](#contents)

<a id="case-session-renewal"></a>

### 🧭 다른 탭에서 로그인한 뒤 예전 요청의 401이 도착하면 어떻게 할까?

> [**JinwooLeeDev**](#member-jinwooleedev) 인증 갱신 처리 [#71](https://github.com/heebaek200/stockflow/pull/71) · 브라우저 두 탭 실험·메시지 유실 테스트

탭 A가 계정 정보를 요청한 사이 탭 B에서 토큰을 갱신했습니다. 탭 A도 새 토큰을 받았지만 잠시 뒤 이전 요청의 401 응답이 도착합니다. 여기서 바로 로그아웃하면 두 탭이 함께 끊깁니다. 반대로 탭 B에서 다른 점주로 로그인했다면 탭 A의 업무 요청을 새 토큰으로 다시 보내서는 안 됩니다.

#### 🧭 같은 로그인에서의 갱신과 새 로그인을 구분했습니다

[다중 탭 인증](https://github.com/heebaek200/stockflow/issues/21#issuecomment-7369118537)에서 탭이 공유하는 정보에 두 가지 기준을 뒀습니다.

| 구분 | 바뀌는 시점 | 판단할 내용 |
| --- | --- | --- |
| 로그인 세대 `generation` | 새 로그인으로 세션이 교체될 때 | 이전 요청과 응답을 현재 계정에 적용할 수 있는가? |
| 갱신 버전 `version` | 같은 세션에서 새 토큰을 받을 때 | 인증에 실패한 토큰이 지금도 사용 중인 버전인가? |

예를 들어 요청을 보낼 때 세대 G의 버전이 0이었고 응답 시점에 같은 세대의 버전이 1이 됐다면, 401은 이미 교체된 토큰에 대한 결과일 수 있습니다. 세대 자체가 H로 바뀌었다면 이전 요청은 폐기합니다. 같은 계정으로 다시 로그인했더라도 세션이 바뀌면 새 로그인으로 처리합니다.

#### 🔁 갱신을 한 탭에 맡기고 업무 재시도는 한 번으로 제한했습니다

[세션 처리 코드](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/auth/session.js)의 `refresh`는 브라우저의 Web Locks로 갱신 순서를 정합니다. 대기하던 탭은 잠금을 얻은 뒤 현재 로그인 상태를 다시 읽습니다. 다른 탭이 이미 갱신했다면 BroadcastChannel을 통해 전달된 최신 토큰을 재사용합니다. 전달이 늦어지거나 갱신한 탭이 사라졌다면 현재 쿠키로 복구를 시도할 수 있습니다.

- **계정 확인 중 401이 도착한 경우**에는 `verifyAccount`에서 같은 로그인인지 확인하고 최신 토큰으로 계정을 다시 조회합니다.
- **업무 요청이 인증 실패로 거절된 경우**에는 `requestWithSession`이 동일한 로그인과 업무 화면인지 확인하고 한 번만 재시도합니다. 재시도마저 401이면 로그인 상태를 다시 확인하되 업무 요청을 세 번째로 보내지 않습니다.
- **갱신 요청 자체가 인증 거절된 경우**에는 해당 로그인을 종료합니다. 일시적인 통신·서버 오류는 사용자가 다시 확인할 수 있도록 복구 가능한 상태로 남깁니다. 권한이 부족한 403은 토큰 갱신을 시작하지 않습니다.

이렇게 하면 인증이 최신 상태여도 이미 거절된 업무가 자동으로 완료되지는 않습니다. 화면은 요청 실패를 전달하고, 같은 요청의 반복 횟수는 제한합니다.

#### 🧪 응답 순서를 바꿔 확인한 결과

[회귀 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/session.test.js)에서는 탭마다 응답을 전달하는 시점을 조절했습니다.

| 탭 A에서 기다리던 요청 | 탭 B가 먼저 한 일 | 지연된 응답을 전달한 뒤 확인한 결과 |
| --- | --- | --- |
| 계정 조회 | 버전 0에서 1로 갱신 | 새 토큰으로 계정을 확인하고 로그인 세대를 유지했습니다. 갱신 호출은 1회였습니다. |
| 이미 한 번 재시도한 업무 요청 | 버전 1에서 2로 갱신 | A의 요청은 실패로 끝났고 업무 호출은 총 2회였습니다. 두 탭 모두 로그인을 유지했습니다. |
| 이전 점주의 업무 요청 | 다른 계정으로 새 로그인 | 새 계정의 인증 정보로 이전 업무를 재전송하지 않았습니다. |

저장소 루트에서 `node --test --test-isolation=none frontend/test/session.test.js`로 위 순서와 갱신 실패·로그아웃 경로를 다시 확인할 수 있습니다. [재리뷰에서 발견한 지연 응답 경로](https://github.com/heebaek200/stockflow/pull/71#issuecomment-7371115590)와 [최종 확인](https://github.com/heebaek200/stockflow/pull/71#issuecomment-7371617448)을 함께 남겼습니다.

앞선 [Redis·JWT 기술 검증](../technical-validation/redis-jwt.md)에서는 실제 브라우저 두 탭이 각각 만료 응답을 받는 상황을 20회 반복했습니다. 최초 401은 40건, 갱신 HTTP 요청은 회차당 한 건씩 총 20건, 업무 재시도 성공은 40건이었습니다. 이 수치는 정상적으로 토큰을 공유한 실험의 결과입니다. 탭 종료나 메시지 유실 시의 복구 동작은 위 회귀 테스트에서 따로 확인합니다.

[기술 검증 PR #16](https://github.com/heebaek200/stockflow/pull/16) · [다중 탭 인증 PR #71](https://github.com/heebaek200/stockflow/pull/71) · [12월 3일 일일 리포트](https://github.com/heebaek200/stockflow/discussions/92#discussioncomment-20103254)

[점주 비밀번호 변경](life-random.md#case-owner-password-recovery)에서는 life-random이 인증 갱신과 업무 재전송의 경계를 더 좁혔습니다. 인증이 복구되더라도 비밀번호 변경 요청은 자동으로 다시 보내지 않습니다.

[↑ 사례 목차](#toc-jinwooleedev) · [인증과 점원 권한](#authentication) · [포트폴리오 목차](#contents)

<a id="case-social-identity"></a>

### 🧭 같은 이메일로 가입한 세 점주의 매장과 이용권 분리

> [**JinwooLeeDev**](#member-jinwooleedev) 소셜 계정 식별 구현 [#99](https://github.com/heebaek200/stockflow/pull/99) · [life-random](life-random.md) 계정 분리 수동 검증 [#219](https://github.com/heebaek200/stockflow/pull/219)

점주가 직접 가입한 뒤 같은 이메일로 Google이나 네이버에 로그인할 수 있습니다. 이메일만으로 기존 점주를 찾으면 어떤 가입 경로를 선택해도 같은 매장과 이용권이 열립니다. 소셜 계정의 이메일이 바뀌는 경우에는 기존 매장을 찾지 못할 수도 있습니다.

소셜 로그인에서는 **제공자와 해당 제공자가 발급한 사용자 식별자**를 함께 조회합니다. 이미 연결된 계정이면 기존 점주로 로그인하고, 처음 가입할 때 확인된 이메일이 없으면 별도 이메일 인증을 거칩니다.

통합 테스트에서 같은 주소로 가입한 세 점주의 ID가 모두 달랐습니다. 직접 가입은 미구매, Google은 활성, 네이버는 만료 상태로 두고 각 계정이 자기 점포 한 곳과 자기 이용권 상태만 조회하는지 확인했습니다. 실제 소셜 로그인 수동 테스트에서는 직접 가입과 소셜 계정의 분리까지 확인했습니다.

**로그인 화면의 후속 개선.** [a67286268-oss의 #268](https://github.com/heebaek200/stockflow/pull/268)에서는 마지막으로 로그인에 성공한 계정 유형만 다음 화면에 반영했습니다. 점원 로그아웃 후 소셜 인증을 취소하면 즉시 점주 탭에서 다시 시도할 수 있고, 다음 방문 때는 점원 탭이 열립니다. 소셜 계정 확인까지 성공한 경우에만 저장값이 점주로 바뀌는지 모의 API로 확인했습니다.

[소셜 인증 #25](https://github.com/heebaek200/stockflow/issues/25) · [구현 PR #99](https://github.com/heebaek200/stockflow/pull/99) · [계정 연결](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/service/SocialAccounts.java) · [통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/account/security/social/SocialLoginIntegrationTest.java) · [수동 검증 02c](../qa/account.md)

[↑ 사례 목차](#toc-jinwooleedev) · [인증과 점원 권한](#authentication) · [포트폴리오 목차](#contents)

<a id="case-recommendation-unit-refresh"></a>

### 🧭 추천 결과와 품목 목록의 단위가 다를 때 다시 요청할 데이터

> [**JinwooLeeDev**](#member-jinwooleedev) 추천 결과 화면 구현 [#207](https://github.com/heebaek200/stockflow/pull/207) · 품목 상세 응답 지연 시험

점주가 추천 품목을 고른 뒤 다른 화면에서 기준 단위가 바뀌면 선택 목록에 남은 단위와 서버가 계산한 단위가 다를 수 있습니다. 이때 추천 요청 전체를 다시 보내면 이미 성공한 산정이 이력에 한 건 더 남습니다.

**추천 결과에는 산정 당시의 단위와 설정을 표시**하고, 바뀐 품목의 상세 정보만 별도로 조회해 목록을 갱신했습니다. 상세 조회가 실패해도 추천량과 계산 근거는 화면에 남깁니다. 조회를 기다리는 동안에는 추가 제출을 막고, 다른 점포로 이동하면 이전 점포의 응답을 폐기합니다.

테스트에서는 1월 3일 입고 기준으로 108g을 추천한 직후 품목 상세 응답을 지연시켰습니다. 다시 제출해도 추천 요청은 한 건이었고 조회가 끝나면 선택 목록에 g이 표시됐습니다. 입고일과 기존 결과 화면도 그대로 유지됐습니다.

[추천 결과 #54](https://github.com/heebaek200/stockflow/issues/54) · [PR #207 리뷰 보완](https://github.com/heebaek200/stockflow/pull/207#issuecomment-7797570615) · [추천 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/recommendations/RecommendationsPage.jsx) · [요청 횟수와 결과 보존 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/recommendations.test.js)

[↑ 사례 목차](#toc-jinwooleedev) · [추천 결과와 설정](#recommendation) · [포트폴리오 목차](#contents)

<a id="case-translation-validation"></a>

### 🧭 번역에 평균 2.5초가 걸린다면 게시글을 언제 보여 줄까?

> [**JinwooLeeDev**](#member-jinwooleedev) 다국어 사전 기술 검증 [#141](https://github.com/heebaek200/stockflow/issues/141) · [실제 Gemini 호출 기록](https://github.com/heebaek200/stockflow/issues/141#issuecomment-8135039391)

게시글 제목 20개를 읽으려는데 번역 요청 하나가 실패하면 이미 번역한 제목까지 다시 보내야 할까요? 발주 추천 설명과 번역이 같은 공급자의 호출 한도를 쓰는 상황을 가정하고, 먼저 [합성 데이터로 동시성·권한·장애 처리를 검증](https://github.com/heebaek200/stockflow/issues/141#issuecomment-7938496326)했습니다. 이어 별도 무료 프로젝트에서 Spring AI와 Gemini를 연결했습니다.

| 시험 | 관측 결과 | 설계에 반영한 판단 |
|---|---|---|
| 영어·일본어·중국어 간체 각 7개 시나리오 | 성공 응답 평균 2,497ms | 원문을 먼저 보여 주고 번역은 비동기로 요청 |
| 첫 응답의 JSON 필드 불일치 | JSON Schema와 strict 설정 적용 뒤 정상 응답 | 배치 결과의 원문 ID, 누락·중복도 검사 |
| 일본어 목록 요청 중 HTTP 오류 | 기존 성공 결과를 유지하고 재개해 최종 성공 | 성공 결과를 재사용하고 재시도도 호출 예산에 포함 |

총 **23회 호출 중 21회 성공, 2회 실패**였고, 재개 후 21개 시나리오를 모두 마쳤습니다. 일본어 목록 오류의 HTTP 상태와 근본 원인은 당시 자료만으로 특정할 수 없었습니다. 실패 유형과 상태 코드를 남겨야 한다는 점도 [설계 검토](https://github.com/heebaek200/stockflow/issues/141#issuecomment-8135167707)에 포함했습니다.

팀장은 두 서버의 번역 호출을 합쳐 분당 10회·하루 400회를 초기 상한으로 정하고 발주 추천에 필요한 여유를 남겼습니다. 이 수치는 **사전 설계 기준**입니다. 검증은 합성 데이터로 진행했고 실제 계정·업무 DB·화면을 연결한 서비스 운영 결과는 포함하지 않았습니다.

[↑ 사례 목차](#toc-jinwooleedev) · [다국어 번역 검증](#translations) · [포트폴리오 목차](#contents)

<a id="case-translation-budget"></a>

### 🧭 두 서버가 번역을 요청해도 발주 추천에 쓸 호출량을 남기려면?

> [**JinwooLeeDev**](#member-jinwooleedev) [다국어 구현 PR #302](https://github.com/heebaek200/stockflow/pull/302) · [기능별 호출 한도 구현](https://github.com/heebaek200/stockflow/blob/4fe00f7a59d469b5c7839592f343bd4009689198/src/main/java/com/stockflow/stockflow/_core/ai/ProjectAiBudget.java) · [검증 범위와 리뷰](https://github.com/heebaek200/stockflow/pull/302#issuecomment-8143190454)

게시판에서 번역 요청이 몰리는 시간에 점주가 발주 추천 설명을 요청할 수 있습니다. 서버마다 분당 10회씩 번역을 허용하면 두 대에서 20회까지 요청할 수 있습니다. 프로젝트 전체에 정한 분당 15회를 번역만으로 넘깁니다.

[다국어 기능 브랜치](https://github.com/heebaek200/stockflow/pull/302)에서 두 서버가 Redis의 같은 카운터를 쓰도록 구현했습니다. 요청을 보내기 직전에 전체 한도와 기능별 한도를 함께 확인하고, 실제 전송한 요청은 실패하거나 재시도하더라도 사용량에 포함했습니다. 번역이 한도에 도달하면 이미 성공한 번역을 재사용하고, 없는 항목은 원문으로 읽을 수 있게 했습니다.

| PR에서 검증한 설정 | 분당 요청 | 하루 요청 | 분당 입력 토큰 |
|---|---:|---:|---:|
| 프로젝트 전체 | 15 | 500 | 250,000 |
| 번역 | 10 | 400 | 200,000 |
| 발주 추천 | 5 | 100 | 50,000 |

**게시판 번역과 추천 설명에 필요한 호출을 따로 셌습니다.** 로컬 공급자 대역으로 게시글 제목 20건을 묶어 처리했습니다. 성공한 결과를 다시 표시할 때 추가 번역 호출은 0회였습니다. 추천 이력의 표시 언어를 바꿔도 저장한 수량과 원문을 유지했고 추천 AI를 다시 호출하지 않았습니다. 새 언어의 품목명 번역 요청은 이 집계에서 분리했습니다.

[리뷰어가 별도로 실행한 신규 통합 테스트 93건](https://github.com/heebaek200/stockflow/pull/302#issuecomment-8143190454)은 통과했습니다. 같은 리뷰에서 `-12 EA`를 `12 EA`로 바꾼 번역과 수량·단위의 짝이 바뀐 번역도 검사를 통과했고 기존 화면 테스트에서도 실패가 확인됐습니다. 호출 예산 검증으로 번역의 정확성까지 보장할 수 없었습니다. 이 결과의 범위는 **PR #302의 구현과 검증**입니다.

[↑ 사례 목차](#toc-jinwooleedev) · [다국어 번역 검증](#translations) · [포트폴리오 목차](#contents)

<a id="review"></a>

## 🤝 코드 리뷰와 통합 검증

[일일 리포트](https://github.com/heebaek200/stockflow/discussions/290#discussioncomment-20824689)에 다국어 구현과 리뷰 대응을 구분해 기록했습니다. [PR #302의 검증](https://github.com/heebaek200/stockflow/pull/302#issuecomment-8143190454)에서는 한 번에 요청한 품목 중 하나가 삭제됐을 때 나머지 품목명에도 영향을 주는 문제가 드러났습니다. 번역 요청의 성공 여부와 별개로 사용자가 원래 보던 품목 목록을 유지하는지 살펴봐야 하는 사례입니다.

- **순차 배포 리뷰**에서 [heebaek200](heebaek200.md)이 구현한 서버 교체 순서, 이전 버전 복구 조건과 DB·Redis 준비 상태 검사를 검토했습니다. 해당 커밋의 [모의 배포 테스트 17건](https://github.com/heebaek200/stockflow/pull/180#pullrequestreview-6344870853)을 별도로 실행해 모두 통과한 것을 확인했습니다.
- **점원 권한 검증**에서 [yunah111111](yunah111111.md)의 이용권 서비스에 연결한 뒤 [PR #124](https://github.com/heebaek200/stockflow/pull/124)에 검증 범위를 명시했습니다. 당시 두 서버에서는 공통 권한 검사 경로를 호출했습니다. 실제 대시보드와 실입고 정정 API의 통합 검증은 각 기능 구현 이후로 남겼습니다.

[↑ 포트폴리오 목차](#contents)

<a id="retrospective"></a>

## 🔬 회고 · 첫 페이지가 빨라져도 남는 비용

전체 목록의 응답 시간이 줄어든 단계에서 제목 검색은 오히려 느려졌습니다. 조회 방식을 바꾸면서 작성 시각이 9시간 밀리는 문제도 발견했습니다. 다음 성능 실험에서는 **검색 조건별 응답 시간과 반환 데이터의 일치 여부**를 함께 비교하고, 단일 클라이언트에서 확인한 개선 폭이 동시 조회에서도 유지되는지 측정할 필요가 있습니다.

<a id="questions"></a>

### 💬 조회 성능과 데이터 정확성에 관한 질문

- [제목 검색은 어느 단계에서 더 느려졌고 어떤 인덱스가 도움이 됐나요?](#case-board-query-plan)
- [DB에 저장된 값은 그대로인데 응답의 작성 시각이 달라진 원인은 무엇인가요?](#case-board-utc)
- [발주 품목의 잠금 순서를 바꾸면서 화면의 입력 순서는 어떻게 보존했나요?](#case-item-lock-order)
- [번역 요청이 몰려도 발주 추천에 쓸 호출량을 어떻게 남기나요?](#case-translation-budget)

[↑ 포트폴리오 목차](#contents)

<a id="evidence"></a>

## 🔗 구현 PR과 검증 근거

| 담당 영역 | 직접 진행한 작업 | 관련 PR |
|---|---|---|
| 인증과 점원 관리 | [점원 관리 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/service/StaffService.java)에서 배정과 권한이 변경되면 이전 값과 작업자를 기록했습니다. 같은 권한을 다시 요청하면 이력을 추가하지 않습니다. | [계정 화면 #133](https://github.com/heebaek200/stockflow/pull/133) · [배정 화면 #143](https://github.com/heebaek200/stockflow/pull/143) |
| 거래처와 발주 | 거래처와 다품목 주문을 관리하고, 과거 발주에서 단위를 확인할 수 없는 품목은 다시 선택해도 저장된 수량을 보존했습니다. | [API #149](https://github.com/heebaek200/stockflow/pull/149) · [화면 #163](https://github.com/heebaek200/stockflow/pull/163) |
| 판매 통계와 회전율 | 매출과 순판매량을 차트와 표로 표시하고 품목별 기본 수식과 사용자 수식을 설정할 수 있게 했습니다. | [통계 #153](https://github.com/heebaek200/stockflow/pull/153) · [회전율 #173](https://github.com/heebaek200/stockflow/pull/173) |
| 발주 추천 | 품목별 설정과 소비 마감, 추천 요청 폼과 [추천 결과 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/recommendations/RecommendationResult.jsx)을 구현했습니다. | [설정 #202](https://github.com/heebaek200/stockflow/pull/202) · [결과 #207](https://github.com/heebaek200/stockflow/pull/207) |
| 게시판 | 점주 게시판과 [인수인계 게시판](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/board/service/HandoverBoardService.java)의 글·댓글 API와 화면을 연결했습니다. | [점주 화면 #191](https://github.com/heebaek200/stockflow/pull/191) · [인수인계 #193](https://github.com/heebaek200/stockflow/pull/193) · [화면 #196](https://github.com/heebaek200/stockflow/pull/196) |
| 다국어 기능 브랜치 | 계정별 언어 설정, 원문과 번역의 분리, [두 서버의 공통 호출 한도](#case-translation-budget)를 구현했습니다. | [기능 PR #302](https://github.com/heebaek200/stockflow/pull/302) · [검증 범위](https://github.com/heebaek200/stockflow/pull/302#issuecomment-8143190454) |

**교차 검증 기록**　[점원 등록과 이용권 #122](https://github.com/heebaek200/stockflow/pull/122) · [판매 통계 #222](https://github.com/heebaek200/stockflow/pull/222) · [게시판 성능 측정 원자료](#점주-전체-게시판-트러블슈팅)

[↑ 포트폴리오 목차](#contents)

<a id="점주-전체-게시판-트러블슈팅"></a>

## 📎 점주 전체 게시판 트러블슈팅 원자료

[구현 #175](https://github.com/heebaek200/stockflow/issues/175) · [팀 사례 #90](https://github.com/heebaek200/stockflow/issues/90) · [측정 명세](../qa/board-performance.md)

| 사례 | 확인할 근거 |
|---|---|
| [정렬 개선 후에도 API가 느리고 인덱스 추가로 퇴행](#board-regression) | [기존 쿼리 비교표](#board-before), [실행 계획](../troubleshooting/evidence/before-plans.csv) |
| [네이티브 프로젝션 전환 후 UTC 작성일시 오차](#case-board-utc) | [수정 전후 ID와 시각](../troubleshooting/evidence/utc.json) |
| [조회 분리 후 인덱스 재선정](#board-result) | [개선 쿼리 비교표](#board-after), [실행 계획](../troubleshooting/evidence/after-plans.csv) |

[재현 명령과 교차 리뷰 기록](#board-reproduce)

<a id="증빙-읽는-법"></a>

### 🔬 증빙 읽는 법

- [실제 SQL](../troubleshooting/evidence/queries.json)은 최초와 최종 목록·COUNT의 바인딩 결과와 최종 작성자 조회를 담는다. 접두 검색은 포함 검색의 제목 패턴만 바꾼 SQL 대조군이다.
- [표본](../troubleshooting/evidence/samples.csv)은 목록·COUNT·API의 측정 순서, 소요 시간, Performance Schema 검사 행 수와 서버 시간을 추린 자료다. `original`은 최초 기준이다. `before-`는 JOIN을 사용한 이전 쿼리, `after-`는 개선 쿼리다. 1·2·3은 누적 단계이며 `before-final1`은 중간 결론, `after-final123`은 최종 반복이다. `all/kim/lee/contains/prefix`는 전체·김하늘·이서준·제목 포함·접두이고 p 뒤 숫자는 페이지다.
- [요청별 SELECT](../troubleshooting/evidence/calls.csv)는 최초와 개선 쿼리 단계의 연결별 SELECT 횟수 및 API 내부 COUNT 서버 시간을 기록한다. [변동성](../troubleshooting/evidence/variability.csv)은 API별 편차와 단계 전후 호스트 여유 메모리를 보여준다.
- [환경과 지문](../troubleshooting/evidence/environment.json)에는 단계별 실제 인덱스, 앱 JAR 해시, 가상 데이터 지문과 응답 data 전체의 정규화 해시가 있다. 응답 해시는 Python `json.dumps(responses, sort_keys=True)`의 UTF-8 바이트 기준이다.
- 두 계획 표의 노드별 행 수는 반복당 평균이다. 총 처리량을 볼 때 해당 노드의 rows와 loops를 곱한다. 상하위 노드의 행 수를 합하지 않는다. 표의 검사 행 수는 Performance Schema 원값이라 스킵 스캔의 실제 처리량은 실행 계획으로 확인한다.

<a id="board-regression"></a>

### 📉 정렬 개선 후에도 남은 병목과 성능 퇴행

[#175](https://github.com/heebaek200/stockflow/issues/175) · [#90](https://github.com/heebaek200/stockflow/issues/90) · [재현과 교차 검토](#board-reproduce)

#### 🔎 기대와 관찰

MySQL 8.4.13에서 30만 글 중 활성 27만 글을 최신순으로 20건 요청했다. 정렬을 없애면 첫 페이지 응답도 비슷한 폭으로 줄 것으로 예상했다. 실제로는 COUNT 시간이 두 배로 늘었다. 단위는 독립 측정 중앙값 ms다.

| 이전 쿼리의 인덱스 | 목록 | COUNT | API | COUNT 검사 행 |
|---|---:|---:|---:|---:|
| PK·FK | 498.39 | 295.71 | 964.33 | 570,000 |
| 1 | 1.22 | 611.87 | 651.82 | 540,000 |
| 1+2 | 881.91 | 605.19 | 약 1,500 | 270,901 |
| 1+2+3 | 801.27 | 559.36 | 약 1,406 | 270,901 |
| 1 재측정 | 1.44 | 658.12 | 698.18 | 540,000 |

[단계별 전체 표](#board-before) · [후보 1의 SQL별 측정값](../troubleshooting/evidence/samples.csv) · [COUNT 계획](../troubleshooting/evidence/before-plans.csv)

후보 1은 목록에서 20건을 찾고 멈췄다. COUNT에는 작성자 JOIN이 남아 활성 글 27만 건마다 작성자 PK를 조회했다. 같은 API 요청 안의 COUNT 서버 시간 중앙값은 약 624ms였다. 후보 1에 owner_id가 없어 인덱스만으로 JOIN 값을 얻지 못한다. 추가 행 접근의 기여도는 별도 I/O 추적이 없어 확정할 수 없다. 서로 다른 표본의 중앙값을 합산하지 않았다.

#### 🔎 후보 2를 추가하자 전체 목록이 더 느려진 이유

[전체 목록 실행 계획](../troubleshooting/evidence/before-plans.csv)에서 작성자 901명을 먼저 읽고 후보 2를 901회 탐색했다. 작성자당 예상 9.55행과 실제 평균 300행의 차이가 크다. 작성자별 결과를 합치면서 27만 건에 대한 정렬이 필요해졌다. 동명이인 검색은 두 작성자만 탐색해 빨랐다. [제목 포함 검색](../troubleshooting/evidence/before-plans.csv)에서도 후보 2가 선택됐다. 후보 3은 선택되지 않았다. 당시 옵티마이저 추적이 없어 탈락한 경로의 정확한 비용은 알 수 없다.

#### 🔎 대응과 재검증

전체·제목·작성자 검색의 COUNT와 목록을 분리했다. 전체와 제목은 게시글만 조회한다. 작성자 검색은 이름이 정확히 일치하는 모든 ID를 먼저 구한다. 페이지 확정 후 작성자명을 일괄 조회한다. [실제 SQL과 바인딩](../troubleshooting/evidence/queries.json)에서 JOIN 제거를 확인할 수 있다.

COUNT 이후 다른 연결이 작성자명과 제목을 바꾸고 글을 추가하는 시점에 조회를 멈춰 검증했다. 같은 REPEATABLE_READ 요청은 기존 이름·제목과 1건을 유지했고 다음 요청은 바뀐 이름·제목 및 새 글까지 2건을 읽었다. [통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/OwnerBoardApiIntegrationTest.java)

이 과정에서 발견한 [작성일시 오류](#case-board-utc)를 먼저 수정했다. [최종 결과](#board-result)에서 전체 첫 페이지 API는 46.05ms였다.

[↑ 게시판 원자료](#점주-전체-게시판-트러블슈팅) · [↑ 포트폴리오 목차](#contents)

<a id="board-result"></a>

### 📈 쿼리 개선 효과와 인덱스 채택 근거

[#175](https://github.com/heebaek200/stockflow/issues/175) · [#90](https://github.com/heebaek200/stockflow/issues/90) · [재현 및 교차 리뷰](#board-reproduce)

#### 🔎 효과를 분리한 비교

최초와 신규 기준은 모두 PK·FK만 사용했다. 쿼리 효과는 최초 대비 신규 기준, 인덱스 효과는 신규 기준 대비 최종 반복으로 계산했다. 각 효과는 API 중앙값의 단축률이며 음수는 지연 증가다. 단위는 ms다.

| 요청과 페이지 | 최초 | 신규 | 쿼리 효과 | 최종 중앙값 / p95 | 인덱스 효과 |
|---|---:|---:|---:|---:|---:|
| 전체 0 | 964.33 | 365.80 | 62.1% | 46.05 / 49.70 | 87.4% |
| 전체 1000 | 941.26 | 348.32 | 63.0% | 69.86 / 76.42 | 79.9% |
| 김하늘 0 | 691.55 | 198.36 | 71.3% | 13.58 / 16.29 | 93.2% |
| 김하늘 1000 | 894.02 | 231.26 | 74.1% | 42.49 / 49.17 | 81.6% |
| 이서준 0 | 667.58 | 57.83 | 91.3% | 20.09 / 32.11 | 65.3% |
| 이서준 20 | 2219.84 | 51.88 | 97.7% | 12.26 / 15.21 | 76.4% |
| 제목 포함 0 | 364.42 | 402.49 | −10.4% | 66.43 / 71.29 | 83.5% |
| 제목 포함 1000 | 391.81 | 424.73 | −8.4% | 188.84 / 213.08 | 55.5% |

[전체 목록·COUNT·API 중앙값과 p95](#board-after) · [실행 계획과 loops](../troubleshooting/evidence/after-plans.csv) · [요청별 SQL](../troubleshooting/evidence/calls.csv) · [최종 원시 표본](../troubleshooting/evidence/samples.csv)

#### 🔎 채택 근거와 남은 비용

- **brd1**(deleted_at, created_at, id). 전체 첫 페이지 목록은 신규 기준 224.42ms에서 후보 1 적용 후 3.12ms, 최종 1.02ms였다. 정렬 없이 역순 20행으로 끝난다. 1000페이지는 OFFSET 때문에 20,020행을 읽는다.
- **brd2**(owner_id, deleted_at, created_at, id). 김하늘 첫 페이지 API가 후보 1에서 122.2ms, 후보 2 추가 후 13.9ms, 최종 13.58ms였다. [동명이인 2명의 540행](../troubleshooting/evidence/after-plans.csv)은 통합 정렬한다. 전체 첫 페이지 [COUNT](../troubleshooting/evidence/after-plans.csv)는 37.48ms다. 스킵 스캔의 Performance Schema 검사 행은 0으로 기록됐으나 실제 실행 계획은 270,000행 × 1회다. API 검사 행 합계에도 같은 과소 집계가 있다.
- **brd3**(deleted_at, title). 제목 포함 첫 페이지 COUNT는 후보 1+2에서 395.56ms, 후보 3 추가 후 54.19ms, 최종 54.35ms였다. [교대%](../troubleshooting/evidence/after-plans.csv)는 제목 범위 27,000행, [%교대%](../troubleshooting/evidence/after-plans.csv)는 선행 와일드카드로 제목 범위를 만들지 못해 활성 270,000행을 커버링 인덱스에서 검사한다. 제목 목록은 brd1을 선택한다. 접두 대조군 1000페이지는 198,762행을 읽어 신규 기준 185.0ms에서 최종 225.2ms로 악화됐다. 접두 대조군은 API가 없다.

[초기 퇴행](#board-regression)을 유발했던 작성자 우선 JOIN은 사라졌다. 다만 후보 2 추가 시 제목 포함 1000페이지 API가 473.5ms에서 536.2ms로 증가했다. 세 후보 조합에서 187.6ms, 최종 반복에서 188.84ms로 개선됐다. 8개 API 모두 두 번의 세 후보 조합에서 신규 기준보다 중앙값과 p95가 낮았다.

#### 🔎 적용 범위

[신규 DB](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/resources/db/schema.sql)는 FK 지원 인덱스를 명시한다. 기존 DB는 [V007](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/resources/db/migration/V007__owner_board.sql) 이후 [V008](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/resources/db/migration/V008__owner_post_indexes.sql)을 한 번 적용한다. MySQL 8.4.13에서 brd2 추가 시 자동 FK 인덱스가 대체되는 경우를 재현했다. 같은 이름으로 RENAME을 함께 명시해 기존 단일 열 인덱스를 보존했다. [신규·기존 DB 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/OwnerBoardSchemaIntegrationTest.java)는 최종 인덱스 이름과 열 순서, 기존 글 보존을 검사한다. 측정 전용 DB처럼 후보가 이미 있는 DB에는 V008을 중복 실행하지 않는다.

#### 🔎 한계

[호스트와 변동성](../troubleshooting/evidence/variability.csv)에서 단계 전후 여유 메모리는 0.92~1.57GiB였다. 이전 앱도 실행 중이었고 캐시와 호스트 부하를 통제하지 못했다. 동명이인 첫 페이지 중앙값은 동일 조합 12.1 → 20.1ms, 최종 변동계수 43.07%였다. 이상값은 유지했다. 단일 클라이언트의 고정된 분포에서 얻은 결과이며 동시 부하, 쓰기 처리량, 인덱스 유지·저장 비용, 실제 배포 DDL 시간과 잠금 영향은 측정하지 않았다. 운영 DB에 적용하지 않았다.

[↑ 게시판 원자료](#점주-전체-게시판-트러블슈팅) · [↑ 포트폴리오 목차](#contents)

<a id="board-reproduce"></a>

### 🧪 재현 절차와 교차 리뷰

[사례 목록](#toc-jinwooleedev) · [측정 명세](../qa/board-performance.md) · [수집기](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/scripts/board-performance/query_perf.py)

#### 🔎 저장된 표본 검산

저장소 루트에서 Python 3.11로 실행한다. DB에 연결하지 않고 10개 상태에서 목록 10개·COUNT 10개·API 8개의 중앙값과 p95를 계산한다. 각 그룹의 앞 5회는 예열이다.

```python
import csv, json, statistics
from pathlib import Path
from collections import defaultdict
e = Path("docs/troubleshooting/evidence")
groups = defaultdict(list)
with (e / "samples.csv").open(encoding="utf8") as f:
    for r in csv.DictReader(f):
        groups[r["stage"], r["case"], r["kind"]].append((int(r["iteration"]), float(r["ms"])))
assert len(groups) == 280
for key, rows in groups.items():
    assert [n for n, ms in rows] == list(range(1, 36))
    times = sorted(ms for n, ms in rows if n > 5)
    print(*key, round(statistics.median(times), 2), round(times[28], 2))
utc = json.loads((e / "utc.json").read_text(encoding="utf8"))
assert utc["entity"]["responses"] == utc["fixed"]["responses"]
runs = json.loads((e / "environment.json").read_text(encoding="utf8"))["runs"]
assert len({v["response_sha256"] for v in runs.values()}) == 1
```

#### 🔎 독립 환경에서 재현

측정 당시 기반 커밋은 `01f1be7b7c99b6487f341cfde0fafbd9cbcb73ba`이며 게시판은 당시 미커밋 상태였다. 현재 PR은 최종 인덱스 정의까지 포함한다. 아래 절차는 같은 데이터와 개선 쿼리를 재현한다. 과거 JAR는 배포하지 않는다. 최초 병목의 SQL은 [original](../troubleshooting/evidence/queries.json)에서 같은 조건의 문장을 골라 EXPLAIN과 EXPLAIN ANALYZE로 대조한다. 이전 API 시간은 저장된 표본으로 검산한다.

Windows PowerShell, Python 3.11.5, Corretto 21.0.11 및 Docker Desktop을 사용한다. 이 브랜치의 깨끗한 별도 복제본과 새 Docker 환경에서만 실행한다. `stockflow-board-perf` 프로젝트와 전용 볼륨이 이미 있거나 33375·6395·18077 포트가 사용 중이면 진행하지 않는다. 수집기는 일반 로그와 Performance Schema의 이력을 초기화한다. 공용·개발·운영 DB에서는 실행하지 않는다.

```powershell
$s = 'scripts/board-performance'
$py = 'build/board-perf-venv/Scripts/python.exe'
$env:PYTHONUTF8='1'
python -m venv build/board-perf-venv
& $py -m pip install -r "$s/requirements.txt"
$env:BOARD_PERF_DB_PASSWORD=[guid]::NewGuid().ToString('N')
$env:BOARD_PERF_OWNER_PASSWORD=[guid]::NewGuid().ToString('N')
$env:BOARD_PERF_SIGNING_KEY=[Convert]::ToBase64String([guid]::NewGuid().ToByteArray()+[guid]::NewGuid().ToByteArray())
docker compose -f "$s/compose.yaml" up -d
docker compose -f "$s/compose.yaml" ps
# MySQL 준비 후 비어 있는 전용 DB에서만 초기화한다.
& $py -B "$s/query_perf.py" init
function Invoke-BoardReviewSql([string]$sql) {
    $sql | docker exec -i stockflow-board-perf-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot stockflow_board_perf'
    if ($LASTEXITCODE) { throw '전용 DB 명령 실패' }
}
Invoke-BoardReviewSql 'SHOW INDEX FROM owner_post'
# 방금 만든 빈 재현 DB에서만 최종 스키마의 후보 3개를 제외한다. PK와 FK는 유지한다.
Invoke-BoardReviewSql 'ALTER TABLE owner_post DROP INDEX brd1, DROP INDEX brd2, DROP INDEX brd3'
& $py -B "$s/query_perf.py" seed --out build/review-seed
& $py -B "$s/query_perf.py" verify --out build/review-seed
.\gradlew.bat bootJar
Copy-Item build/libs/stockflow-0.0.1-SNAPSHOT.jar build/libs/board-query-utc.jar
Start-Process powershell.exe -WindowStyle Hidden -ArgumentList '-NoProfile -File scripts/board-performance/start-utc.ps1' -RedirectStandardOutput build/review-app.log -RedirectStandardError build/review-app.err
```

앱 기동을 확인한 뒤 같은 터미널에서 실행한다. 시드 167, 점주 901명, 글 30만 건, 논리 삭제 3만 건, 접두 활성 27,000건, 포함 활성 54,000건이다. 점주 901로 요청하며 점포와 이용권이 없다. 앱은 dev 및 validate, 힙 512MiB~1GiB, CPU 2개다. MySQL 8.4.13은 2 CPU, 2GiB, 버퍼 풀 512MiB다.

```powershell
function Measure-BoardReviewStage([string]$stage) {
    Invoke-BoardReviewSql 'SHOW INDEX FROM owner_post'
    $out = "build/review-$stage"
    $options = @()
    if ($stage -ne 'baseline') { $options = @('--compare-to','build/review-baseline') }
    & $py -B "$s/query_perf.py" measure --stage $stage --out $out @options
    if ($LASTEXITCODE) { throw '수집 중단' }
    & $py -B "$s/check_evidence.py" $out
    if ($LASTEXITCODE) { throw '검산 실패' }
}
Measure-BoardReviewStage baseline
Invoke-BoardReviewSql 'ALTER TABLE owner_post ADD INDEX brd1(deleted_at,created_at,id)'
Measure-BoardReviewStage 1
Invoke-BoardReviewSql 'ALTER TABLE owner_post ADD INDEX brd2(owner_id,deleted_at,created_at,id)'
Measure-BoardReviewStage 2
Invoke-BoardReviewSql 'ALTER TABLE owner_post ADD INDEX brd3(deleted_at,title)'
Measure-BoardReviewStage 3
Measure-BoardReviewStage final123
```

매 단계에서 SHOW INDEX, 통계 갱신, 실제 SQL 수집, 실행 계획 및 단독 SQL·HTTP 순차 측정이 이어진다. SQL은 execute 직전부터 fetchall까지, HTTP는 GET 직전부터 본문 수신까지 잰다. 계획 수집 시간은 제외한다. 일반 로그는 SQL 수집 때만 켠다. API는 8조건, 접두는 SQL 전용 2조건이다. 순위 방식 p95는 30개 중 29번째이며 이상값을 제거하지 않는다. 단계별 40그룹에는 작성자 관련 SQL 12개도 포함된다. 요청 스레드의 격리 수준 확인 SELECT는 횟수에 포함한다. 다른 연결의 세션 조회를 분리하기 전 중단된 두 시도는 완료 표본에 섞지 않았다.

#### 🔎 교차 리뷰 기록

2026-12-15에 팀장 [heebaek200](https://github.com/heebaek200)이 `9e55fa5`를 검토했다. [PR #183 검토 원문](https://github.com/heebaek200/stockflow/pull/183#issuecomment-7727934255)에서 최초 제출 커밋 `7182864`와 검토 커밋의 애플리케이션 구현과 측정 스크립트가 동일함을 확인했다.

##### 🔍 팀장 독립 환경에서 직접 재현한 항목

Amazon Corretto 21.0.13.1, Python 3.12.14, MySQL 8.4.13(2 CPU, 2GiB, 버퍼 풀 512MiB)에서 시드 167로 별도 데이터를 생성했다. 가상 점주 901명, 글 300,000건 중 논리 삭제 30,000건, 활성 270,000건이었다. 활성 글은 김하늘 27,000건, 이서준 동명이인 합계 540건, 제목 접두 27,000건, 제목 포함 54,000건이었다. 게시글 SHA-256 지문이 [제출 자료](../troubleshooting/evidence/environment.json)와 일치했다.

| 사례 | 독립 확인 결과 |
|---|---|
| [초기 병목과 퇴행](#board-regression) | 최초 전체 목록은 30만 행을 스캔하고 정렬했다. 후보 1을 적용한 기존 COUNT는 작성자 PK를 27만 회 조회했다. 후보 2를 추가한 기존 목록은 작성자 901명부터 탐색한 뒤 정렬했다. |
| [UTC 작성일시](#case-board-utc) | 수정된 API 8개 조건의 공개 필드, 글 순서, 전체 건수와 작성일시 160건을 대조했다. 전체 응답 지문이 일치했다. |
| [최종 인덱스](#board-result) | 전체 첫 페이지는 brd1 역방향 20행, 전체 COUNT는 brd2 스킵 스캔 27만 행이었다. 제목 COUNT는 brd3에서 접두 패턴으로 27,000행을 범위 조회했고 포함 패턴으로 활성 270,000행을 검사했다. |

제목 COUNT는 독립 환경에서 반복 측정했다. 포함 검색이 처음에는 brd1을 선택한 경우도 있었으나 통계 갱신과 예열을 포함한 두 차례 재검증에서는 모두 brd3를 선택했다. 검토자는 선행 와일드카드의 범위 검색 제한과 최종 인덱스 선정 근거가 타당하다고 판단했다.

##### 🔍 제출 표본으로 검산한 항목

검토자는 [samples.csv](../troubleshooting/evidence/samples.csv)의 9,800개 표본을 280개 그룹으로 나누고 그룹별 예열 5회를 제외한 30회의 중앙값과 p95를 다시 계산했다. 모든 그룹이 [기존 쿼리 비교표](#board-before)와 [개선 쿼리 비교표](#board-after)의 해당 값과 일치했다. 모든 인덱스 단계의 SQL·API 소요 시간을 독립 환경에서 다시 측정한 것은 아니다.

##### 🔍 리뷰 지적 사항과 작성자 수정 후 확인

| 지적 | 검토 커밋에서 재현된 문제 | 수정과 재확인 |
|---|---|---|
| P2 페이지 번호 상한 | 글·댓글 목록 모두 size=1에서 21,474,837과 Long.MAX_VALUE에 200을 반환했다. | 게시판 두 목록에 고정 상한을 적용했다. size 1과 100 각각에서 21,474,836은 200과 빈 목록, -1·21,474,837·Long.MAX_VALUE는 400과 VALIDATION_FAILED, page, OUT_OF_RANGE를 확인했다. |
| P3 말머리 코드 | 기본 콜레이션에서 free, Free, Frée가 CHECK를 통과했다. | category에 utf8mb4_0900_bin을 적용했다. Hibernate 생성 DB, 신규 스키마, V007·V008 이후 V009를 적용한 DB에서 QUESTION·INFO·FREE 저장 성공과 free·Free·Frée·UNKNOWN 거절을 확인했다. |

수정 후 작성자가 [API 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/OwnerBoardApiIntegrationTest.java) 2건과 [스키마 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/OwnerBoardSchemaIntegrationTest.java) 1건을 실행해 모두 통과했다. [V009](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/resources/db/migration/V009__owner_post_category_collation.sql)는 기존 행도 다시 검사한다. 격리 DB에 위반 값 free를 넣은 경우 적용에 실패하고 원래 값이 보존됐다. 기존 검증 전용 DB의 말머리 위반은 읽기 전용 확인 결과 0건이었다.

[↑ 게시판 원자료](#점주-전체-게시판-트러블슈팅) · [↑ 포트폴리오 목차](#contents)

<a id="board-before"></a>

### 📋 기존 쿼리의 조건별 측정 결과

중앙값 ms (기준 대비 개선율) / p95 ms (개선율) / 검사 행 수 순이다. 양수는 단축을 뜻한다. 단계 1~3은 누적 적용이다.

|조건|종류|기준|1|2|3|final1|
|---|---|---:|---:|---:|---:|---:|
|all-p0|count|295.71 / 370.14 / 570000|611.87 (-106.9%) / 760.30 (-105.4%) / 540000|605.19 (-104.7%) / 642.68 (-73.6%) / 270901|559.36 (-89.2%) / 732.58 (-97.9%) / 270901|658.12 (-122.6%) / 762.62 (-106.0%) / 540000|
|all-p0|list|498.39 / 2529.83 / 300040|1.22 (+99.8%) / 1.63 (+99.9%) / 40|881.91 (-77.0%) / 948.04 (+62.5%) / 270921|801.27 (-60.8%) / 837.69 (+66.9%) / 270921|1.44 (+99.7%) / 2.02 (+99.9%) / 40|
|all-p0|api|964.33 / 1524.97 / 870058|651.82 (+32.4%) / 709.16 (+53.5%) / 540058|1500.04 (-55.6%) / 1664.03 (-9.1%) / 541840|1406.12 (-45.8%) / 1513.55 (+0.7%) / 541840|698.18 (+27.6%) / 814.29 (+46.6%) / 540058|
|all-p1000|count|308.42 / 361.82 / 570000|622.53 (-101.8%) / 658.62 (-82.0%) / 540000|592.52 (-92.1%) / 616.29 (-70.3%) / 270901|561.98 (-82.2%) / 692.46 (-91.4%) / 270901|683.98 (-121.8%) / 722.94 (-99.8%) / 540000|
|all-p1000|list|671.72 / 2516.64 / 340040|42.01 (+93.7%) / 47.69 (+98.1%) / 40040|1225.56 (-82.4%) / 3115.86 (-23.8%) / 290921|1823.21 (-171.4%) / 4039.45 (-60.5%) / 290921|49.05 (+92.7%) / 55.19 (+97.8%) / 40040|
|all-p1000|api|941.26 / 1370.49 / 910059|692.21 (+26.5%) / 742.68 (+45.8%) / 580059|2034.39 (-116.1%) / 2221.74 (-62.1%) / 561841|2088.10 (-121.8%) / 4138.94 (-202.0%) / 561841|753.24 (+20.0%) / 880.41 (+35.8%) / 580059|
|kim-p0|count|319.69 / 452.46 / 570000|627.20 (-96.2%) / 682.10 (-50.8%) / 540000|49.66 (+84.5%) / 54.54 (+87.9%) / 27901|51.54 (+83.9%) / 55.56 (+87.7%) / 27901|660.31 (-106.5%) / 765.84 (-69.3%) / 540000|
|kim-p0|list|339.80 / 2492.36 / 300332|1.44 (+99.6%) / 1.68 (+99.9%) / 332|77.11 (+77.3%) / 81.45 (+96.7%) / 27921|80.60 (+76.3%) / 86.42 (+96.5%) / 27921|1.45 (+99.6%) / 1.70 (+99.9%) / 332|
|kim-p0|api|691.55 / 1099.33 / 870333|646.32 (+6.5%) / 774.35 (+29.6%) / 540333|133.66 (+80.7%) / 142.62 (+87.0%) / 55823|140.97 (+79.6%) / 148.90 (+86.5%) / 55823|685.60 (+0.9%) / 782.45 (+28.8%) / 540333|
|kim-p1000|count|321.58 / 368.38 / 570000|626.01 (-94.7%) / 769.40 (-108.9%) / 540000|49.91 (+84.5%) / 66.36 (+82.0%) / 27901|52.32 (+83.7%) / 65.14 (+82.3%) / 27901|679.17 (-111.2%) / 800.49 (-117.3%) / 540000|
|kim-p1000|list|616.72 / 2534.45 / 698788|404.52 (+34.4%) / 416.35 (+83.6%) / 398788|92.50 (+85.0%) / 98.99 (+96.1%) / 47921|91.50 (+85.2%) / 95.25 (+96.2%) / 47921|445.86 (+27.7%) / 511.17 (+79.8%) / 398788|
|kim-p1000|api|894.02 / 3014.94 / 1268789|1045.56 (-17.0%) / 1170.85 (+61.2%) / 938789|151.18 (+83.1%) / 163.52 (+94.6%) / 75823|152.20 (+83.0%) / 158.05 (+94.8%) / 75823|1207.87 (-35.1%) / 1548.41 (+48.6%) / 938789|
|lee-p0|count|304.28 / 323.17 / 570000|640.10 (-110.4%) / 842.65 (-160.7%) / 540000|2.05 (+99.3%) / 2.93 (+99.1%) / 1441|2.01 (+99.3%) / 2.65 (+99.2%) / 1441|693.85 (-128.0%) / 818.07 (-153.1%) / 540000|
|lee-p0|list|319.17 / 1480.14 / 315546|18.62 (+94.2%) / 20.09 (+98.6%) / 15546|3.23 (+99.0%) / 4.01 (+99.7%) / 1461|2.97 (+99.1%) / 3.18 (+99.8%) / 1461|23.79 (+92.5%) / 26.70 (+98.2%) / 15546|
|lee-p0|api|667.58 / 2684.05 / 885548|656.49 (+1.7%) / 699.90 (+73.9%) / 555548|16.60 (+97.5%) / 19.73 (+99.3%) / 2904|16.29 (+97.6%) / 19.95 (+99.3%) / 2904|1260.02 (-88.7%) / 1413.90 (+47.3%) / 555548|
|lee-p20|count|329.64 / 398.37 / 570000|619.20 (-87.8%) / 772.64 (-94.0%) / 540000|1.99 (+99.4%) / 2.46 (+99.4%) / 1441|1.86 (+99.4%) / 2.15 (+99.5%) / 1441|805.96 (-144.5%) / 1599.53 (-301.5%) / 540000|
|lee-p20|list|757.44 / 1533.17 / 720546|420.74 (+44.5%) / 502.34 (+67.2%) / 420546|3.57 (+99.5%) / 4.42 (+99.7%) / 1861|3.53 (+99.5%) / 4.33 (+99.7%) / 1861|472.36 (+37.6%) / 518.77 (+66.2%) / 420546|
|lee-p20|api|2219.84 / 5414.32 / 1290548|1062.92 (+52.1%) / 1228.13 (+77.3%) / 960548|16.71 (+99.2%) / 21.88 (+99.6%) / 3304|16.13 (+99.3%) / 20.52 (+99.6%) / 3304|1107.63 (+50.1%) / 1227.37 (+77.3%) / 960548|
|contains-p0|count|146.65 / 176.78 / 354000|463.78 (-216.3%) / 485.45 (-174.6%) / 324000|625.27 (-326.4%) / 635.05 (-259.2%) / 270901|663.68 (-352.6%) / 819.98 (-363.8%) / 270901|490.59 (-234.5%) / 516.44 (-192.1%) / 324000|
|contains-p0|list|168.46 / 185.96 / 300040|1.15 (+99.3%) / 1.37 (+99.3%) / 132|740.14 (-339.3%) / 788.32 (-323.9%) / 270921|797.81 (-373.6%) / 918.53 (-393.9%) / 270921|1.26 (+99.3%) / 1.43 (+99.2%) / 132|
|contains-p0|api|364.42 / 444.95 / 654057|502.56 (-37.9%) / 643.92 (-44.7%) / 324149|1350.80 (-270.7%) / 1383.49 (-210.9%) / 541839|1384.50 (-279.9%) / 1540.55 (-246.2%) / 541839|520.55 (-42.8%) / 591.94 (-33.0%) / 324149|
|contains-p1000|count|150.26 / 161.81 / 354000|471.50 (-213.8%) / 538.51 (-232.8%) / 324000|619.02 (-312.0%) / 644.73 (-298.4%) / 270901|641.36 (-326.8%) / 712.17 (-340.1%) / 270901|504.83 (-236.0%) / 637.75 (-294.1%) / 324000|
|contains-p1000|list|202.88 / 276.78 / 340040|150.63 (+25.8%) / 168.51 (+39.1%) / 120158|768.76 (-278.9%) / 885.97 (-220.1%) / 290921|979.55 (-382.8%) / 2086.86 (-654.0%) / 290921|157.68 (+22.3%) / 170.33 (+38.5%) / 120158|
|contains-p1000|api|391.81 / 476.87 / 694059|652.93 (-66.6%) / 837.73 (-75.7%) / 444177|1425.23 (-263.8%) / 1480.60 (-210.5%) / 561841|1469.13 (-275.0%) / 1593.23 (-234.1%) / 561841|698.85 (-78.4%) / 758.11 (-59.0%) / 444177|
|prefix-p0|count|109.56 / 118.79 / 327000|430.70 (-293.1%) / 606.70 (-410.7%) / 297000|615.88 (-462.1%) / 683.96 (-475.8%) / 270901|606.52 (-453.6%) / 666.76 (-461.3%) / 270901|477.58 (-335.9%) / 559.66 (-371.2%) / 297000|
|prefix-p0|list|131.50 / 191.09 / 300040|1.29 (+99.0%) / 1.47 (+99.2%) / 224|686.37 (-422.0%) / 723.96 (-278.9%) / 270921|682.46 (-419.0%) / 740.12 (-287.3%) / 270921|1.42 (+98.9%) / 1.85 (+99.0%) / 224|
|prefix-p1000|count|108.46 / 114.66 / 327000|429.59 (-296.1%) / 477.01 (-316.0%) / 297000|600.72 (-453.9%) / 650.98 (-467.8%) / 270901|598.63 (-451.9%) / 621.33 (-441.9%) / 270901|456.15 (-320.6%) / 501.43 (-337.3%) / 297000|
|prefix-p1000|list|146.01 / 161.82 / 340040|266.55 (-82.6%) / 294.07 (-81.7%) / 218782|700.50 (-379.8%) / 810.77 (-401.0%) / 290921|695.79 (-376.5%) / 765.02 (-372.8%) / 290921|288.00 (-97.2%) / 336.32 (-107.8%) / 218782|

[↑ 게시판 원자료](#점주-전체-게시판-트러블슈팅) · [↑ 포트폴리오 목차](#contents)

<a id="board-after"></a>

### 📋 개선 쿼리의 조건별 측정 결과

중앙값 ms (기준 대비 개선율) / p95 ms (개선율) / 검사 행 수 순이다. 양수는 단축을 뜻한다. baseline은 최초 대비, 그 이후는 baseline 대비다. 단계 1~3은 누적 적용이다.

|조건|종류|최초|baseline|1|2|3|final123|
|---|---|---:|---:|---:|---:|---:|---:|
|all-p0|count|295.71 / 370.14 / 570000|96.78 (+67.3%) / 121.71 (+67.1%) / 300000|61.61 (+36.3%) / 86.48 (+28.9%) / 270000|32.13 (+66.8%) / 36.44 (+70.1%) / 0|34.69 (+64.2%) / 36.21 (+70.2%) / 0|37.48 (+61.3%) / 39.07 (+67.9%) / 0|
|all-p0|list|498.39 / 2529.83 / 300040|224.42 (+55.0%) / 288.99 (+88.6%) / 300020|3.12 (+98.6%) / 3.82 (+98.7%) / 20|0.84 (+99.6%) / 1.81 (+99.4%) / 20|0.79 (+99.6%) / 0.95 (+99.7%) / 20|1.02 (+99.5%) / 1.33 (+99.5%) / 20|
|all-p0|api|964.33 / 1524.97 / 870058|365.80 (+62.1%) / 427.41 (+72.0%) / 600039|86.55 (+76.3%) / 110.77 (+74.1%) / 270039|43.63 (+88.1%) / 47.18 (+89.0%) / 39|45.50 (+87.6%) / 47.86 (+88.8%) / 39|46.05 (+87.4%) / 49.70 (+88.4%) / 39|
|all-p1000|count|308.42 / 361.82 / 570000|100.80 (+67.3%) / 123.19 (+66.0%) / 300000|74.99 (+25.6%) / 139.32 (-13.1%) / 270000|32.36 (+67.9%) / 34.91 (+71.7%) / 0|36.40 (+63.9%) / 47.10 (+61.8%) / 0|34.56 (+65.7%) / 36.95 (+70.0%) / 0|
|all-p1000|list|671.72 / 2516.64 / 340040|282.13 (+58.0%) / 344.06 (+86.3%) / 320020|53.86 (+80.9%) / 70.47 (+79.5%) / 20020|22.62 (+92.0%) / 24.14 (+93.0%) / 20020|23.53 (+91.7%) / 25.93 (+92.5%) / 20020|23.61 (+91.6%) / 25.68 (+92.5%) / 20020|
|all-p1000|api|941.26 / 1370.49 / 910059|348.32 (+63.0%) / 451.10 (+67.1%) / 620040|138.12 (+60.3%) / 170.94 (+62.1%) / 290040|68.88 (+80.2%) / 124.20 (+72.5%) / 20040|70.33 (+79.8%) / 92.04 (+79.6%) / 20040|69.86 (+79.9%) / 76.42 (+83.1%) / 20040|
|kim-p0|count|319.69 / 452.46 / 570000|59.76 (+81.3%) / 93.27 (+79.4%) / 30000|80.72 (-35.1%) / 107.17 (-14.9%) / 30000|4.46 (+92.5%) / 5.24 (+94.4%) / 27000|3.81 (+93.6%) / 4.56 (+95.1%) / 27000|4.28 (+92.8%) / 4.85 (+94.8%) / 27000|
|kim-p0|list|339.80 / 2492.36 / 300332|67.95 (+80.0%) / 113.13 (+95.5%) / 30020|4.13 (+93.9%) / 5.10 (+95.5%) / 166|0.79 (+98.8%) / 0.96 (+99.1%) / 20|0.79 (+98.8%) / 1.10 (+99.0%) / 20|0.86 (+98.7%) / 0.97 (+99.1%) / 20|
|kim-p0|api|691.55 / 1099.33 / 870333|198.36 (+71.3%) / 237.56 (+78.4%) / 60923|122.21 (+38.4%) / 148.91 (+37.3%) / 31069|13.92 (+93.0%) / 17.23 (+92.7%) / 27923|14.74 (+92.6%) / 19.37 (+91.8%) / 27923|13.58 (+93.2%) / 16.29 (+93.1%) / 27923|
|kim-p1000|count|321.58 / 368.38 / 570000|66.48 (+79.3%) / 87.98 (+76.1%) / 30000|93.20 (-40.2%) / 108.13 (-22.9%) / 30000|4.01 (+94.0%) / 5.46 (+93.8%) / 27000|3.98 (+94.0%) / 4.72 (+94.6%) / 27000|4.18 (+93.7%) / 4.86 (+94.5%) / 27000|
|kim-p1000|list|616.72 / 2534.45 / 698788|70.32 (+88.6%) / 118.38 (+95.3%) / 50020|101.22 (-43.9%) / 117.46 (+0.8%) / 50020|26.47 (+62.4%) / 29.51 (+75.1%) / 20020|28.13 (+60.0%) / 31.88 (+73.1%) / 20020|27.76 (+60.5%) / 30.21 (+74.5%) / 20020|
|kim-p1000|api|894.02 / 3014.94 / 1268789|231.26 (+74.1%) / 305.13 (+89.9%) / 80923|216.28 (+6.5%) / 289.64 (+5.1%) / 80923|41.80 (+81.9%) / 46.87 (+84.6%) / 47923|43.50 (+81.2%) / 49.58 (+83.7%) / 47923|42.49 (+81.6%) / 49.17 (+83.9%) / 47923|
|lee-p0|count|304.28 / 323.17 / 570000|7.08 (+97.7%) / 8.95 (+97.2%) / 600|6.82 (+3.7%) / 8.28 (+7.4%) / 600|0.82 (+88.5%) / 0.94 (+89.5%) / 540|0.73 (+89.8%) / 0.82 (+90.9%) / 540|0.77 (+89.1%) / 1.02 (+88.6%) / 540|
|lee-p0|list|319.17 / 1480.14 / 315546|8.80 (+97.2%) / 10.65 (+99.3%) / 620|8.29 (+5.9%) / 11.01 (-3.4%) / 620|2.19 (+75.1%) / 2.85 (+73.2%) / 560|2.01 (+77.2%) / 2.36 (+77.8%) / 560|2.96 (+66.3%) / 4.81 (+54.8%) / 560|
|lee-p0|api|667.58 / 2684.05 / 885548|57.83 (+91.3%) / 75.05 (+97.2%) / 2124|44.40 (+23.2%) / 58.06 (+22.6%) / 2124|11.63 (+79.9%) / 14.01 (+81.3%) / 2004|12.09 (+79.1%) / 15.00 (+80.0%) / 2004|20.09 (+65.3%) / 32.11 (+57.2%) / 2004|
|lee-p20|count|329.64 / 398.37 / 570000|6.71 (+98.0%) / 8.28 (+97.9%) / 600|6.82 (-1.7%) / 10.27 (-23.9%) / 600|0.60 (+91.0%) / 0.74 (+91.0%) / 540|0.84 (+87.5%) / 1.01 (+87.9%) / 540|1.04 (+84.5%) / 1.94 (+76.6%) / 540|
|lee-p20|list|757.44 / 1533.17 / 720546|6.17 (+99.2%) / 8.18 (+99.5%) / 1020|8.19 (-32.7%) / 11.00 (-34.4%) / 1020|2.12 (+65.6%) / 2.48 (+69.7%) / 960|2.38 (+61.4%) / 2.90 (+64.5%) / 960|3.43 (+44.4%) / 4.31 (+47.3%) / 960|
|lee-p20|api|2219.84 / 5414.32 / 1290548|51.88 (+97.7%) / 67.79 (+98.7%) / 2524|48.64 (+6.2%) / 57.29 (+15.5%) / 2524|12.98 (+75.0%) / 15.46 (+77.2%) / 2404|11.58 (+77.7%) / 15.20 (+77.6%) / 2404|12.26 (+76.4%) / 15.21 (+77.6%) / 2404|
|contains-p0|count|146.65 / 176.78 / 354000|150.14 (-2.4%) / 227.00 (-28.4%) / 300000|1083.26 (-621.5%) / 1345.34 (-492.7%) / 270000|395.56 (-163.5%) / 516.73 (-127.6%) / 270000|54.19 (+63.9%) / 61.91 (+72.7%) / 270000|54.35 (+63.8%) / 57.71 (+74.6%) / 270000|
|contains-p0|list|168.46 / 185.96 / 300040|231.95 (-37.7%) / 279.78 (-50.4%) / 300020|3.30 (+98.6%) / 3.69 (+98.7%) / 112|1.01 (+99.6%) / 1.10 (+99.6%) / 112|0.98 (+99.6%) / 1.45 (+99.5%) / 112|0.84 (+99.6%) / 1.12 (+99.6%) / 112|
|contains-p0|api|364.42 / 444.95 / 654057|402.49 (-10.4%) / 531.76 (-19.5%) / 600038|1147.29 (-185.1%) / 1373.35 (-158.3%) / 270130|415.31 (-3.2%) / 472.41 (+11.2%) / 270130|65.20 (+83.8%) / 77.44 (+85.4%) / 270130|66.43 (+83.5%) / 71.29 (+86.6%) / 270130|
|contains-p1000|count|150.26 / 161.81 / 354000|163.65 (-8.9%) / 209.36 (-29.4%) / 300000|1072.29 (-555.3%) / 1284.24 (-513.4%) / 270000|400.97 (-145.0%) / 448.15 (-114.1%) / 270000|57.19 (+65.1%) / 94.11 (+55.0%) / 270000|53.80 (+67.1%) / 58.12 (+72.2%) / 270000|
|contains-p1000|list|202.88 / 276.78 / 340040|226.41 (-11.6%) / 289.47 (-4.6%) / 320020|116.72 (+48.4%) / 317.01 (-9.5%) / 100138|120.18 (+46.9%) / 132.81 (+54.1%) / 100138|122.48 (+45.9%) / 133.70 (+53.8%) / 100138|121.77 (+46.2%) / 128.28 (+55.7%) / 100138|
|contains-p1000|api|391.81 / 476.87 / 694059|424.73 (-8.4%) / 526.42 (-10.4%) / 620040|473.48 (-11.5%) / 508.04 (+3.5%) / 370158|536.15 (-26.2%) / 713.73 (-35.6%) / 370158|187.57 (+55.8%) / 195.20 (+62.9%) / 370158|188.84 (+55.5%) / 213.08 (+59.5%) / 370158|
|prefix-p0|count|109.56 / 118.79 / 327000|114.47 (-4.5%) / 179.37 (-51.0%) / 300000|364.81 (-218.7%) / 417.46 (-132.7%) / 270000|388.87 (-239.7%) / 417.36 (-132.7%) / 270000|7.64 (+93.3%) / 8.16 (+95.5%) / 27000|8.06 (+93.0%) / 8.69 (+95.2%) / 27000|
|prefix-p0|list|131.50 / 191.09 / 300040|197.84 (-50.4%) / 239.78 (-25.5%) / 300020|0.99 (+99.5%) / 1.21 (+99.5%) / 204|1.04 (+99.5%) / 1.18 (+99.5%) / 204|1.02 (+99.5%) / 1.18 (+99.5%) / 204|1.01 (+99.5%) / 1.18 (+99.5%) / 204|
|prefix-p1000|count|108.46 / 114.66 / 327000|125.60 (-15.8%) / 152.11 (-32.7%) / 300000|366.09 (-191.5%) / 440.15 (-189.4%) / 270000|406.40 (-223.6%) / 469.70 (-208.8%) / 270000|7.89 (+93.7%) / 8.67 (+94.3%) / 27000|8.00 (+93.6%) / 8.66 (+94.3%) / 27000|
|prefix-p1000|list|146.01 / 161.82 / 340040|184.95 (-26.7%) / 281.97 (-74.3%) / 320020|209.20 (-13.1%) / 239.29 (+15.1%) / 198762|223.82 (-21.0%) / 236.41 (+16.2%) / 198762|223.54 (-20.9%) / 354.93 (-25.9%) / 198762|225.18 (-21.7%) / 234.39 (+16.9%) / 198762|

[↑ 게시판 원자료](#점주-전체-게시판-트러블슈팅) · [↑ 포트폴리오 목차](#contents)
