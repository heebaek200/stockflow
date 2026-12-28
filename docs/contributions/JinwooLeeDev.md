# 👤 JinwooLeeDev · StockFlow 개인 기여

[GitHub 프로필](https://github.com/JinwooLeeDev) · [팀원별 대표 사례](../troubleshooting/README.md#case-index) · [서비스 소개와 팀원별 기여](../index.md)

**글 목록을 읽는 SQL은 1.22ms까지 줄었는데, 왜 API 응답에는 651.82ms가 걸렸을까요?** 게시판을 구현하면서 첫 페이지에 표시할 글 20건과 전체 글 수를 구하는 비용을 따로 측정했습니다.

인증·점원 권한, 거래처·발주, 판매 통계와 게시판의 서버와 화면을 맡았습니다. 발주 추천 수식을 검증하고 설정·소비 마감·추천 결과 화면도 구현했습니다.

## 🎯 대표 성과

| 🔬 [목록 조회 뒤에 남은 건수 계산 비용](../troubleshooting/README.md#case-board-query-plan) | 🌐 [다국어 번역 사전 검증](../troubleshooting/README.md#case-translation-validation) |
| :--- | :--- |
| 가상 게시글 30만 건을 단일 클라이언트로 조회했습니다. 전체 목록 첫 페이지 응답 중앙값이 **964.33ms**에서 작성자 조회와 건수 계산을 분리한 뒤 **365.80ms**, 복합 인덱스 3개를 적용한 뒤 **46.05ms**로 줄었습니다. | 합성 데이터로 Gemini를 **23회 호출**했습니다. 응답 필드 불일치를 보완하고 이미 성공한 번역을 보존한 채 실패한 작업을 재개해 **세 언어 21개 시나리오**를 마쳤습니다. |

## 🧰 트러블슈팅과 기술적 의사 결정

🛠️ 트러블슈팅 **8건**　·　🧭 기술적 의사 결정 **5건**　·　[팀 전체 사례](../troubleshooting/README.md#case-index)

| 📊 게시판과 다국어 검증 | 🔐 로그인과 점원 권한 |
| :--- | :--- |
| 🛠️ [게시판 응답 중앙값 964.33ms → 46.05ms](../troubleshooting/README.md#case-board-query-plan)<br><br>🛠️ [조회 방식 변경 후 9시간 밀린 작성 시각](../troubleshooting/README.md#case-board-utc)<br><br>🛠️ [타 점포 접근 거절 후 사라진 복귀 메뉴](../troubleshooting/README.md#case-handover-access)<br><br>🧭 [번역 한 건이 실패해도 이미 받은 결과를 지키는 방법](../troubleshooting/README.md#case-translation-validation) | 🧭 [비밀번호 변경 후 다른 서버의 로그인 무효화](../troubleshooting/README.md#case-staff-token-version)<br><br>🧭 [같은 이메일로 만든 세 계정의 매장과 이용권 분리](../troubleshooting/README.md#case-social-identity)<br><br>🧭 [다른 탭에서 갱신한 뒤 도착한 인증 실패 처리](../troubleshooting/README.md#case-session-renewal) |

| 📦 거래처와 발주 | 📈 판매 분석과 발주 추천 |
| :--- | :--- |
| 🛠️ [발주와 실입고가 품목을 잠그는 순서 통일](../troubleshooting/README.md#case-item-lock-order)<br><br>🛠️ [발주 20건의 SQL 실행 횟수 45회 → 4회](../troubleshooting/README.md#case-order-batch)<br><br>🛠️ [단위 기록이 없는 과거 발주의 원래 수량 복원](../troubleshooting/README.md#case-order-unit-snapshot) | 🛠️ [늦게 입력한 입고의 실제 날짜로 회전율 복원](../troubleshooting/README.md#case-backdated-turnover)<br><br>🛠️ [35일로 저장한 참조 기간이 28일로 바뀐 이유](../troubleshooting/README.md#case-settings-refresh)<br><br>🧭 [품목 단위가 바뀌어도 추천 이력은 한 건만 유지](../troubleshooting/README.md#case-recommendation-unit-refresh) |

## 📊 점주 게시판에서 글 30만 건 중 첫 20건을 보여 주기까지

[점주 게시판 #175](https://github.com/heebaek200/stockflow/issues/175)는 최신 글 20건과 함께 전체 건수와 작성자 이름도 보여 줍니다. 처음에는 최신 글을 빨리 찾는 데 집중했습니다. 정렬에 맞는 인덱스를 추가해 [목록 SQL을 498.39ms에서 1.22ms로 단축](https://github.com/heebaek200/stockflow/pull/183)했는데도 API 응답은 651.82ms가 걸렸습니다. 전체 건수를 세는 동안 작성자 정보를 27만 번 조회하고 있었습니다.

그래서 **어떤 글을 보여 줄지 먼저 결정하고, 그 글의 작성자만 한 번에 조회**하도록 바꿨습니다. [전체·제목 검색](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/board/repository/OwnerPostRepository.java)에서는 건수를 셀 때 작성자 테이블을 제외했습니다. 작성자명 검색은 동명이인을 놓치지 않도록 이름이 일치하는 점주 ID를 모두 구한 뒤 글을 조회했습니다. [게시판 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/board/service/OwnerBoardService.java)에서 한 페이지의 글과 작성자 정보를 같은 트랜잭션 안에서 조합했습니다.

| 목록 API 응답 시간 중앙값 | 변경 전 | 쿼리 변경 후 | 복합 인덱스 3개 적용 후 |
|---|---:|---:|---:|
| 전체 최신순 · 첫 페이지 | 964.33ms | 365.80ms | **46.05ms** |
| 전체 최신순 · 페이지 번호 1000 | 941.26ms | 348.32ms | **69.86ms** |
| 제목에 ‘교대’ 포함 · 첫 페이지 | 364.42ms | 402.49ms | **66.43ms** |

제목 검색은 쿼리만 바꿨을 때 오히려 느려졌습니다. 삭제 여부와 제목을 함께 담은 인덱스에서 건수를 세도록 해 비용을 줄였습니다. 다만 제목 중간에 들어간 단어까지 찾으려면 삭제되지 않은 글 27만 건을 여전히 검사합니다.

[측정 조건](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/board-performance.md)을 맞추기 위해 격리된 MySQL 8.4.13에 가상 점주 901명과 글 30만 건을 준비했고, 이 중 3만 건은 논리 삭제 상태였습니다. 단일 클라이언트로 각 조건을 5회 예열하고 30회씩 순차 측정했습니다. 변경 전후의 글 순서와 전체 건수, 공개 필드도 대조했습니다. [전체 결과와 실행 계획](../troubleshooting/README.md#board-result)은 이 데이터 분포에서 얻은 값이며 동시 접속 부하는 측정하지 않았습니다.

### 🏪 인수인계 글은 점주와 해당 점포의 점원에게만

[점주 전체 게시판 화면](https://github.com/heebaek200/stockflow/pull/191)은 로그인한 점주가 점포를 고르기 전에도 사용할 수 있습니다. 반면 교대할 점원에게 남긴 글은 다른 점포에 보이면 안 됩니다. [인수인계 API](https://github.com/heebaek200/stockflow/pull/193)에서 목록과 건수, 글 상세를 모두 점포별로 조회하고 댓글은 부모 글까지 대조했습니다.

[인수인계 화면](https://github.com/heebaek200/stockflow/pull/196)에서는 점포를 바꾸거나 접근 권한을 잃으면 기존 글과 댓글, 작성 중인 내용, 검색 결과를 지우고 이전 요청의 응답을 폐기했습니다. [화면 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/handoverBoard.test.js)로 타 점포 주소를 직접 열어도 점포명과 글이 보이지 않고, 배정 회수 후에는 기존 내용이 사라지는지 확인했습니다. 이후 [소유 점주의 글·댓글 삭제 권한](https://github.com/heebaek200/stockflow/pull/264)은 heebaek200이 추가했습니다.

## 🔐 로그인 유지와 권한 회수를 함께 처리한 방법

### 🪟 두 탭에서 동시에 인증이 만료되면

[Redis와 JWT 기술 검증](https://github.com/heebaek200/stockflow/pull/16)을 거쳐 **같은 계정의 토큰 갱신과 다른 계정의 새 로그인**을 구분했습니다. 같은 로그인에서 갱신만 일어났다면 입력 중이던 내용을 유지해야 합니다. 반면 다른 탭에서 계정을 바꾸면 이전 점주의 요청을 새 점주의 권한으로 재시도해서는 안 됩니다.

[다중 탭 인증 보완](https://github.com/heebaek200/stockflow/pull/71)에서 요청을 시작한 로그인과 현재 로그인이 일치할 때만 인증 재시도를 허용했습니다. 같은 로그인에서 두 탭이 동시에 갱신하면 한 탭이 갱신을 맡고 결과를 공유합니다. 테스트용 토큰의 만료 시간을 5초로 줄여 실제 백엔드에 동시에 요청한 결과, **두 요청이 모두 401을 받은 뒤 갱신은 한 번만 실행됐고 재시도 두 건은 모두 200**으로 응답했습니다.

[Google·네이버 인증](https://github.com/heebaek200/stockflow/pull/99)에서는 같은 이메일로 직접 가입한 계정과 각 소셜 계정을 구분했습니다. [소셜 로그인 화면](https://github.com/heebaek200/stockflow/pull/103)도 기존 인증 흐름에 연결해 콜백이 돌아오면 현재 계정을 다시 확인한 뒤 계정 화면으로 이동하게 했습니다.

### 🔑 같은 JWT로 서버 두 곳에서 점원 권한 확인

[점원 계정 #27](https://github.com/heebaek200/stockflow/issues/27)을 맡았을 때 이용권 기능은 개발 중이었습니다. 저는 [테스트에서만 이용권 판정을 대신 처리하는 방식](https://github.com/heebaek200/stockflow/issues/27#issuecomment-7473590584)을 제안하고 [12월 7일 인증을 먼저 구현](https://github.com/heebaek200/stockflow/discussions/112#discussioncomment-20199559)했습니다. 12월 8일 yunah111111의 [이용권 서비스](https://github.com/heebaek200/stockflow/pull/116)가 병합되자 [테스트 대역을 실제 서비스로 교체](https://github.com/heebaek200/stockflow/discussions/126#discussioncomment-20227529)하고 [미구매·만료·환불 상태에서 점원 등록이 거절되는지](https://github.com/heebaek200/stockflow/pull/122) 확인했습니다.

점주가 점원의 비밀번호를 재설정하면 점원 계정의 [인증 버전](https://github.com/heebaek200/stockflow/pull/110)을 올렸습니다. 이후 점원이 보낸 요청에서 Redis에 저장한 로그인 당시 버전과 DB의 최신 버전이 다르면 기존 로그인을 거절했습니다. 반면 점주의 배정·권한 변경은 [요청마다 최신 배정과 개별 권한을 확인](https://github.com/heebaek200/stockflow/pull/117)하도록 했습니다. 대시보드를 볼 수 있는 점원이라도 실입고 정정 권한까지 갖는 것은 아니기 때문입니다.

[두 HTTP 서버를 띄운 통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/account/StoreAuthorizationIntegrationTest.java#L159-L185)에서 점원의 JWT를 재발급하지 않고 권한만 바꿨습니다. 배정을 회수하자 두 서버 모두 대시보드 접근을 거절했습니다. 배정을 복원한 뒤의 [공통 권한 검사 결과](https://github.com/heebaek200/stockflow/pull/124)도 양쪽이 같았습니다.

| 점주가 부여한 권한 | 대시보드 조회 | 실입고 정정 |
|---|---|---|
| 배정 복원 후 실입고 정정만 허용 | 403 거절 | 200 허용 |
| 대시보드 조회만 허용하도록 변경 | 200 허용 | 403 거절 |

이후 heebaek200은 [숫자 ID를 재사용한 새 계정](../troubleshooting/README.md#case-account-identity)을 UUID로 구별했고, life-random은 [점주 비밀번호 변경](../troubleshooting/README.md#case-owner-password-recovery)에도 인증 버전 검사를 적용했습니다.

## 📦 발주와 실입고가 같은 두 품목을 처리한다면

발주는 주문한 수량을 남기는 일이고 실입고는 실제 받은 만큼 재고를 늘리는 일입니다. [거래처·발주 #48](https://github.com/heebaek200/stockflow/issues/48)에서 주문 정보와 상세 품목을 한 트랜잭션으로 저장하고, 주문을 수정하거나 삭제해도 현재고와 실입고 기록은 유지했습니다.

[리뷰에서 지적된 잠금 순서](https://github.com/heebaek200/stockflow/pull/149#issuecomment-7573932976)를 확인했습니다. 발주가 우유와 원두를 입력 순서대로 잠그고, 실입고는 원두와 우유 순서로 잠그면 각 요청이 상대가 보유한 품목을 기다릴 수 있습니다. 격리한 MySQL에서 두 요청이 첫 품목을 잠근 시점을 맞춰 실행하자 한 요청이 500으로 실패했습니다.

[발주도 품목 ID 오름차순으로 잠그도록 변경](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/ordering/service/PurchaseService.java#L203-L218)했습니다. **잠금 순서만 통일하고 사용자의 입력 순서는 유지**했습니다. 두 번째로 고른 품목을 발주할 수 없다면 화면에서도 두 번째 행에 오류를 표시해야 하기 때문입니다. [같은 조건으로 다시 실행](https://github.com/heebaek200/stockflow/pull/149#issuecomment-7574238564)하자 역순으로 입력한 두 발주와 발주·실입고 조합에서 각각 두 요청이 모두 201로 성공했습니다.

발주 목록에서는 거래처와 상세 품목을 한 건씩 읽는 비용도 컸습니다. [한 페이지의 발주 ID를 모아 상세 품목을 일괄 조회](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/ordering/service/PurchaseService.java#L154-L172)하고 발주별로 묶었습니다. 거래처 20곳에 품목 두 개씩 발주한 20건을 조회할 때 **서비스의 SQL 실행 횟수가 45회에서 4회**로 줄었습니다. 인증 처리는 측정에서 제외했습니다.

## 📈 매출과 회전율은 어느 날짜를 기준으로 계산할까?

### 🗓️ 지난달 매출과 이번 달 취소 금액 구분

[판매 통계 API](https://github.com/heebaek200/stockflow/pull/151)는 최초 판매를 원래 업무 월에 남겨 두고 정정·취소 차액을 처리한 달에 합산합니다. 단가가 바뀌어도 이전 매출이 달라지지 않도록 판매 당시 기록한 금액을 사용했습니다. [대시보드 화면](https://github.com/heebaek200/stockflow/pull/153)에서는 이번 달 판매보다 취소가 많으면 음수 순판매량도 표시했습니다.

a67286268-oss가 진행한 [교차 검증](https://github.com/heebaek200/stockflow/pull/222)에서는 11월에 판매한 레몬 파운드 19개를 12월에 10개로 정정한 뒤 취소했습니다. [DB 대조 결과](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/analytics.md#데모-db-대조--판매-26663) 11월 매출은 유지됐고 12월 매출에서 정정분 40,500원과 취소분 45,000원이 각각 차감됐습니다.

[a67286268-oss가 반영한 후속 개선](https://github.com/heebaek200/stockflow/pull/272)에서는 제가 구현한 월별 집계를 유지하면서, 순매출이 음수인 달에도 연도별 색상을 구분하고 매출과 회전율의 집계 기간을 따로 표시했습니다.

### 📉 어제 받은 입고를 오늘 입력해도 어제 마감에 반영

[회전율 계산](https://github.com/heebaek200/stockflow/pull/160)에서는 판매 품목의 순판매량 또는 원재료의 소비 출고량을 일별 마감 재고의 평균으로 나눴습니다. [리뷰 사례](https://github.com/heebaek200/stockflow/pull/160#issuecomment-7612007520)를 통해 각 기록에 저장된 변경 직후 수량이 해당 업무일의 마감 수량과 달라질 수 있음을 확인했습니다.

12월 1일 초기 재고가 10개인 품목을 3일에 2개 판매한 뒤, 2일에 받은 5개를 늦게 입력한 경우입니다.

| 12월 2~3일 조회 | 2일 마감 | 3일 마감 | 평균 재고 | 회전율 |
|---|---:|---:|---:|---:|
| 각 기록의 처리 직후 수량 사용 | 13개 | 8개 | 10.5개 | 0.1905회 |
| 업무일 순서로 증감량 누적 | 15개 | 13개 | 14개 | **0.1429회** |

[기간 시작 전 재고에 업무일별 증감량을 더하고](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/TurnoverService.java#L98-L118) 변동이 없는 날에는 전날 마감 재고를 이월했습니다. [통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/recommendation/TurnoverApiIntegrationTest.java#L173-L203)에서 이틀간 순판매량 2개를 평균 재고 14개로 나눈 값과 기간을 바꾼 결과를 함께 검증했습니다.

## 🧮 추천 결과에서 ‘0개’와 ‘계산할 수 없음’을 구분한 이유

점주에게 0개는 지금 더 주문할 필요가 없다는 판단입니다. 소비 자료가 부족할 때 0개라고 표시하면 발주를 건너뛸 수 있습니다. [추천 수식 검증](https://github.com/heebaek200/stockflow/pull/40)에서 고정 입력과 손으로 계산한 기대값을 준비해 두 상황을 분리했습니다.

- **추가 발주량 0개** — [검증 사례 T15-가](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/technical-validation/reorder-formula.md#4-테스트-사례별-검증-결과)에서 예상 소비량 8개와 안전재고 2개를 합치면 현재고 10개로 충당할 수 있습니다. 최소 주문 수량이 12개여도 권장량은 0개입니다.
- **산출 불가** — 매장 이력과 상권 참고량을 모두 사용할 수 없는 경우에는 수량을 비워 두고 [추천 화면에 사유와 함께 ‘—’를 표시](https://github.com/heebaek200/stockflow/pull/207)했습니다.

a67286268-oss가 구현한 [추천량 산정 API](https://github.com/heebaek200/stockflow/pull/181)와 [AI 설명](https://github.com/heebaek200/stockflow/pull/194)을 화면에 연결했습니다. 다음 달 수요와 예정 입고일부터 필요한 발주량을 나눠 보여 주고, AI 설명이 없어도 서버가 계산한 수량과 근거는 남겼습니다. [응답의 단위가 선택 당시와 달라지면](https://github.com/heebaek200/stockflow/pull/207#issuecomment-7797570615) 품목 정보만 다시 조회해 이미 성공한 추천을 두 번 저장하지 않도록 했습니다.

이후 a67286268-oss는 [추천을 산출할 수 없는 경우](https://github.com/heebaek200/stockflow/pull/293)에 유효 입고 횟수와 참조 기간, 실제 소비 관측일을 함께 표시하도록 서버 설명을 보완했습니다.

### 💾 품목 목록을 다시 읽어도 작성 중인 설정 유지

[추천 설정과 소비 마감 화면](https://github.com/heebaek200/stockflow/pull/202)에서 회전율과 추천 설정이 같은 품목 목록을 사용합니다. 한쪽에서 삭제된 품목을 조회해 목록을 새로 읽는 동안 다른 쪽에서 입력한 참조 기간까지 기본값으로 돌아가는 경우가 있었습니다.

[최초 로딩과 목록 갱신을 구분](https://github.com/heebaek200/stockflow/pull/202#issuecomment-7793555998)해 삭제된 품목만 정리하고 남은 품목의 입력과 저장 요청을 유지했습니다. [화면 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/recommendationReview.test.js)에서 참조 기간 35일을 저장하던 중 목록을 다시 조회한 뒤 확보 기간만 9일로 바꿔도, 참조 기간이 기본값 28일로 덮이지 않고 35일로 남는 것을 확인했습니다.

## 🌐 번역 응답을 기다리는 동안 원문을 읽을 수 있을까?

게시판을 열 때마다 같은 제목을 다시 번역하면 읽는 사람은 기다리고, 발주 추천과 함께 쓰는 외부 호출 한도도 소모됩니다. 저는 [합성 데이터로 일곱 단계의 검증](https://github.com/heebaek200/stockflow/issues/141#issuecomment-7938496326)을 진행한 뒤, 실제 모델의 응답 형식과 처리 시간을 확인하려고 [별도 무료 프로젝트로 Spring AI와 Gemini를 연결](https://github.com/heebaek200/stockflow/issues/141#issuecomment-8135039391)했습니다.

영어·일본어·중국어 간체를 일곱 조건씩 시험했습니다. 성공한 21회의 평균 응답 시간은 **2,497ms**였습니다. 최초 JSON 필드 불일치는 응답 스키마를 지정해 바로잡았고, 일본어 목록 요청이 실패했을 때는 기존 성공 결과를 남겨 둔 채 재개했습니다. 후자의 HTTP 상태와 원인은 당시 기록에서 확인할 수 없었습니다.

원문을 먼저 제공하고 번역은 비동기로 받아 재사용하는 안을 제안했습니다. [팀장과 합의한 초기 기준](https://github.com/heebaek200/stockflow/issues/141#issuecomment-8135167707)은 실패·재시도를 포함해 두 서버의 호출량을 합산하는 것입니다. 이 결과는 **사전 기술 검증**이며 실제 사용자 데이터나 서비스 운영 부하를 대상으로 측정하지 않았습니다.

## 🛠️ 설계와 구현 범위

| 담당 영역 | 직접 진행한 작업 | 관련 PR |
|---|---|---|
| 인증과 점원 관리 | [점원 관리 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/service/StaffService.java)에서 배정과 권한이 변경되면 이전 값과 작업자를 기록했습니다. 같은 권한을 다시 요청하면 이력을 추가하지 않습니다. | [계정 화면 #133](https://github.com/heebaek200/stockflow/pull/133) · [배정 화면 #143](https://github.com/heebaek200/stockflow/pull/143) |
| 거래처와 발주 | 거래처와 다품목 주문을 관리하고, 과거 발주에서 단위를 확인할 수 없는 품목은 다시 선택해도 저장된 수량을 보존했습니다. | [API #149](https://github.com/heebaek200/stockflow/pull/149) · [화면 #163](https://github.com/heebaek200/stockflow/pull/163) |
| 판매 통계와 회전율 | 매출과 순판매량을 차트와 표로 표시하고 품목별 기본 수식과 사용자 수식을 설정할 수 있게 했습니다. | [통계 #153](https://github.com/heebaek200/stockflow/pull/153) · [회전율 #173](https://github.com/heebaek200/stockflow/pull/173) |
| 발주 추천 | 품목별 설정과 소비 마감, 추천 요청 폼과 [추천 결과 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/recommendations/RecommendationResult.jsx)을 구현했습니다. | [설정 #202](https://github.com/heebaek200/stockflow/pull/202) · [결과 #207](https://github.com/heebaek200/stockflow/pull/207) |
| 게시판 | 점주 게시판과 [인수인계 게시판](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/board/service/HandoverBoardService.java)의 글·댓글 API와 화면을 연결했습니다. | [점주 화면 #191](https://github.com/heebaek200/stockflow/pull/191) · [인수인계 #193](https://github.com/heebaek200/stockflow/pull/193) · [화면 #196](https://github.com/heebaek200/stockflow/pull/196) |

## 🤝 코드 리뷰와 통합 검증

- **순차 배포 리뷰**에서 [heebaek200](heebaek200.md)이 구현한 서버 교체 순서, 이전 버전 복구 조건과 DB·Redis 준비 상태 검사를 검토했습니다. 해당 커밋의 [모의 배포 테스트 17건](https://github.com/heebaek200/stockflow/pull/180#pullrequestreview-6344870853)을 별도로 실행해 모두 통과한 것을 확인했습니다.
- **점원 권한 검증**에서 [yunah111111](yunah111111.md)의 이용권 서비스에 연결한 뒤 [PR #124](https://github.com/heebaek200/stockflow/pull/124)에 검증 범위를 명시했습니다. 당시 두 서버에서는 공통 권한 검사 경로를 호출했습니다. 실제 대시보드와 실입고 정정 API의 통합 검증은 각 기능 구현 이후로 남겼습니다.

## 🔬 회고 · 첫 페이지가 빨라져도 남는 비용

전체 목록의 응답 시간이 줄어든 단계에서 제목 검색은 오히려 느려졌습니다. 조회 방식을 바꾸면서 작성 시각이 9시간 밀리는 문제도 발견했습니다. 다음 성능 실험에서는 **검색 조건별 응답 시간과 반환 데이터의 일치 여부**를 함께 비교하고, 단일 클라이언트에서 확인한 개선 폭이 동시 조회에서도 유지되는지 측정할 필요가 있습니다.

### 💬 조회 성능과 데이터 정확성에 관한 질문

- [제목 검색은 어느 단계에서 더 느려졌고 어떤 인덱스가 도움이 됐나요?](../troubleshooting/README.md#case-board-query-plan)
- [DB에 저장된 값은 그대로인데 응답의 작성 시각이 달라진 원인은 무엇인가요?](../troubleshooting/README.md#case-board-utc)
- [발주 품목의 잠금 순서를 바꾸면서 화면의 입력 순서는 어떻게 보존했나요?](../troubleshooting/README.md#case-item-lock-order)
