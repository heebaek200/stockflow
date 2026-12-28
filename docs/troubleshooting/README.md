<a id="case-index"></a>

# 🧰 StockFlow 트러블슈팅과 기술적 의사 결정

**트러블슈팅 42건 · 기술적 의사 결정 29건**　|　[서비스 소개와 개인 기여](../index.md) · [팀 사례 #90](https://github.com/heebaek200/stockflow/issues/90) · [설계 결정 기록](../decision-log.md)

## ⭐ 팀원별 대표 사례

| 개인 기여 | 🛠️ 트러블슈팅 | 🧭 기술적 의사 결정 |
| --- | --- | --- |
| [heebaek200](../contributions/heebaek200.md) | [점포와 점원의 명세가 뒤바뀌다](#case-pagination-contract)<br>목록 API 11개의 규칙을 통일하고 15개 API에 적용할 범위를 정했습니다. | [이용권 개발 중 점원 인증을 어디까지 끝낼까?](#case-dependency-management)<br>인증을 먼저 병합하고 실제 이용권 검증 뒤에 이슈를 닫았습니다. |
| [JinwooLeeDev](../contributions/JinwooLeeDev.md) | [인덱스를 추가하자 오히려 느려진 게시판](#case-board-query-plan)<br>30만 건을 단일 클라이언트로 조회해 첫 페이지 중앙값을 측정했습니다. 쿼리와 인덱스를 차례로 바꿔 964.33 → 365.80 → 46.05ms로 줄였습니다. | [다른 서버의 점원 로그인은 언제 끊을까?](#case-staff-token-version)<br>비밀번호 변경 시 이전 로그인을 무효화하고, 권한 변경 시 해당 업무만 제한했습니다. |
| [a67286268-oss](../contributions/a67286268-oss.md) | [응답이 끊긴 입고와 새 배송 구분](#case-receipt-retry)<br>브라우저에서 같은 요청을 다시 보내도 입고와 재고 변동은 한 건씩 남았습니다. | [판매 12개와 13개 사이에서 바뀌는 경고](#case-quantity-warning)<br>최근 중앙값으로 입력 실수를 경고하고, 실제 저장 시점에는 다른 사람이 먼저 판매한 수량까지 반영해 차감을 판단합니다. |
| [life-random](../contributions/life-random.md) | [동시 조회를 막은 DB 연결 대기](#case-authorization-pool)<br>연결 5개를 유지한 채 인가 시점을 바꿔 동시 조회 20건 중 실패를 18건에서 0건으로 줄였습니다. | [3D 로딩 중 첫 방향키를 누른다면?](#case-store-selection)<br>장면이 뜨기 전에 고른 점포를 카드와 모델이 함께 표시합니다. |
| [yunah111111](../contributions/yunah111111.md) | [다른 점포의 알림만 미열람으로 남은 이유](#case-notification-read-switch)<br>점포가 바뀌며 읽음 요청이 취소됐습니다. 접근 확인과 읽음 처리를 마친 뒤 이동하도록 순서를 고쳤습니다. | [환불 응답이 끊기면 이용권을 언제 되돌릴까?](#case-refund-confirmation)<br>기존 시도를 조회하고 결제사의 전액 취소가 확인될 때만 이용 기간을 조정합니다. |

## 🗂️ 팀원별 사례 목차

<a id="toc-heebaek200"></a>
<details>
<summary><strong>📐 heebaek200 · 설계·팀 운영·배포　17건</strong></summary>

<table>
<tr><th colspan="2" align="left">📐 <a href="#member-heebaek200">heebaek200</a>　·　설계·팀 운영·배포　·　17건</th></tr>
<tr>
<td width="50%" valign="top">
<strong>🛠️ 트러블슈팅</strong>
<ul>
<li><a href="#case-pagination-contract">페이지 상한이 엉뚱한 명세에 들어간 이유</a></li>
<li><a href="#case-recommendation-handoff">후속 작업 네 건이 걸린 추천 이력 인수</a></li>
<li><a href="#case-wiki-onboarding">첫날 위키와 달라진 개발 환경</a></li>
<li><a href="#case-board-moderation">퇴사한 점원이 쓴 글의 관리 권한</a></li>
<li><a href="#case-store-create-uncertain">등록 성공을 확정할 수 없는 201과 408</a></li>
<li><a href="#case-account-identity">토큰 갱신 직후 401과 동일 ID 재사용</a></li>
<li><a href="#case-store-switch">판매 확인 중 다른 탭의 점포 전환</a></li>
<li><a href="#case-seed-ledger">과거 버전으로 되돌아간 재고 검출</a></li>
<li><a href="#case-rds-check">RDS에서만 기동을 막은 CHECK 제약</a></li>
<li><a href="#case-redis-timeout">Redis 장애 시 60초 걸리던 인증 응답</a></li>
<li><a href="#case-alb-recovery">ALB 복귀 실패와 이전 이미지 복원</a></li>
</ul>
</td>
<td width="50%" valign="top">
<strong>🧭 기술적 의사 결정</strong>
<ul>
<li><a href="#case-dependency-management">선행 이슈와 병렬 개발의 종료 조건</a></li>
<li><a href="#case-foundation-delivery">기술 검증과 공통 기반 구현 병행</a></li>
<li><a href="#case-qa-handoff">재고가 맞아도 동시 판매 검증을 보류한 이유</a></li>
<li><a href="#case-feedback-triage">재고 부족 경계값과 QA 피드백 분류</a></li>
<li><a href="#case-store-deletion">빈 점포의 삭제 조건과 이력 보존</a></li>
<li><a href="#case-alb-rollout">ALB 로드 밸런싱과 무중단 순차 배포</a></li>
</ul>
</td>
</tr>
</table>

</details>

<a id="toc-jinwooleedev"></a>
<details>
<summary><strong>📊 JinwooLeeDev · 인증·발주·분석·게시판　13건</strong></summary>

<table>
<tr><th colspan="2" align="left">📊 <a href="#member-jinwooleedev">JinwooLeeDev</a>　·　인증·발주·분석·게시판　·　13건</th></tr>
<tr>
<td width="50%" valign="top">
<strong>🛠️ 트러블슈팅</strong>
<ul>
<li><a href="#case-board-query-plan">인덱스를 추가하자 더 느려진 게시판</a></li>
<li><a href="#case-board-utc">조회 방식 변경 뒤 9시간 밀린 작성 시각</a></li>
<li><a href="#case-handover-access">다른 점포 접근 거절 뒤 사라진 복귀 메뉴</a></li>
<li><a href="#case-item-lock-order">다품목 발주와 실입고의 교착</a></li>
<li><a href="#case-order-batch">발주 20건 조회에 SQL 45회</a></li>
<li><a href="#case-order-unit-snapshot">단위가 없는 과거 발주 수량 복원</a></li>
<li><a href="#case-backdated-turnover">소급 입고와 과거 회전율 재계산</a></li>
<li><a href="#case-settings-refresh">35일로 저장한 추천 설정이 28일로 바뀐 이유</a></li>
</ul>
</td>
<td width="50%" valign="top">
<strong>🧭 기술적 의사 결정</strong>
<ul>
<li><a href="#case-staff-token-version">다른 서버에 남은 점원 로그인 무효화</a></li>
<li><a href="#case-session-renewal">다른 탭의 인증 갱신과 이전 요청의 실패</a></li>
<li><a href="#case-social-identity">같은 이메일을 쓰는 세 계정의 분리</a></li>
<li><a href="#case-recommendation-unit-refresh">추천 산정 중 바뀐 단위와 이력 중복 방지</a></li>
<li><a href="#case-translation-validation">다국어 사전 검증과 번역 실패 후 재개</a></li>
</ul>
</td>
</tr>
</table>

</details>

<a id="toc-a67286268-oss"></a>
<details>
<summary><strong>📦 a67286268-oss · 재고·추천·알림·데이터 검증　14건</strong></summary>

<table>
<tr><th colspan="2" align="left">📦 <a href="#member-a67286268-oss">a67286268-oss</a>　·　재고·추천·알림·데이터 검증　·　14건</th></tr>
<tr>
<td width="50%" valign="top">
<strong>🛠️ 트러블슈팅</strong>
<ul>
<li><a href="#case-receipt-retry">같은 배송의 재전송과 새 입고 구분</a></li>
<li><a href="#case-receipt-cancellation">전량 취소한 입고와 추천 근거</a></li>
<li><a href="#case-midnight-demand">자정에 12개에서 0개로 달라진 발주량</a></li>
<li><a href="#case-calendar-boundary">공휴일 자료 범위를 넘는 유통기한</a></li>
<li><a href="#case-initial-stock-version">초기 재고 입력을 다시 연 과거 응답</a></li>
<li><a href="#case-staff-create">점원 생성 성공 후 목록 갱신 실패</a></li>
</ul>
</td>
<td width="50%" valign="top">
<strong>🧭 기술적 의사 결정</strong>
<ul>
<li><a href="#case-quantity-warning">수량 경고와 재고 부족 거절의 경계</a></li>
<li><a href="#case-negative-stock-scope">음수 판매 제안과 실사로 보정하는 기준</a></li>
<li><a href="#case-ai-explanation">발주량 계산과 AI 설명의 책임 분리</a></li>
<li><a href="#case-recommendation-order-draft">한 품목의 추천을 발주 초안으로 옮기는 조건</a></li>
<li><a href="#case-schema-versions">두 서버 동시 기동과 DB 제약 적용</a></li>
<li><a href="#case-sale-revision-delta">판매 정정 뒤 취소할 때 복원할 수량</a></li>
<li><a href="#case-notification-read-scope">여러 점포 알림의 전체 읽음 범위</a></li>
<li><a href="#case-request-validation-contract">공통 입력 검사와 업무별 오류 응답</a></li>
</ul>
</td>
</tr>
</table>

</details>

<a id="toc-life-random"></a>
<details>
<summary><strong>🏪 life-random · 점포 운영·공통 인가·알림　14건</strong></summary>

<table>
<tr><th colspan="2" align="left">🏪 <a href="#member-life-random">life-random</a>　·　점포 운영·공통 인가·알림　·　14건</th></tr>
<tr>
<td width="50%" valign="top">
<strong>🛠️ 트러블슈팅</strong>
<ul>
<li><a href="#case-authorization-pool">동시 조회 20건 중 18건이 실패한 이유</a></li>
<li><a href="#case-reminder-deadlock">한 점포의 출고가 막은 다음 점포 재알림</a></li>
<li><a href="#case-cross-store-lock">서로 다른 점포의 출고와 빈 인덱스의 교착</a></li>
<li><a href="#case-ci-scheduling">CI에서 삭제한 알림을 되살린 예약 작업</a></li>
<li><a href="#case-store-create">등록 성공 뒤 다시 눌리는 점포 등록 버튼</a></li>
<li><a href="#case-owner-password-recovery">비밀번호 변경 중 인증만 복구하는 이유</a></li>
<li><a href="#case-public-auth-method">로그인 경로에서 잘못된 메서드 구분</a></li>
<li><a href="#case-notification-navigation">닫힌 알림창에서 시작된 점포 이동</a></li>
<li><a href="#case-expired-item-draft">이용권 만료 후 작성 중인 알림 기준 보존</a></li>
</ul>
</td>
<td width="50%" valign="top">
<strong>🧭 기술적 의사 결정</strong>
<ul>
<li><a href="#case-store-selection">3D 로딩 중 첫 방향키와 선택 유지</a></li>
<li><a href="#case-notification-delivery">재고 저장과 외부 메일 접수의 성공 기준</a></li>
<li><a href="#case-onboarding-zero-stock">재고 0개 입력과 첫 설정 완료 판정</a></li>
<li><a href="#case-entitlement-after-lock">잠금 대기 중 환불된 이용권 검사</a></li>
<li><a href="#case-withdrawal-scope">점주 탈퇴와 재가입 제안을 분리한 이유</a></li>
</ul>
</td>
</tr>
</table>

</details>

<a id="toc-yunah111111"></a>
<details>
<summary><strong>💳 yunah111111 · 결제·재고 화면·공통 API　13건</strong></summary>

<table>
<tr><th colspan="2" align="left">💳 <a href="#member-yunah111111">yunah111111</a>　·　결제·재고 화면·공통 API　·　13건</th></tr>
<tr>
<td width="50%" valign="top">
<strong>🛠️ 트러블슈팅</strong>
<ul>
<li><a href="#case-notification-read-switch">다른 점포로 이동할 때 사라진 읽음 요청</a></li>
<li><a href="#case-payment-history">결제 100건 조회에 SQL 532회</a></li>
<li><a href="#case-stocktake-resubmit">재저장할 때 0개로 바뀐 빈 실사 수량</a></li>
<li><a href="#case-sale-response-order">다른 판매 건을 덮은 뒤늦은 정정 응답</a></li>
<li><a href="#case-prepare-key">결제사 전환 뒤 사라진 요청 키</a></li>
<li><a href="#case-session-notice-routing">로그아웃 후 미등록 주소와 로그인 안내</a></li>
<li><a href="#case-board-endpoint">인수인계에서 호출된 전체 게시판 API</a></li>
<li><a href="#case-entitlement-during-edit">업무 도중 만료된 이용권과 작성값 보존</a></li>
</ul>
</td>
<td width="50%" valign="top">
<strong>🧭 기술적 의사 결정</strong>
<ul>
<li><a href="#case-refund-confirmation">환불 확정과 이용권 복구 시점</a></li>
<li><a href="#case-payment-verification">결제창 복귀 후 승인 검증과 이용권 지급</a></li>
<li><a href="#case-receipt-cancel-rejection">취소가 거절된 실입고와 작성한 사유</a></li>
<li><a href="#case-shared-refresh-cancellation">조회 한 건을 취소해도 인증 갱신 유지</a></li>
<li><a href="#case-invalid-api-response">HTTP 200으로 온 잘못된 응답 판별</a></li>
</ul>
</td>
</tr>
</table>

</details>

[📎 게시판 성능 측정 원자료와 재현 절차](#점주-전체-게시판-트러블슈팅)

<a id="member-heebaek200"></a>

## 📐 heebaek200 · 설계·팀 운영·배포

[개인 기여](../contributions/heebaek200.md) · [팀원별 목차](#case-index) · [사례 목록](#toc-heebaek200)

**🛠️ 트러블슈팅 · 11건**

<a id="case-pagination-contract"></a>

### 🛠️ 점포 목록을 고치다가 점원 목록의 명세까지 바뀐 이유

> [**heebaek200**](../contributions/heebaek200.md) 명세 정비·화면 이관 [#108](https://github.com/heebaek200/stockflow/pull/108) [#221](https://github.com/heebaek200/stockflow/pull/221) · [life-random](../contributions/life-random.md) 공통 검증 구현 [#206](https://github.com/heebaek200/stockflow/pull/206) · [a67286268-oss](../contributions/a67286268-oss.md) 게시판 수동 검증 [#255](https://github.com/heebaek200/stockflow/pull/255)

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

이 변경은 요청을 처리할 수 있는 범위와 화면 이동을 맞춥니다. 깊은 페이지의 조회 비용은 [게시판 실행 계획과 측정](#board-result)에서 별도로 다뤘습니다.

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-recommendation-handoff"></a>

### 🛠️ 후속 작업 네 건이 기다리던 화면을 인수하고 놓친 조회 경로 찾기

> [**heebaek200**](../contributions/heebaek200.md) 추천 이력 화면 인수·구현 [#211](https://github.com/heebaek200/stockflow/pull/211) · [a67286268-oss](../contributions/a67286268-oss.md) 삭제 품목 조회 경로 리뷰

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

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-wiki-onboarding"></a>

### 🛠️ 첫날 위키와 공통 기반의 실행 환경이 달라졌습니다

> [**heebaek200**](../contributions/heebaek200.md) 위키 개정·예비 계정 검증 [#156](https://github.com/heebaek200/stockflow/pull/156) · [a67286268-oss](../contributions/a67286268-oss.md) 판매 원장 대조 [#222](https://github.com/heebaek200/stockflow/pull/222)

11월 30일 팀의 최초 개발 안내는 H2를 기준으로 작성했습니다. 12월 3일 공통 기반을 병합할 시점에는 MySQL이 업무 데이터를, Redis가 로그인 상태를, Mailpit이 개발용 인증 메일을 담당했습니다. 팀원이 첫날 안내만 따르면 서버 기동과 가입 완료 사이에 공백이 생겼습니다.

**온보딩 완료 기준을 팀원이 직접 확인할 수 있는 동작으로 바꿨습니다.** 로컬 의존 서비스를 준비하고, 화면에서 API를 호출해 인증 메일을 확인하고, 프로젝트 테스트를 실행하는 순서로 위키를 개정했습니다. 공용 시연 DB 접근은 별도 안내로 분리했습니다.

시연 전에는 팀원과 같은 권한의 예비 계정으로 위키의 접속 절차를 처음부터 따라 했습니다. 검증 계정으로 MySQL Workbench에 접속해 허용 범위를 확인했습니다. 이후 판매 통계 담당자는 화면에 나타난 판매 정정과 취소가 원장에 어떻게 남았는지 직접 대조했습니다. 팀원에게 접속에 필요한 자료를 전달한 뒤 **화면과 원장의 차이를 스스로 확인할 수 있는지**까지 점검한 사례입니다.

[개발 안내 개정 이력](https://github.com/heebaek200/stockflow/wiki/최초-개발-절차/_history) · [위키 온보딩](https://github.com/heebaek200/stockflow/wiki/프로젝트-관리-온보딩) · [예비 계정 검증](../deployment/issue-130-demo-db-access-setup.md#06-자체-접속-테스트-및-기존-환경-영향-검증) · [판매 원장 대조](../qa/analytics.md#월별-집계-db-대조)

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-board-moderation"></a>

### 🛠️ 퇴사한 점원이 남긴 인수인계 글은 누가 관리할까?

> [**heebaek200**](../contributions/heebaek200.md) 관리 권한 설계·구현 [#264](https://github.com/heebaek200/stockflow/pull/264) · [a67286268-oss](../contributions/a67286268-oss.md) 계정 삭제 후 게시판 검증 [#255](https://github.com/heebaek200/stockflow/pull/255)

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

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-store-create-uncertain"></a>

### 🛠️ 점포 등록 응답이 201인데 왜 성공 화면으로 보내지 않을까?

> [**heebaek200**](../contributions/heebaek200.md) 점포 등록 명세 [#229](https://github.com/heebaek200/stockflow/issues/229#issuecomment-8022325878) · 구현과 검증 [#289](https://github.com/heebaek200/stockflow/pull/289)

점주가 가입 직후 점포를 등록했습니다. 저장 중 응답이 끊겼을 때 입력값을 복원해 주면 편리하지만, 저장된 사실을 모른 채 다시 등록하면 같은 점포가 두 개 생길 수 있습니다. [등록 성공 뒤 연속 클릭을 막는 처리](#case-store-create)는 성공 여부를 알 수 있을 때 작동합니다.

화면 테스트 604건이 통과한 뒤 life-random이 [모의 응답 두 가지로 문제를 재현](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8134432704)했습니다. 저는 모든 4xx를 확정 실패로 보고, 반대로 성공 응답에 객체만 있으면 점포가 생성됐다고 가정했습니다.

| 모의 응답 | 기존 화면 | 수정한 판단 |
|---|---|---|
| HTML 본문의 408 | 점포 목록 확인 안내가 사라짐 | 저장 여부 미확정. 입력과 목록 링크 유지 |
| 점포 ID 없는 201 | 잘못된 성공 안내와 첫 설정 이동 | 저장 여부 미확정. 이동하지 않고 목록에서 확인 |
| 계약과 일치하는 등록 거절 | 입력 보존 | 거절 사유를 고쳐 재제출 가능 |
| 유효한 점포 ID를 포함한 정상 등록 | 첫 설정으로 이동 | 양의 64비트 정수 범위와 정밀도를 지켜 전달 |

[등록 화면](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/pages/stores/StoreCreatePage.jsx)에서 응답의 상태·오류 코드와 ID를 확인하도록 바꿨습니다. 미확정일 때 같은 탭으로 돌아와도 입력과 확인 경로를 유지하고 앱에서 요청을 다시 보내지 않습니다. [회귀 검사 16건을 추가](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8135037269)한 뒤 [같은 리뷰어가 두 실패 조건과 화면 620건·서버 24건을 재검증](https://github.com/heebaek200/stockflow/pull/289#issuecomment-8135224898)했습니다.

**남은 경계**도 확인했습니다. 브라우저가 연결을 재사용할 때 408을 자체 재시도할 수 있고, 등록 API에는 중복 방지 키가 없습니다. 유효한 ID를 담은 202나 본문과 HTTP 상태가 모순되는 201은 여전히 성공으로 처리될 수 있습니다.

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-account-identity"></a>

### 🛠️ 갱신 직후 401을 조사하다 새 계정으로 이어지는 이전 로그인을 찾았습니다

> [**heebaek200**](../contributions/heebaek200.md) 계정 격리 검증 설계 [#269](https://github.com/heebaek200/stockflow/issues/269) · 세션 검증과 이관 [#280](https://github.com/heebaek200/stockflow/pull/280)

로컬 QA에서 토큰 갱신은 200이었지만 바로 이어진 계정 조회는 401이었습니다. [앞선 인증 시험](https://github.com/heebaek200/stockflow/pull/267)에서는 토큰이 만료돼도 복구됐습니다. 두 결과의 차이를 좁히기 위해 **토큰의 수명과 계정의 수명을 따로 바꿔 봤습니다.**

격리된 MySQL 8.4와 Redis 7.4에서 점주와 점원으로 로그인한 뒤 Redis 세션을 유지하고 DB의 계정 상태를 바꿨습니다. 새 계정을 만들 때는 이전과 같은 숫자 ID를 받도록 했습니다.

| 조건 | 수정 전 | UUID 대조 후 |
|---|---|---|
| 액세스 토큰만 만료 | 두 역할 모두 조회 401 → 갱신 200 → 원래 계정 조회 200 | 같은 경로로 정상 복구 |
| 계정 삭제 | 점주는 갱신 200 뒤 조회 401, 점원은 갱신부터 401 | 두 역할 모두 이전 세션의 조회·갱신 거절 |
| 같은 숫자 ID로 새 계정 생성 | 두 역할 모두 이전 세션에서 새 계정 조회 가능 | 이전 세션은 401, 새 로그인으로 갱신·조회 성공 |

점주 갱신은 Redis만 확인했고 점원 갱신은 DB의 인증 버전도 읽었습니다. 하지만 새 계정은 같은 초기 버전을 받을 수 있습니다. [수정 전 시험](https://github.com/heebaek200/stockflow/issues/269#issuecomment-8017807038)에서 두 역할의 계정 분리 검사가 모두 실패해 **같은 ID를 다시 사용해도 이전 로그인이 새 계정에 접근할 수 없을 것**을 인수 조건에 추가했습니다. 처음 보고된 401의 계정 유형과 토큰은 남아 있지 않아 당시 원인은 단정할 수 없습니다.

계정 생성 때마다 `account_uuid`를 발급하고 조회와 갱신 모두에서 [로그인 당시의 값과 대조](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/account/security/AccountAuthentication.java)했습니다. [수정 후 재현 시험 8건](https://github.com/heebaek200/stockflow/issues/269#issuecomment-8017979004)이 통과했고, [life-random의 독립 검증](https://github.com/heebaek200/stockflow/pull/280#pullrequestreview-6491637487)에서는 UUID가 없는 세션도 갱신 쿠키를 교체하지 않고 거절했습니다. [기존 DB 이관](../deployment/db-schema-operations.md)에는 전체 인증 서버 교체와 재로그인을 포함했습니다.

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-store-switch"></a>

### 🛠️ 판매 확인창을 띄운 채 다른 탭에서 매장을 바꾸면?

> [**heebaek200**](../contributions/heebaek200.md) 점포 전환 시 요청 제어 [#209](https://github.com/heebaek200/stockflow/pull/209) · 두 탭에서 판매·점포 전환 검증 [#218](https://github.com/heebaek200/stockflow/pull/218)

본점에서 수량을 입력하고 판매 확인창을 연 뒤 다른 탭에서 지점을 선택할 수 있습니다. 점주가 두 점포를 모두 소유하면 두 곳 모두 쓰기 권한이 있습니다. 서버에서 소유권을 검사해도 지금 점주가 어느 점포에 입력하려 했는지는 알 수 없습니다.

**확인창을 열었던 업무 화면이 여전히 유효한지** 요청 직전과 응답 처리 시점에 확인했습니다. 다른 점포로 전환하면 이전 탭을 점포 선택으로 돌려보냅니다. 같은 점포로 돌아와도 이전 화면에서 시작한 요청이 다시 유효해지지 않도록 화면마다 검사 함수를 새로 등록합니다.

브라우저 테스트에서 재고 42개인 품목의 판매 수량을 2개로 입력한 뒤 확인창에서 다른 탭의 점포를 바꿨습니다. 이전 점포에 판매 저장 요청은 한 번도 전송되지 않았습니다. 점포 수동 검증에서는 다른 점포로 전환하면 기존 탭이 점포 선택으로 이동하고, 같은 점포를 다시 선택하면 기존 화면과 로그인이 유지됐습니다.

[공통 화면 #209](https://github.com/heebaek200/stockflow/pull/209) · [다중 탭 수정](https://github.com/heebaek200/stockflow/commit/e089919) · [화면별 유효성 검사](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/auth/requestScope.js) · [브라우저 검증](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/e2e/storeSelection.mjs) · [점포 QA 02a·02b](../qa/store.md)

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-seed-ledger"></a>

### 🛠️ 현재고의 수량과 버전이 함께 되돌아가면 검사를 통과하는 문제

> [**heebaek200**](../contributions/heebaek200.md) 원장 대조 SQL·회귀 검증 [#197](https://github.com/heebaek200/stockflow/pull/197) · 시연 DB의 현재고 125건 대조

시연 데이터를 적재한 뒤 각 품목의 현재고와 재고 변동 원장을 대조했습니다. 현재고에 적힌 버전으로 원장을 검색하면, 현재고의 수량과 버전이 함께 과거 값으로 되돌아간 상황을 놓칩니다. 과거 버전에 실제로 그 수량이 있었기 때문입니다.

예를 들어 2번 변동 후에 8개, 3번 변동 후에 12개가 된 품목을 가정합니다. 현재고가 2번·8개로 되돌아갔을 때 2번 기록과의 비교는 통과합니다. **원장에서 품목별 최대 버전을 먼저 구하고**, 그 행의 버전과 변동 후 수량이 현재고와 모두 일치해야 통과하도록 바꿨습니다. 원장 자체가 없는 경우도 불일치로 집계합니다.

수량과 버전을 함께 되돌린 회귀 사례로 누락 조건을 검증했습니다. 시연 DB에 이 검사를 적용한 결과 현재고 **125건 중 불일치 0건**이었습니다. 과거 값으로 되돌린 것은 테스트 조건이며 실제 시연 DB에서 손상이 발견된 사례는 아닙니다.

[검증 기준 논의 #88](https://github.com/heebaek200/stockflow/issues/88#issuecomment-7754826003) · [회귀 검증 #197](https://github.com/heebaek200/stockflow/pull/197#issuecomment-7763900502) · [대조 SQL](../deployment/issue-88-demo-seed.md#seed-check) · [최초 적재 결과](../deployment/issue-88-demo-seed.md#demo-record)

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-rds-check"></a>

### 🛠️ 로컬과 같은 제약인데 RDS에서만 첫 배포가 멈췄습니다

> [**heebaek200**](../contributions/heebaek200.md) 제약식 비교 로직 보완 [#104](https://github.com/heebaek200/stockflow/pull/104) · 격리 MySQL 테스트·RDS 기동 확인

첫 배포에서 DB 연결까지 성공한 뒤 스키마 검증기가 `Unsupported schema expression`으로 기동을 중단했습니다. 검사를 생략하면 실제 허용값이 다른 경우에도 앱이 시작될 수 있어, 첫 실패 지점인 점주 가입 방식의 CHECK 제약을 기준 SQL과 대조했습니다.

허용하는 업무 코드는 같았지만 RDS의 제약 16개에 문자열의 문자 집합을 나타내는 `_latin1` 접두사가 있었습니다. **동일한 ASCII 업무 코드로 해석할 수 있는 표기**를 검증기가 비교하도록 바꿨습니다. DB에 저장된 제약과 배포 시 검증 절차는 유지했습니다.

표현식 테스트 6건과 격리 MySQL 스키마 테스트 15건에서 같은 값의 두 표기는 통과하고 값이 다르거나 지원 범위를 벗어난 표현은 거절되는지 확인했습니다. 기존 RDS에 연결한 앱이 기동했고 미인증 계정 조회가 예상한 `401`을 반환했습니다.

[첫 배포 #104](https://github.com/heebaek200/stockflow/pull/104) · [기동 실패와 EC2 재검증](../deployment/issue-83-aws-demo-first-deploy.md#rds-check-validation) · [당시 표현식 테스트](https://github.com/heebaek200/stockflow/blob/be10be6b33e6c85bda163deaabcbd7bf16e4d218/src/test/java/com/stockflow/stockflow/_core/config/CommonSchemaExpressionTests.java)

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-redis-timeout"></a>

### 🛠️ 45초를 기다려도 인증 실패 응답을 받지 못한 이유

> [**heebaek200**](../contributions/heebaek200.md) 인증 대기 시간 조정 [#250](https://github.com/heebaek200/stockflow/pull/250) · 격리 Redis 중단·복구 시험

다중 서버의 공유 세션을 검증하다가 격리한 Redis를 정지했습니다. 로그인한 상태로 계정 정보를 요청했더니 측정 도구가 서버 응답을 받기 전에 45초 제한에 걸렸습니다. 이 결과만으로는 서버가 요청을 거절했는지조차 확인할 수 없었습니다.

측정 제한을 90초로 늘려 다시 요청했습니다. 서버 로그에 재연결과 `QueryTimeoutException`이 남았고, 약 60초 뒤에야 `500`이 도착했습니다. 인증을 확인할 수 없을 때 보호 데이터를 내주지 않는 조건을 유지하면서 **Redis 연결 대기를 3초, 명령 대기를 5초**로 설정했습니다.

같은 액세스 토큰으로 다시 측정했습니다. 정지 전에는 118ms에 계정을 조회했고 정지 중에는 **5,031ms에 오류 응답**을 받았습니다. 본문의 `data`는 `null`이었습니다. 같은 Redis를 다시 시작하자 3,257ms에 같은 계정이 조회됐습니다. 이 결과는 로컬 Redis 정지·재기동 시험에서 측정한 값입니다.

[최초 검증 #241](https://github.com/heebaek200/stockflow/pull/241) · [개선 #250](https://github.com/heebaek200/stockflow/pull/250) · [설정](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/resources/application.yaml) · [03c와 재검증 표](../qa/infrastructure.md)

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-alb-recovery"></a>

### 🛠️ 새 이미지가 떴는데 로드 밸런서가 복귀를 거부하면?

> [**heebaek200**](../contributions/heebaek200.md) 순차 배포·복구 검증 [#184](https://github.com/heebaek200/stockflow/pull/184) · AWS 시연 환경에서 상태 검사 실패 유도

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

[장애 재현과 검증 #184](https://github.com/heebaek200/stockflow/pull/184) · [실행 기록](https://github.com/heebaek200/stockflow/actions/runs/49481321279) · [중단·복구 기준](../deployment/issue-86-alb-rolling-deployment.md#alb-recovery) · [시험 시각과 요청 수](../deployment/issue-86-alb-rolling-deployment.md#15-b의-alb-상태-검사-실패와-복구) · [배포 제어 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/deploy/demo/test_rollout.py)

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

**🧭 기술적 의사 결정 · 6건**

<a id="case-dependency-management"></a>

### 🧭 이용권 개발을 기다리는 동안 점원 인증은 어디까지 끝낼 수 있을까?

> [**heebaek200**](../contributions/heebaek200.md) 인수 조건·일정 관리 [#27](https://github.com/heebaek200/stockflow/issues/27) · [JinwooLeeDev](../contributions/JinwooLeeDev.md) 인증 구현·연동 검증 [#122](https://github.com/heebaek200/stockflow/pull/122) · [yunah111111](../contributions/yunah111111.md) 이용권 구현 [#116](https://github.com/heebaek200/stockflow/pull/116)

점원이 로그인하려면 먼저 점주가 계정을 만들어야 합니다. 계정을 만들 때는 점주가 이용권을 보유했는지 확인합니다. 점원 인증과 이용권을 서로 다른 팀원이 맡았기 때문에 **코드를 먼저 작성할 수 있는 시점**과 **기능 전체를 완료했다고 판단할 시점**을 구분해야 했습니다.

#### 🗓️ 일정표에 나오지 않는 의존 관계

팀장으로서 [마일스톤과 선행 관계를 도입](https://github.com/heebaek200/stockflow/discussions/92#discussioncomment-20103118)했습니다. 이슈 138건 중 136건을 [공통 기반](https://github.com/heebaek200/stockflow/milestone/1), [담당 영역 개발](https://github.com/heebaek200/stockflow/milestone/2), [통합 테스트와 피드백](https://github.com/heebaek200/stockflow/milestone/3)으로 나눠 마감일을 정했습니다. 선행 작업이 있는 이슈 67건에는 `Blocked by` 관계 278개를 연결했습니다.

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

인증 담당자는 #110을 병합한 뒤에도 #27에서 남은 검증을 추적했습니다. 이용권 구현이 병합되자 같은 담당자가 두 기능을 연결하고 거절 시나리오까지 확인했습니다. [여러 서버에서 기존 로그인 권한을 회수하는 구현](#case-staff-token-version)은 인증 담당자의 별도 사례입니다.

#### 🗂️ 검증을 기다릴 때와 범위를 분리할 때

점원 등록에는 실제 이용권으로 거절되는지 확인하는 단계까지 필요했습니다. 반면 [점주 계정 관리](https://github.com/heebaek200/stockflow/issues/225)에서는 탈퇴와 재가입을 추가하려면 과거 결제와 점포 소유 기록의 처리 방침부터 정해야 했습니다. 저는 두 경우를 **해당 검증 없이도 지금 약속한 업무를 끝까지 수행할 수 있는지**로 구분했습니다.

[life-random이 제안한 탈퇴 기능](#case-withdrawal-scope)은 별도 이슈에 설계와 실험을 보존했습니다. 닉네임 변경·비밀번호 변경·로그아웃은 기존 세션 차단과 응답 유실까지 확인한 뒤 [먼저 병합했습니다](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925).

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-foundation-delivery"></a>

### 🧭 기술 검증과 공통 기반 구현을 병행할 때 정한 착수 기준

> [**heebaek200**](../contributions/heebaek200.md) 팀 설계 조율·공통 기반 구현 [#20](https://github.com/heebaek200/stockflow/pull/20) · [JinwooLeeDev](../contributions/JinwooLeeDev.md) 세션 검증 [#16](https://github.com/heebaek200/stockflow/pull/16) · [a67286268-oss](../contributions/a67286268-oss.md) DB 제약 [#87](https://github.com/heebaek200/stockflow/pull/87) · [life-random](../contributions/life-random.md) 오류 처리 [#91](https://github.com/heebaek200/stockflow/pull/91)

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
| [인증 갱신 #21](https://github.com/heebaek200/stockflow/issues/21) | 다른 탭에서 갱신된 뒤 도착한 인증 실패가 새 로그인을 종료하지 않는가 | JinwooLeeDev의 [#71](https://github.com/heebaek200/stockflow/pull/71) · [계정 전환과 갱신 분리](#case-session-renewal) |
| [DB 제약 #22](https://github.com/heebaek200/stockflow/issues/22) | 두 인스턴스가 동시에 뜨거나 적용이 중간에 끊겨도 성공 이력을 신뢰할 수 있는가 | a67286268-oss의 [#87](https://github.com/heebaek200/stockflow/pull/87) · [버전 적용과 복구](#case-schema-versions) |
| [공통 오류 #23](https://github.com/heebaek200/stockflow/issues/23) | 지원하지 않는 HTTP 메서드의 요청을 서버 장애와 구별하는가 | life-random의 [#91](https://github.com/heebaek200/stockflow/pull/91) |

세 후속 PR은 같은 날 병합됐습니다. 가입 흐름을 시작점으로 공유하면서도 개별 검증에 남은 실패 조건은 각 이슈와 PR에서 다시 확인할 수 있었습니다.

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-qa-handoff"></a>

### 🧭 재고가 0개로 맞아도 동시 판매 검증을 보류한 이유

> [**heebaek200**](../contributions/heebaek200.md) 최초 검증·추가 시험 설계 [#242](https://github.com/heebaek200/stockflow/issues/242) · [life-random](../contributions/life-random.md) 동시 판매·응답 유실 재현 [#270](https://github.com/heebaek200/stockflow/pull/270)

품목·재고 수동 테스트에서 마지막 한 개가 팔리고 두 번째 판매가 거절됐습니다. 현재고도 0개였습니다. 하지만 첫 거래가 끝난 뒤 두 번째 요청이 들어간 경우에도 같은 결과가 나옵니다. 화면에서 응답 유실을 흉내 낸 테스트 역시 서버가 커밋한 뒤 실제 응답이 끊기는 조건을 증명할 수 없었습니다.

**확인한 결과와 아직 입증하지 못한 조건을 나눠 인계**했습니다. 최초 기록에는 수동 19건과 화면 자동 테스트 17건을 통과로, 두 추가 시나리오는 보류로 남겼습니다. 후속 이슈에서 격리 환경과 확인할 DB 기록을 지정해 life-random에게 검증을 맡겼습니다.

| 인계한 조건 | 후속 검증에서 확인한 결과 |
| --- | --- |
| 마지막 재고 1개에 두 판매 요청이 겹친 경우 | 판매 한 건만 성공하고 현재고가 0개로 유지됐습니다. |
| 실입고 저장 직후 브라우저에 응답이 오지 않는 경우 | 같은 요청을 다시 확인해도 입고 3개가 한 번만 반영됐습니다. |

기존 QA 문서에는 당시의 한계를 보존하고 새 결과를 후속 PR로 연결했습니다. 요청 번호를 구현한 담당자, 최초 테스트에서 보류를 결정한 담당자, 실제 장애 조건을 재현한 담당자의 역할도 각 기록에서 구분할 수 있습니다.

[최초 QA #237](https://github.com/heebaek200/stockflow/pull/237) · [보류한 두 조건](../qa/inventory.md) · [후속 이슈 #242](https://github.com/heebaek200/stockflow/issues/242) · [격리 검증 #270](https://github.com/heebaek200/stockflow/pull/270) · [실입고 재전송 구현](#case-receipt-retry)

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-feedback-triage"></a>

### 🧭 재고가 부족 기준과 정확히 같으면 알림을 보내야 할까?

> [**heebaek200**](../contributions/heebaek200.md) 부족·과잉 경계값 합의 및 명세 보완 [#252](https://github.com/heebaek200/stockflow/pull/252) · 수동 테스트 피드백 [#243](https://github.com/heebaek200/stockflow/issues/243)

팀원들이 수동 테스트 중 부족 기준을 10개로 설정했습니다. 재고가 10개일 때 알림이 오지 않자 기준에 닿으면 알려야 하는지, 그보다 적어야 알려야 하는지 질문이 나왔습니다. 구현이 먼저 답을 정하면 화면과 알림이 서로 다른 기준으로 바뀔 위험이 있었습니다.

현장 경험이 있는 팀원과 사용 상황을 확인하고 **상태 판정과 발송 횟수를 분리**해 결정했습니다. 부족 기준이 10개일 때 10개는 정상, 9개는 부족입니다. 10개로 회복했다가 같은 날 다시 9개가 되면 상태는 다시 부족이지만 같은 품목에 같은 부족 알림을 한 번 더 보내지 않습니다. 과잉도 기준을 초과해야 성립합니다.

기존 구현이 합의한 조건을 만족해 업무 규칙을 보완했습니다. 반면 퇴사자 게시물 관리는 실제로 권한이 빠져 있어 별도 설계와 구현으로 연결했습니다. 이처럼 팀이 받은 제안마다 **업무 규칙만 명확히 하면 되는지, 권한과 동작도 바꿔야 하는지** 구분해 후속 작업을 정했습니다.

[질문 #243](https://github.com/heebaek200/stockflow/issues/243) · [팀 논의 기록](https://github.com/heebaek200/stockflow/discussions/253#discussioncomment-20618822) · [판정 기준 확정](https://github.com/heebaek200/stockflow/issues/243#issuecomment-7940180660) · [명세 보완 #252](https://github.com/heebaek200/stockflow/pull/252) · [권한을 변경한 사례](#case-board-moderation)

팀 내부 테스트에서 나온 [QA 피드백 27건](https://github.com/heebaek200/stockflow/issues?q=is%3Aissue+in%3Atitle+%22QA피드백%22+created%3A2026-12-21..2026-12-23) 중 24건은 기능 개선, 명세 보완 또는 추가 검증으로 마무리했습니다. [life-random이 제안한 나머지 세 건](#qa-deferred-proposals)은 기존 검색으로 해결할 수 있는지, 바꿔야 하는 화면과 데이터가 어디까지인지, 기존 계정에 어떤 영향이 있는지 검토하고 보류했습니다.

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-store-deletion"></a>

### 🧭 품목이 하나도 보이지 않는 점포를 영구 삭제해도 될까?

> [**heebaek200**](../contributions/heebaek200.md) [점포 삭제 범위 합의](https://github.com/heebaek200/stockflow/issues/229#issuecomment-8022325878) · [동시 저장 및 이력 보존 시험](https://github.com/heebaek200/stockflow/pull/289)

실수로 만든 점포는 지울 수 있어야 합니다. 그런데 점포 목록에 품목이 0개로 보이는 상황에는 등록만 한 점포와 모든 품목을 삭제한 점포가 섞여 있습니다. 두 점포에 똑같은 삭제 버튼을 제공하면 과거 기록까지 잃을 수 있습니다.

그래서 **등록 외의 기록이 남았는지**를 [삭제 기준](../business-rules.md#store-deletion)으로 정했습니다. 회수한 점원 배정이나 논리 삭제된 글도 이력입니다. 재고 알림 설정이 기본값에서 달라졌거나 첫 설정의 진행 기록이 있어도 거절합니다.

1. 목록·상세 조회 시점에 삭제할 수 있는 점포만 `deletable=true`를 내려 화면에 삭제 메뉴를 표시합니다.
2. 삭제 요청이 오면 [점포를 잠근 뒤](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/store/service/StoreService.java) 소유권과 삭제 조건을 다시 확인합니다. 화면을 연 뒤 업무 이력이 생겼다면 `409 CONFLICT`로 거절하고 이유를 알려 줍니다.
3. 소유 점주는 이용권이 만료됐어도 조건을 충족한 마지막 점포를 지울 수 있습니다. 계정에 속한 결제와 이용권은 보존합니다.

격리 환경에서 논리 삭제된 품목만 있는 점포와 인수인계 글만 있는 점포를 따로 만들었습니다. 두 점포 모두 목록과 상세에서 삭제 불가로 표시됐고 직접 요청해도 409가 반환됐습니다. 점포와 원래 기록이 남았으며, 마지막 빈 점포 삭제 시험에서는 결제 이력이 유지됐습니다.

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="case-alb-rollout"></a>

### 🧭 ALB 로드 밸런싱으로 로그인 세션을 유지하며 무중단 배포하기

> [**heebaek200**](../contributions/heebaek200.md) 배포 설계·자동화 [#180](https://github.com/heebaek200/stockflow/pull/180) · AWS 시연 환경에서 백엔드 순차 교체 시험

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

[배포 구현 #180](https://github.com/heebaek200/stockflow/pull/180) · [분산 측정](../deployment/issue-86-alb-rolling-deployment.md#09-같은-https-주소의-요청-분산-확인) · [배포 제어](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/deploy/demo/rollout.py) · [연속 측정 도구](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/deploy/demo/monitor_rollout.py) · [정상 배포 실측](../deployment/issue-86-alb-rolling-deployment.md#14-정상-순차-배포) · [실패했을 때의 복구](#case-alb-recovery)

**구버전이 새 인증 규칙을 검사할 수 없는 경우**에는 교체 순서가 달라집니다. [계정 UUID 이관](#case-account-identity)에서는 인증 요청을 중단하고 모든 인증 서버가 같은 규칙을 적용한 뒤 재개합니다. 683건의 연속 요청은 두 버전이 공존할 수 있는 순차 교체 환경에서 시험했습니다.

[↑ heebaek200의 사례](#toc-heebaek200) · [전체 목차](#case-index)

<a id="member-jinwooleedev"></a>

## 📊 JinwooLeeDev · 인증·발주·분석·게시판

[개인 기여](../contributions/JinwooLeeDev.md) · [팀원별 목차](#case-index) · [사례 목록](#toc-jinwooleedev)

**🛠️ 트러블슈팅 · 8건**

<a id="case-board-query-plan"></a>

### 🛠️ 점주 게시판에서 목록 조회는 1ms인데 응답은 왜 650ms를 넘었을까?

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 조회 최적화·30만 건 측정 [#183](https://github.com/heebaek200/stockflow/pull/183) · [heebaek200](../contributions/heebaek200.md) 실행 계획·응답 대조 및 표본 검산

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

[수정 전 실행 계획](evidence/before-plans.csv)의 실제 행 수와 반복 횟수를 대조했습니다. [초기 실험 기록](#board-regression)에는 같은 인덱스를 다시 적용한 결과도 남겼습니다.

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

- [저장된 표본](evidence/samples.csv)에서 `all-p0`와 `api`를 고릅니다. `original`, `after-baseline`, `after-final123` 각각의 6~35번째 값을 정렬해 중앙값과 29번째 값인 p95를 비교합니다.
- [재현 절차와 교차 리뷰 기록](#board-reproduce)에서 별도 환경으로 확인한 실행 계획, 응답 8개 조건의 글 순서·전체 건수·작성일시와 제출 표본을 검산한 범위를 구분했습니다. 이 수치로 동시 접속 환경의 처리량까지 추정할 수는 없습니다.

[이슈 #175](https://github.com/heebaek200/stockflow/issues/175) · [PR #183](https://github.com/heebaek200/stockflow/pull/183) · [독립 검증 댓글](https://github.com/heebaek200/stockflow/pull/183#issuecomment-7727934255) · [12월 15일 일일 리포트](https://github.com/heebaek200/stockflow/discussions/188#discussioncomment-20415563)

이후 yunah111111은 배정이 회수된 점원이 인수인계 상세 주소를 새로고침했을 때 [확인 중과 접근 거절이 겹치는 안내](https://github.com/heebaek200/stockflow/pull/291)를 수정했습니다. 접근 거절 시 점포명·글·댓글이 가려지는지 확인했습니다. [다시 확인을 연달아 누를 때의 중복 조회](https://github.com/heebaek200/stockflow/pull/291#issuecomment-8135114292)는 별도로 남은 문제입니다.

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="case-board-utc"></a>

### 🛠️ 조회 성능을 개선하다가 작성 시각이 다음 날로 바뀌었습니다

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 시각 변환 수정 [#183](https://github.com/heebaek200/stockflow/pull/183) · 격리 DB에서 시간대별 응답 검증

[#175](https://github.com/heebaek200/stockflow/issues/175) · [#90](https://github.com/heebaek200/stockflow/issues/90) · [재현 및 검토](#board-reproduce)

#### 🔎 응답 본문 대조

게시글 목록에 필요한 열만 조회하도록 바꾼 뒤 기존 응답과 대조했습니다. 전체 목록, 작성자 두 명의 목록, 제목 검색에서 각각 두 페이지씩 모두 HTTP 200을 받았습니다. 순서와 건수도 같았지만 **게시글 160건의 작성 시각이 9시간씩 밀렸습니다.** 같은 데이터를 비교할 수 없어 이 단계의 성능 측정을 중단했습니다.

| 글 300000 | UTC 응답 |
|---|---|
| [기존 엔티티](evidence/utc.json) | 2026-12-01T16:39:59Z |
| [전환 직후](evidence/utc.json) | 2026-12-02T01:39:59Z |
| [수정 후](evidence/utc.json) | 2026-12-01T16:39:59Z |

#### 🛠️ 시각 변환이 달라진 구간

MySQL의 `DATETIME(6)`에 UTC로 저장했고 DB 세션과 Hibernate JDBC의 시간대도 UTC였습니다. JDBC 시간 직접 매핑을 켠 상태에서 JVM은 `Asia/Seoul`을 사용했습니다. 격리 DB에서 16:39:59.123456을 직접 조회한 결과와 엔티티의 `LocalDateTime`은 일치했지만, 네이티브 조회 결과는 접근 메서드를 호출하기 전부터 다음 날 01:39:59.123456이었습니다. 서비스가 여기에 UTC 오프셋을 붙여 차이가 그대로 노출됐습니다. JVM 시간대 차이와 일치하지만 드라이버의 내부 변환 경로 전체까지 확인한 것은 아닙니다.

[수정 전 SELECT](evidence/utc.json)와 [수정 후 SELECT](evidence/queries.json)를 비교해 변환 지점을 좁혔습니다. [PostRow](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/board/repository/OwnerPostRepository.java)는 SELECT에서 작성일시만 문자로 받아 `LocalDateTime`으로 파싱합니다. 정렬에는 원래 DATETIME 열을 사용했습니다. 이 방식으로 저장값과 전역 설정을 유지하면서 시간대별 보정값을 코드에 넣지 않아도 됐습니다.

#### 🧪 시간대별 재검증

[통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/OwnerBoardApiIntegrationTest.java)의 `listProjectionMatchesEntityUtcTimestamp`로 마이크로초까지 비교했습니다. 수정 전 서울 시간대에서 실패했던 검사가 수정 후 UTC와 Asia/Seoul 모두에서 통과했습니다. 실제 API 8개 조건의 전체 `data` 객체가 기존 응답과 일치한 뒤 성능 측정을 재개했습니다.

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="case-handover-access"></a>

### 🛠️ 다른 점포의 인수인계 주소를 열면 자기 점포로 돌아갈 메뉴까지 사라진 문제

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 점포별 화면 접근·복귀 처리 [#196](https://github.com/heebaek200/stockflow/pull/196) · 점원 배정 상태별 화면 검증

점원이 배정받지 않은 점포의 인수인계 주소를 열면 접근을 거절했습니다. 이때 점포 메뉴까지 모두 지우면 정상적으로 일할 수 있는 자기 매장으로 돌아갈 길도 사라집니다. 반대로 이전 메뉴를 그대로 두면 배정이 회수된 뒤에도 점포명과 업무 링크가 남을 수 있습니다.

접근이 거절되면 먼저 기존 점포명과 글·댓글을 지우고 현재 계정의 배정과 이용권을 다시 확인했습니다. **다른 점포 주소를 잘못 연 경우에만 확인된 자기 점포의 복귀 메뉴**를 제공하고, 대시보드 링크는 별도 권한에 따라 표시했습니다.

화면 테스트에서 21번 점포의 점원이 22번 점포의 목록·작성·상세·수정 주소를 열어도 22번 점포 API 호출은 없었습니다. 21번 점포의 업무·인수인계 링크는 유지됐고, 배정 회수나 이용권 비활성 상태에서는 이 링크도 사라졌습니다.

[인수인계 화면 #178](https://github.com/heebaek200/stockflow/issues/178) · [구현 PR #196](https://github.com/heebaek200/stockflow/pull/196) · [점포 접근 확인](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/board/HandoverRouteFrame.jsx) · [권한별 복귀 경로 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/handoverBoard.test.js)

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="case-item-lock-order"></a>

### 🛠️ 발주와 실입고가 같은 두 품목을 처리하면 한쪽이 실패했습니다

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 발주 잠금 순서 수정 [#149](https://github.com/heebaek200/stockflow/pull/149) · 격리 MySQL에서 동시 발주·실입고 재현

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

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="case-order-batch"></a>

### 🛠️ 발주 20건을 보여 주는 데 SQL이 45회 실행됐습니다

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 발주 목록 일괄 조회 [#149](https://github.com/heebaek200/stockflow/pull/149) · 인증을 제외한 서비스 SQL 측정

발주 이력은 한 행에 거래처와 여러 품목을 표시합니다. 목록을 20건으로 제한해도 화면에 필요한 거래처와 상세 품목을 하나씩 읽어 오면 SQL 실행 횟수는 계속 늘어납니다. 반대로 상세 행을 기준으로 페이지를 나누면 품목이 많은 발주 하나가 두 페이지에 걸칠 수 있습니다.

**한 페이지에 들어갈 발주를 먼저 정했습니다.** 발주 조회에 거래처를 포함하고, 그 페이지의 발주 ID만 모아 상세 행과 품목을 일괄 조회했습니다. 발주 ID별로 상세를 묶어 원래 발주 순서에 맞춰 응답을 만들고 비어 있는 페이지에서는 상세 조회를 생략합니다.

거래처 20곳에 각각 두 품목을 발주한 조건에서 날짜와 품목 필터, 페이지 크기를 맞춰 비교했습니다. 서비스의 SQL 실행 횟수가 **45회에서 4회**로 줄었습니다. 점포 소유 범위 확인은 포함했고 JWT와 Redis를 이용한 인증 처리는 제외했습니다.

[발주 구현 #149](https://github.com/heebaek200/stockflow/pull/149#issuecomment-7574238564) · [조회 및 조립 코드](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/ordering/service/PurchaseService.java#L154-L172) · [12월 10일 리포트](https://github.com/heebaek200/stockflow/discussions/154#discussioncomment-20284069)

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="case-order-unit-snapshot"></a>

### 🛠️ 발주 수정 중 품목을 다시 고르자 원래 수량이 사라진 문제

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 과거 발주 수량 복원 [#163](https://github.com/heebaek200/stockflow/pull/163) · 수정 화면과 전송한 수량 대조

과거 발주에 수량은 7로 기록됐지만 당시 단위가 없는 품목이 있었습니다. 현재 단위가 mL여도 과거에 7mL를 주문했다고 단정할 수 없습니다. 그래서 수량 입력을 잠갔지만, 행을 지웠다가 추가하거나 다른 품목에 99를 입력한 뒤 원래 품목으로 돌아오면 잘못된 값이 잠겨 사용자가 직접 고칠 수도 없었습니다.

발주를 열 때 저장된 품목별 단위를 우선하고 단위가 없으면 ‘단위 확인 불가’로 표시했습니다. 품목을 다시 선택할 때는 **행의 위치와 관계없이 원본 발주에서 품목 ID로 수량을 찾아 복원**합니다. 저장 직전에도 원본과 수량이 같은지 검사합니다.

화면 테스트에서 행을 제거한 뒤 다른 위치에 다시 추가한 경우와 수량 99를 입력한 다른 품목에서 돌아온 경우 모두 입력란에 7이 복원됐습니다. 실제 수정 요청에 담긴 해당 품목의 수량도 7이었습니다.

[거래처·발주 화면 #49](https://github.com/heebaek200/stockflow/issues/49) · [구현 PR #163](https://github.com/heebaek200/stockflow/pull/163) · [발주 수정 폼](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/purchase/PurchaseForms.jsx) · [재선택 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/purchaseFlows.test.js)

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="case-backdated-turnover"></a>

### 🛠️ 어제 받은 입고를 오늘 기록하면 회전율이 왜 틀릴까?

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 일별 재고 복원·회전율 계산 [#160](https://github.com/heebaek200/stockflow/pull/160) · 소급 입력 전후 마감 재고 검증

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

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="case-settings-refresh"></a>

### 🛠️ 회전율 품목을 다시 읽자 추천 설정 35일이 기본값으로 돌아간 문제

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 추천 설정 화면 구현 [#202](https://github.com/heebaek200/stockflow/pull/202) · 응답 순서를 바꾼 저장 회귀 테스트

추천 설정과 회전율 설정은 같은 점포의 품목 목록을 공유합니다. 한쪽에서 삭제된 품목을 조회해 목록을 새로 읽으면 다른 쪽에서 열어 둔 편집기까지 초기화됐습니다. 소비량 참조 기간을 35일로 저장하는 도중이었다면 다음에 확보 기간만 바꿔도 참조 기간에 기본값 28일이 전송될 수 있었습니다.

**최초 조회와 이미 열린 목록의 갱신**을 구분했습니다. 갱신 중에는 기존 목록과 편집기를 유지하고, 새 목록에서 사라진 품목의 선택만 정리합니다. 두 편집기가 같은 품목의 삭제를 동시에 감지해도 목록은 한 번만 다시 읽습니다.

화면 테스트에서는 추천 설정 저장 응답을 늦춘 뒤 회전율 쪽에서 목록 갱신을 일으켰습니다. 저장이 끝나고 확보 기간만 9일로 바꿔 다시 저장하자 요청에 참조 기간 35일과 확보 기간 9일이 함께 남았습니다.

[추천 설정 #51](https://github.com/heebaek200/stockflow/issues/51) · [PR #202 리뷰 보완](https://github.com/heebaek200/stockflow/pull/202#issuecomment-7793555998) · [공유 목록 조회](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/useStoreSettingsItems.js) · [편집 상태 회귀 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/recommendationReview.test.js)

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

**🧭 기술적 의사 결정 · 5건**

<a id="case-staff-token-version"></a>

### 🧭 비밀번호가 바뀌면 다른 서버의 점원 로그인도 언제 끊어야 할까?

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 점원 인증·권한 구현 [#110](https://github.com/heebaek200/stockflow/pull/110) [#117](https://github.com/heebaek200/stockflow/pull/117) · 두 HTTP 서버 통합 테스트 [#124](https://github.com/heebaek200/stockflow/pull/124) · [life-random](../contributions/life-random.md) 실입고 권한 재검증 [#267](https://github.com/heebaek200/stockflow/pull/267)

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

이후 heebaek200은 [같은 숫자 ID로 만들어진 새 계정](#case-account-identity)을 구별하는 UUID를 추가했습니다. 비밀번호 변경으로 인증 버전이 올라가는 경우와 계정 자체가 바뀌는 경우를 따로 검사합니다.

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="case-session-renewal"></a>

### 🧭 다른 탭에서 로그인한 뒤 예전 요청의 401이 도착하면 어떻게 할까?

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 인증 갱신 처리 [#71](https://github.com/heebaek200/stockflow/pull/71) · 브라우저 두 탭 실험·메시지 유실 테스트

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

[점주 비밀번호 변경](#case-owner-password-recovery)에서는 life-random이 인증 갱신과 업무 재전송의 경계를 더 좁혔습니다. 인증이 복구되더라도 비밀번호 변경 요청은 자동으로 다시 보내지 않습니다.

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="case-social-identity"></a>

### 🧭 같은 이메일로 가입한 세 점주의 매장과 이용권 분리

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 소셜 계정 식별 구현 [#99](https://github.com/heebaek200/stockflow/pull/99) · [life-random](../contributions/life-random.md) 계정 분리 수동 검증 [#219](https://github.com/heebaek200/stockflow/pull/219)

점주가 직접 가입한 뒤 같은 이메일로 Google이나 네이버에 로그인할 수 있습니다. 이메일만으로 기존 점주를 찾으면 어떤 가입 경로를 선택해도 같은 매장과 이용권이 열립니다. 소셜 계정의 이메일이 바뀌는 경우에는 기존 매장을 찾지 못할 수도 있습니다.

소셜 로그인에서는 **제공자와 해당 제공자가 발급한 사용자 식별자**를 함께 조회합니다. 이미 연결된 계정이면 기존 점주로 로그인하고, 처음 가입할 때 확인된 이메일이 없으면 별도 이메일 인증을 거칩니다.

통합 테스트에서 같은 주소로 가입한 세 점주의 ID가 모두 달랐습니다. 직접 가입은 미구매, Google은 활성, 네이버는 만료 상태로 두고 각 계정이 자기 점포 한 곳과 자기 이용권 상태만 조회하는지 확인했습니다. 실제 소셜 로그인 수동 테스트에서는 직접 가입과 소셜 계정의 분리까지 확인했습니다.

**로그인 화면의 후속 개선.** [a67286268-oss의 #268](https://github.com/heebaek200/stockflow/pull/268)에서는 마지막으로 로그인에 성공한 계정 유형만 다음 화면에 반영했습니다. 점원 로그아웃 후 소셜 인증을 취소하면 즉시 점주 탭에서 다시 시도할 수 있고, 다음 방문 때는 점원 탭이 열립니다. 소셜 계정 확인까지 성공한 경우에만 저장값이 점주로 바뀌는지 모의 API로 확인했습니다.

[소셜 인증 #25](https://github.com/heebaek200/stockflow/issues/25) · [구현 PR #99](https://github.com/heebaek200/stockflow/pull/99) · [계정 연결](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/account/service/SocialAccounts.java) · [통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/account/security/social/SocialLoginIntegrationTest.java) · [수동 검증 02c](../qa/account.md)

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="case-recommendation-unit-refresh"></a>

### 🧭 추천 결과와 품목 목록의 단위가 다를 때 다시 요청할 데이터

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 추천 결과 화면 구현 [#207](https://github.com/heebaek200/stockflow/pull/207) · 품목 상세 응답 지연 시험

점주가 추천 품목을 고른 뒤 다른 화면에서 기준 단위가 바뀌면 선택 목록에 남은 단위와 서버가 계산한 단위가 다를 수 있습니다. 이때 추천 요청 전체를 다시 보내면 이미 성공한 산정이 이력에 한 건 더 남습니다.

**추천 결과에는 산정 당시의 단위와 설정을 표시**하고, 바뀐 품목의 상세 정보만 별도로 조회해 목록을 갱신했습니다. 상세 조회가 실패해도 추천량과 계산 근거는 화면에 남깁니다. 조회를 기다리는 동안에는 추가 제출을 막고, 다른 점포로 이동하면 이전 점포의 응답을 폐기합니다.

테스트에서는 1월 3일 입고 기준으로 108g을 추천한 직후 품목 상세 응답을 지연시켰습니다. 다시 제출해도 추천 요청은 한 건이었고 조회가 끝나면 선택 목록에 g이 표시됐습니다. 입고일과 기존 결과 화면도 그대로 유지됐습니다.

[추천 결과 #54](https://github.com/heebaek200/stockflow/issues/54) · [PR #207 리뷰 보완](https://github.com/heebaek200/stockflow/pull/207#issuecomment-7797570615) · [추천 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/recommendations/RecommendationsPage.jsx) · [요청 횟수와 결과 보존 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/recommendations.test.js)

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="case-translation-validation"></a>

### 🧭 번역에 평균 2.5초가 걸린다면 게시글을 언제 보여 줄까?

> [**JinwooLeeDev**](../contributions/JinwooLeeDev.md) 다국어 사전 기술 검증 [#141](https://github.com/heebaek200/stockflow/issues/141) · [실제 Gemini 호출 기록](https://github.com/heebaek200/stockflow/issues/141#issuecomment-8135039391)

게시글 제목 20개를 읽으려는데 번역 요청 하나가 실패하면 이미 번역한 제목까지 다시 보내야 할까요? 발주 추천 설명과 번역이 같은 공급자의 호출 한도를 쓰는 상황을 가정하고, 먼저 [합성 데이터로 동시성·권한·장애 처리를 검증](https://github.com/heebaek200/stockflow/issues/141#issuecomment-7938496326)했습니다. 이어 별도 무료 프로젝트에서 Spring AI와 Gemini를 연결했습니다.

| 시험 | 관측 결과 | 설계에 반영한 판단 |
|---|---|---|
| 영어·일본어·중국어 간체 각 7개 시나리오 | 성공 응답 평균 2,497ms | 원문을 먼저 보여 주고 번역은 비동기로 요청 |
| 첫 응답의 JSON 필드 불일치 | JSON Schema와 strict 설정 적용 뒤 정상 응답 | 배치 결과의 원문 ID, 누락·중복도 검사 |
| 일본어 목록 요청 중 HTTP 오류 | 기존 성공 결과를 유지하고 재개해 최종 성공 | 성공 결과를 재사용하고 재시도도 호출 예산에 포함 |

총 **23회 호출 중 21회 성공, 2회 실패**였고, 재개 후 21개 시나리오를 모두 마쳤습니다. 일본어 목록 오류의 HTTP 상태와 근본 원인은 당시 자료만으로 특정할 수 없었습니다. 실패 유형과 상태 코드를 남겨야 한다는 점도 [설계 검토](https://github.com/heebaek200/stockflow/issues/141#issuecomment-8135167707)에 포함했습니다.

팀장은 두 서버의 번역 호출을 합쳐 분당 10회·하루 400회를 초기 상한으로 정하고 발주 추천에 필요한 여유를 남겼습니다. 이 수치는 **사전 설계 기준**입니다. 검증은 합성 데이터로 진행했고 실제 계정·업무 DB·화면을 연결한 서비스 운영 결과는 포함하지 않았습니다.

[↑ JinwooLeeDev의 사례](#toc-jinwooleedev) · [전체 목차](#case-index)

<a id="member-a67286268-oss"></a>

## 📦 a67286268-oss · 재고·추천·알림·데이터 검증

[개인 기여](../contributions/a67286268-oss.md) · [팀원별 목차](#case-index) · [사례 목록](#toc-a67286268-oss)

**🛠️ 트러블슈팅 · 6건**

<a id="case-receipt-retry"></a>

### 🛠️ 응답이 끊긴 입고와 수량이 같은 새 배송을 구분하는 법

> [**a67286268-oss**](../contributions/a67286268-oss.md) 실입고·차감 중복 방지 [#161](https://github.com/heebaek200/stockflow/pull/161) [#277](https://github.com/heebaek200/stockflow/pull/277) · [heebaek200](../contributions/heebaek200.md) 추가 검증 설계 [#242](https://github.com/heebaek200/stockflow/issues/242) · [life-random](../contributions/life-random.md) 브라우저 응답 유실 재현 [#270](https://github.com/heebaek200/stockflow/pull/270)

원두 두 봉지를 저장하고 나서 연결이 끊어졌습니다. 화면에는 결과가 없지만 서버는 입고를 마쳤을 수 있습니다. 이때 버튼을 다시 누르는 것과, 다음 배송에서 원두 두 봉지를 또 받는 것은 장부에 서로 다르게 반영돼야 합니다.

#### 🔎 화면에서 같은 입고를 찾을 수 없었던 이유

[첫 리뷰](https://github.com/heebaek200/stockflow/pull/161#issuecomment-7613688230)에서 저장을 마친 뒤 응답만 유실되면 사용자가 같은 입고를 다시 등록할 수 있는 경로를 확인했습니다. 입력을 보관하고 이력에서 내용을 대조해도 문제가 남았습니다. [두 번째 검토](https://github.com/heebaek200/stockflow/pull/161#issuecomment-7615329735)에서 같은 시각·품목·수량을 가진 **별도 배송**과 **이미 처리한 요청**을 내용만으로 구분할 수 없었습니다.

또한 [새로고침 직후의 재확인](https://github.com/heebaek200/stockflow/pull/161#issuecomment-7686079015)에서는 품목 목록보다 버튼이 먼저 나타났습니다. 이때 서버가 요청을 거절하면 값을 되돌려 줄 입력 폼이 없어 보관한 시각과 수량까지 사라졌습니다.

#### 🔑 저장 결과를 모르는 동안 지키는 규칙

1. [실입고 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/receipts/ReceiptsPage.jsx)은 새 배송에 요청 번호를 발급합니다. 결과를 알 수 없으면 입력과 번호를 유지하고 일반 저장을 잠급니다. 폼이 준비된 뒤 **같은 요청 다시 확인**에서 최초 번호와 본문을 보냅니다.
2. [저장 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/inventory/service/StockReceiptService.java)는 권한을 확인한 다음 점포·역할·계정·요청 번호로 처리 기록을 찾습니다. [요청 선점](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/inventory/repository/StockReceiptAttemptRepository.java), 입고, 재고 변동, 최초 응답 저장은 같은 트랜잭션에서 끝냅니다.
3. 같은 번호와 내용이면 최초 응답을 반환하고, 본문이 바뀌었다면 `409`로 거절합니다. 저장 거절이 확인되면 기존 입력을 고쳐 새 번호로 제출할 수 있습니다. 번호가 없는 기존 API 호출에는 이 중복 방지가 적용되지 않습니다.

#### 🧪 같은 요청 한 번과 새 배송 두 번

[MySQL 통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java)의 두 시나리오는 각각 재고 0에서 시작합니다.

| 순서 | 요청 | 결과 |
| --- | --- | --- |
| 동시 재시도 | 번호 A로 2개를 쓰고 첫 커밋 전에 같은 요청을 보냅니다. | 뒤 요청이 기다렸다가 같은 ID를 받습니다. 입고·변동 각 1건, 재고 2개입니다. |
| 별도 배송 | 번호 A와 B로 같은 품목 2개를 각각 등록합니다. | 서로 다른 입고 ID 두 개가 생기고 재고는 4개입니다. |
| 첫 배송 재확인 | 두 배송이 끝난 뒤 다시 A로 2개를 보냅니다. | 응답에는 A 당시 수량 2개가 담기고 실제 현재고는 4개로 유지됩니다. |
| 번호 오용 | A를 재사용해 3개로 바꿔 보냅니다. | `409`입니다. 두 입고와 현재고 4개가 유지됩니다. |

[화면 회귀 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/receiptCreateScreen.test.js)에서는 재확인이 다시 실패한 경우와 서버가 품목 오류로 저장을 거절한 경우를 구분했습니다. 거절된 행을 고칠 때 다른 행의 값도 남아 있어야 합니다.

#### 🌐 실제 브라우저에서 응답만 끊어 본 결과

제가 구현한 [실입고 처리 #161](https://github.com/heebaek200/stockflow/pull/161)를 life-random이 [후속 검증 #270](https://github.com/heebaek200/stockflow/pull/270)에서 시험했습니다. 격리된 MySQL·Redis와 Spring 서버, Edge를 연결하고 프록시가 첫 `201`을 받은 시점에 본문 전송을 끊었습니다. 화면에서 같은 요청을 다시 확인하자 최초 입고 ID를 받았고 상세 조회도 성공했습니다.

[07c 검증 기록](https://github.com/heebaek200/stockflow/blob/40dd7ba0701238f9d87b48824595765805baaa22/docs/qa/stockflow-242-qa.md)에서 응답이 끊긴 직후와 재확인 후 모두 **입고 1건, 상세 1건, 재고 변동 1건, 현재고 3개**였습니다. [격리 환경과 재현 스크립트](https://github.com/heebaek200/stockflow/blob/40dd7ba0701238f9d87b48824595765805baaa22/scripts/inventory-qa/README.md)에는 서버의 저장과 브라우저의 응답 수신을 분리한 방법이 남아 있습니다.

#### 🧾 판매와 출고에도 같은 원칙을 적용했습니다

[후속 구현 #277](https://github.com/heebaek200/stockflow/pull/277)에서는 실입고의 요청 키 처리를 판매·소비·폐기·분실 출고로 넓혔습니다. 판매와 출고는 키를 따로 관리합니다. 소비와 폐기는 같은 출고 API를 쓰므로, 소비로 저장한 키를 폐기 요청에 쓰면 `409`로 거절합니다.

- [**서버 통합 테스트**](https://github.com/heebaek200/stockflow/blob/3b42c3e9bb81713d28aee1c9569f6124eb279437/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java)에서 재고 100개 중 10개를 차감하는 요청 두 건을 같은 키로 동시에 보냈습니다. 두 응답의 변동 ID는 같았고 거래 1건과 현재고 90개가 남았습니다.
- [**화면 모의 API 테스트**](https://github.com/heebaek200/stockflow/blob/3b42c3e9bb81713d28aee1c9569f6124eb279437/frontend/test/inventoryAdjustmentScreen.test.js)에서는 응답이 끊긴 뒤 새로 읽은 재고에 이미 차감이 반영된 경우를 다뤘습니다. 다시 뺀 예상 수량과 부족 경고를 숨기고, 최초 요청으로 결과를 확인할 때까지 입력을 보존했습니다.

[저장 전 수량 비교](https://github.com/heebaek200/stockflow/pull/281)를 추가한 뒤에도 실입고 응답을 끊고 같은 키로 다시 확인했습니다. 입고·상세·재고 변동은 각각 한 건만 남았습니다. 사용자 확인을 위한 비교 요청과 중복을 방지하는 저장 요청은 별개입니다.

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-receipt-cancellation"></a>

### 🛠️ 전량 취소한 입고가 추천의 근거로 남았던 이유

> [**a67286268-oss**](../contributions/a67286268-oss.md) 유효 입고 집계 수정 [#210](https://github.com/heebaek200/stockflow/pull/210) · [yunah111111](../contributions/yunah111111.md) 추천 경계값 수동 검증 [#262](https://github.com/heebaek200/stockflow/pull/262)

점주가 잘못 등록한 입고를 전량 취소했습니다. 재고는 원래 수량으로 돌아갔지만 추천은 계속 이 매장에 실입고 이력이 충분하다고 판단했습니다. 추천이 어떤 자료를 신뢰할지는 **원본 입고 중 지금도 유효한 건수**에 달려 있었습니다.

#### 🔎 원본 10건이 유효한 입고 9건이 되는 순간

[발주량 산정 규칙](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/business-rules.md#카페-발주량-산정)에서는 관측일이 7일 이상이고 같은 품목의 실입고가 10회 이상이어야 해당 매장의 소비 이력을 씁니다. 두 조건 중 하나라도 부족하면 비교 가능한 상권 자료를 찾습니다.

처음에는 원본 입고가 몇 건 남아 있는지만 셌습니다. 취소해도 원본이 보존되므로 관측일 7일에 입고 10건 중 하나를 취소한 매장은 기준을 계속 충족했습니다. [집계 기준 논의](https://github.com/heebaek200/stockflow/issues/182#issuecomment-7727535785)에서 수량만 정정한 입고는 실제 배송을 받은 사실이 남는다는 점도 확인했습니다.

#### 🧮 정정과 취소를 나눠 집계한 방법

[실입고 집계 쿼리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/inventory/repository/StockReceiptLineRepository.java)는 먼저 점포와 품목을 고정합니다. 원본 입고 변동을 참조하는 전체 취소 기록이 있으면 그 행을 제외하고, 남은 입고 ID는 한 번씩만 셉니다. 수량을 정정한 기록은 횟수를 늘리지도 줄이지도 않습니다.

[추천 입력 조회](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationInputs.java)에서 읽은 횟수를 [추천 출처 선택](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationForecastSelector.java)과 응답, 새 추천 기록에 함께 사용했습니다. 지난주에 점주가 받은 추천은 당시 판단에 사용한 자료가 보여야 하므로 이전 기록에는 수정한 집계 값을 덮어쓰지 않았습니다.

#### 🧪 기준을 넘나드는 입력으로 재검증

[수정 PR #210](https://github.com/heebaek200/stockflow/pull/210)과 [유효 입고 통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/recommendation/service/EffectiveReceiptIntegrationTest.java)에서는 관측일을 7일로 유지했습니다.

| 수행한 작업 | 유효 입고 | 다음 추천의 근거 |
| --- | ---: | --- |
| 입고 10건 준비 후 한 건의 수량만 정정 | 10회 | 매장 이력 |
| 한 건을 전량 취소, 비교 가능한 상권 자료 있음 | 9회 | 상권 참고량 `AREA_REFERENCE` |
| 비교 가능한 상권 자료도 없는 품목에서 같은 취소 | 9회 | 산출 불가 `NONE`, 새 추천 이력 없음 |
| 한 건을 다시 입고 | 10회 | 다시 매장 이력 사용, 기존 추천 기록 유지 |

yunah111111도 [발주 추천 수동 테스트](https://github.com/heebaek200/stockflow/pull/262)에서 [관측일과 실입고 횟수](../qa/recommendation.md)를 따로 바꿔 9회와 10회 경계에서 결과가 달라지는지 확인했습니다.

#### ⏱️ 재고를 읽은 직후 취소가 들어오면

재고 5개에서 10개씩 10번 입고했습니다. [추천 실행](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationExecutionService.java)이 현재고 105개를 읽은 뒤 입고 횟수를 조회하기 전에, 다른 트랜잭션에서 한 건의 전체 취소를 완료시켰습니다.

진행 중이던 추천에는 **105개와 10회**, 다음 추천에는 **95개와 9회**가 기록됐습니다. 재고와 횟수가 서로 다른 시점의 값으로 섞이면 추천의 출처까지 바뀌므로, 응답과 저장한 산정 근거를 함께 대조했습니다.

#### 🔍 입고 한 번이 부족할까, 관측 하루가 부족할까?

[수동 검증에서 나온 질문](https://github.com/heebaek200/stockflow/issues/265)을 바탕으로 서버가 판정에 쓴 실제 값을 `explanation`에 넣었습니다. 비교할 상권 자료가 없는 두 조건을 [화면과 DB에서 대조](https://github.com/heebaek200/stockflow/pull/293)했습니다.

| 유효 입고 | 참조 기간 안의 소비 관측일 | 산출할 수 없는 이유 |
|---:|---:|---|
| 9회 | 7일 | 입고 10회 기준에 한 번 부족 |
| 10회 | 6일 | 관측 7일 기준에 하루 부족 |

두 경우 모두 참조 기간과 해당 값을 보여 주고 추천 이력은 저장하지 않았습니다. 상권 자료로 계산할 수 있는 경우와 두 기준을 충족한 경우에는 각각 추천 출처와 수량을 확인했습니다.

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-midnight-demand"></a>

### 🛠️ 마감한 매장의 권장 발주량이 자정에 12개에서 0개로 바뀌었습니다

> [**a67286268-oss**](../contributions/a67286268-oss.md) 발주량 계산 [#181](https://github.com/heebaek200/stockflow/pull/181) · 마감 상태와 입고일 조합별 검증

영업을 마친 점주가 내일 받을 상품의 발주량을 조회했습니다. 오늘 판매량까지 모두 입력했고 그 뒤 재고 변동도 없었습니다. 그런데 자정을 사이에 둔 **1초 차이로 한 묶음을 더 주문할지 말지가 바뀌었습니다.**

#### 🕛 같은 입고일로 시각만 바꾼 실험

[산정 API 리뷰](https://github.com/heebaek200/stockflow/pull/181#issuecomment-7724991553)에서 예정 입고일을 12월 15일로 고정했습니다. 하루 예상 소비량은 5개이고 14일에는 5개를 판매한 뒤 소비 입력을 마감했습니다. 판매 반영 후 현재고는 17개, 입고일부터 확보할 기간은 3일, 안전재고는 2개, 발주 단위는 12개입니다.

| 수정 전 실행 시각 · 한국 시간 | 현재고 | 입고 시 예상 가용재고 | 권장 발주량 |
| --- | ---: | ---: | ---: |
| 12월 14일 23시 59분 59초 | 17개 | 12개 | 12개 |
| 12월 15일 0시 0분 0초 | 17개 | 17개 | 0개 |

입고 후 필요한 수량은 `5 × 3 + 2 = 17`개입니다. 이미 그만큼 있으므로 어느 시각에 물어도 추가 주문은 0개여야 합니다.

#### 🧮 판매량을 두 번 뺀 과정

[이전 계산](https://github.com/heebaek200/stockflow/blob/5d4d617/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationOrderPlan.java#L140-L160)은 오늘부터 입고 전날까지의 예상 소비량을 현재고에서 뺐습니다. 자정 전에는 이미 판매한 수량이 반영된 현재고 17개에서 오늘 하루치 5개를 다시 빼서 12개만 남았습니다. 부족한 5개를 발주 단위로 올리면서 12개가 됐습니다. 자정이 지나자 입고일이 오늘이 되어 차감할 기간 자체가 사라졌습니다.

[산정 규칙과 구현을 함께 수정](https://github.com/heebaek200/stockflow/pull/181#issuecomment-7725546966)했습니다. [당일 잔여량 계산](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationService.java)에서 오늘 입고하거나 소비 입력을 마감했다면 오늘 추가 소비량은 0입니다. 영업 중이라면 `max(오늘 예상 소비량 − 이미 반영한 유효 소비량, 0)`을 사용합니다. [기간 계산](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationOrderPlan.java)은 여기에 내일부터 입고 전날까지의 예상을 더합니다. 오늘 초과 판매한 수량으로 내일의 예상 소비를 줄이지 않습니다.

#### 🧪 자정을 기다리지 않고 경계를 확인하는 방법

[통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationInputsIntegrationTest.java)는 하루 평균 5개, 관측 7일과 현재고 17개를 고정하고 마감 여부와 입고일을 바꿉니다. 응답의 `expectedAvailableStock`과 `recommendedQuantity`를 함께 검사합니다.

| 입력을 바꾼 조건 | 가용재고 | 권장량 |
| --- | ---: | ---: |
| 오늘 5개 판매 후 마감, 내일 입고 | 17개 | 0개 |
| 오늘 3개 판매, 미마감, 내일 입고 | 15개 | 12개 |
| 3개 판매한 날을 마감, 내일 입고 | 17개 | 0개 |
| 마감을 다시 해제, 내일 입고 | 15개 | 12개 |
| 오늘 입고, 3개 판매한 상태 | 17개 | 0개 |

[수정본 리뷰](https://github.com/heebaek200/stockflow/pull/181#pullrequestreview-6345691869)와 테스트가 뒷받침하는 결과는 마감한 날의 추가 차감이 사라지고 마감을 해제하면 남은 수량이 복원되는 것입니다. 첫 표는 수정 전 API 관찰값이고 두 번째 표는 수정 후 자동 테스트의 검증값입니다. 두 시각을 다시 비교할 때는 예정 입고일·재고·판매 기록을 그대로 두고 서버의 한국 업무일만 바꿔야 합니다.

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-calendar-boundary"></a>

### 🛠️ 원두 유통기한이 공휴일 달력 범위를 넘으면 추천을 멈춰야 할까?

> [**a67286268-oss**](../contributions/a67286268-oss.md) 공휴일 검사 범위 조정 [#181](https://github.com/heebaek200/stockflow/pull/181) · 추천 방식별 날짜 경계 테스트

일별 소비 패턴을 비교할 때는 같은 날짜가 공휴일인지, 평일인지 알아야 합니다. 그런데 상권 참고량이나 월평균으로 매일 같은 양을 적용할 때도 유통기한 끝까지 공휴일 자료를 요구했습니다. 그 결과 예상 소모량을 계산할 수 있는 품목까지 추천이 중단됐습니다.

**실제로 날짜 유형을 읽는 기간만 검사**하도록 바꿨습니다. 다음 달 수요는 평일·주말·공휴일로 나누므로 모든 방식에서 다음 달 말일까지 확인합니다. 일별 매장 예측에는 과거 관측일과 입고 후 확보 기간·유통기한도 필요합니다. 고정 일평균을 곱하는 경우에는 그 기간까지 달력을 추가로 요구하지 않습니다.

경계 테스트는 자료 시작일인 2025년 1월 1일부터 7일간의 관측값에 2024년 12월 31일 기록을 추가합니다. 실입고 10회인 매장의 일별 방식은 범위를 벗어나고, 같은 자료의 월평균 방식과 실입고 9회로 매장 이력이 부족한 조건은 달력 검사를 통과합니다.

[수정 논의 #181](https://github.com/heebaek200/stockflow/pull/181#issuecomment-7724991553) · [재검토](https://github.com/heebaek200/stockflow/pull/181#pullrequestreview-6345691869) · [예측 방식별 검사](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationCalendar.java) · [경계 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationCalendarTest.java)

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-initial-stock-version"></a>

### 🛠️ 원두 5g을 확인했는데 초기 재고 입력 버튼이 다시 나타났습니다

> [**a67286268-oss**](../contributions/a67286268-oss.md) 초기 재고 API·화면 구현 [#109](https://github.com/heebaek200/stockflow/pull/109) [#159](https://github.com/heebaek200/stockflow/pull/159) · 응답 역전과 동시 등록 검증

품목 상세에서 현재고와 변동 이력을 따로 조회했습니다. 이력에서 최신 재고 5g을 먼저 읽고도 이전의 0g 응답이 뒤늦게 도착하면 초기 입력 폼이 다시 열릴 수 있었습니다. 처음 수량을 0으로 등록한 품목도 있어 수량만으로는 초기 입력 여부를 판단하기 어려웠습니다.

화면에서 같은 품목의 재고 버전을 비교해 더 오래된 응답은 목록과 상세에 반영하지 않았습니다. 서버는 현재고 행을 잠근 뒤 버전과 변동 이력을 검사해 초기 수량이 0이어도 한 번만 등록하게 했습니다.

화면 테스트에서 버전 1의 5g 뒤에 버전 0의 0g을 돌려줘도 두 화면 모두 5g을 유지했고 초기 입력 버튼은 나타나지 않았습니다. 서버에서 0개 등록 두 건을 동시에 실행했을 때는 `201`과 `409`가 하나씩 돌아왔고, 재고 버전은 1, 변동 이력도 1건이었습니다.

[화면 리뷰 #159](https://github.com/heebaek200/stockflow/pull/159#issuecomment-7611753450) · [서버 구현 #109](https://github.com/heebaek200/stockflow/pull/109) · [지연 응답 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/itemReadFlows.test.js) · [동시 등록 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java)

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-staff-create"></a>

### 🛠️ 점원을 만들었는데 목록 갱신이 실패하면 다시 등록해야 할까?

> [**a67286268-oss**](../contributions/a67286268-oss.md) 점원 생성 화면 수정 [#263](https://github.com/heebaek200/stockflow/pull/263) · [life-random](../contributions/life-random.md) 계정 수동 테스트 [#219](https://github.com/heebaek200/stockflow/pull/219)

계정 수동 테스트에서 생성에 성공한 뒤에도 점원 ID와 입력값이 폼에 남았습니다. 같은 내용을 다시 보내면 중복 ID 오류가 나기 때문에 점주는 처음 등록한 계정이 만들어졌는지 혼동할 수 있습니다. 저장에 이어 실행한 목록 조회만 실패한 경우도 구별해야 했습니다.

**생성 요청이 성공하는 순간** 입력을 비우고 목록을 새로 읽습니다. 목록 조회가 실패해도 생성 성공은 유지합니다. 생성 자체가 중복 ID나 입력 오류로 거절됐을 때는 작성값을 남겨 해당 항목만 고칠 수 있게 합니다.

폼 테스트로 생성 성공, 저장 거절, 저장 이후 조회 실패를 나눠 검증했습니다. 요청이 진행 중일 때 연속 제출해도 생성은 한 번만 요청하며 성공 뒤 다시 조회하지 못해도 기존 입력이 되살아나지 않습니다. 최초 발견은 계정 QA 담당자가, 수정과 회귀 검증은 화면을 인수한 담당자가 수행했습니다.

[최초 검증 #219](https://github.com/heebaek200/stockflow/pull/219) · [QA 피드백 #227](https://github.com/heebaek200/stockflow/issues/227) · [수정 #263](https://github.com/heebaek200/stockflow/pull/263) · [폼 상태 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/staffAccount.test.js)

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

**🧭 기술적 의사 결정 · 8건**

<a id="case-quantity-warning"></a>

### 🧭 12개는 일반 확인, 13개는 경고, 언제 저장을 막을까?

> [**a67286268-oss**](../contributions/a67286268-oss.md) [이상 수량 판정 #274](https://github.com/heebaek200/stockflow/issues/274) · [화면·API·DB 검증 #281](https://github.com/heebaek200/stockflow/pull/281)

100개가 남은 품목에서 2개를 팔고 20개로 잘못 입력해도 재고는 음수가 되지 않습니다. 그렇다고 20개를 주문한 단체 손님을 막을 수도 없습니다. **평소와 다른 수량은 확인을 요청하고, 실제로 차감할 수 없는 수량은 거절**하도록 나눴습니다.

[점원에게 공개할 정보와 소수점 처리](https://github.com/heebaek200/stockflow/issues/274#issuecomment-8014718953)를 질문한 뒤 [판정 기준](https://github.com/heebaek200/stockflow/issues/274#issuecomment-8015074853)을 확정했습니다. 실입고와 판매는 취소를 제외하고 정정 후 유효한 최근 5~10건을 사용합니다. 여러 품목은 DB에서 품목별로 순위를 매겨 한 번에 가져옵니다. 5건 미만이면 이력에 근거한 경고를 생략합니다.

| 업무 | 경고 기준 | 확인한 경계 |
|---|---|---|
| 실입고 | 유효 입고량 중앙값의 3배 이상 | 두 품목의 경고를 함께 보고 수량을 수정해 입고 1건 저장 |
| 개수 단위 판매 | 중앙값의 5배 이상이면서 10개 이상 | 2.5 × 5 = 12.5이므로 12개는 일반 확인, 13개부터 경고 |
| 폐기·분실 | 현재고의 50% 이상 | 이력이 없어도 절반부터 경고하고 전량 소진은 별도로 표시 |

판매 비교에서 점원에게는 경고 여부만 보내고 중앙값·배수는 공개하지 않았습니다. 비교 이력만 불러오지 못하면 안내 후 저장할 수 있습니다. [사전 비교에서 권한이 거절된 경우](https://github.com/heebaek200/stockflow/pull/281#issuecomment-8019016474)에는 입력을 유지하고 추가 제출을 막도록 [회귀 시험을 보완](https://github.com/heebaek200/stockflow/pull/281#pullrequestreview-6490536521)했습니다.

**저장할 때는 재고를 다시 확인합니다.** 100개 중 13개를 확인해 저장하면 87개가 남았습니다. 별도 시험에서는 점주가 70개 판매 확인창을 연 동안 점원이 70개를 먼저 팔았습니다. 점주가 저장하자 서버는 최신 재고로 `409 INSUFFICIENT_STOCK`을 반환했고 화면과 DB에 30개가 남았습니다.

[비교 이력 선택](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/inventory/service/QuantityCheckService.java) · [수량 판정](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/inventory/service/QuantityWarning.java) · [입력 중 이용권 만료](#case-entitlement-during-edit)

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-negative-stock-scope"></a>

### 🧭 실물은 한 개, 장부는 0개라면 음수 판매를 허용할까?

> [**a67286268-oss**](../contributions/a67286268-oss.md) [음수 재고와 점주 알림 제안 #146](https://github.com/heebaek200/stockflow/issues/146) · 팀 검토 후 미채택

점원이 진열대에서 마지막 상품을 건넸는데 장부에는 0개로 나올 수 있습니다. 저는 실물이 있다는 사실을 점원이 확인하면 판매를 기록해 장부를 −1개로 만들고 점주에게 알리는 방법을 제안했습니다. 입고 누락을 먼저 정리하느라 판매 입력을 미루는 문제를 줄이려는 의도였습니다.

팀에서 바뀌어야 할 조건을 따라가 보니 예외의 범위가 판매 화면을 넘어섰습니다.

| 검토한 경계 | 음수를 허용할 때 새로 정해야 하는 일 |
|---|---|
| 동시 판매 | 실물 확인 후 다른 사람이 먼저 차감하면 어느 시점의 확인을 인정할지 결정 |
| 재고 원장 | 현재고와 변동 전후 수량의 제약, 취소·정정으로 음수가 더 커질 때의 규칙 변경 |
| 추천·회전율·알림 | 예상 가용재고와 평균 재고에 음수를 넣을지, 부족 알림과 음수 알림을 어떻게 구별할지 결정 |

입고 누락은 실입고로 기록하고, 수량이 다르면 실사로 보정할 수 있어 팀은 [차감 제한](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/inventory/service/StockChangeService.java#L274-L276)을 유지했습니다. **음수 판매와 전용 알림은 도입하지 않았습니다.**

이후 [현재고 0 안내와 재조회](https://github.com/heebaek200/stockflow/pull/281)를 구현했습니다. 마지막 한 개를 소진하는 요청과 이미 0개인 상태에서 한 개 더 빼는 요청을 나눴습니다. 후자는 저장을 막고, 입고 등록 뒤 다시 조회해 차감할 수 있는지 확인했습니다. 실사를 일괄 강제하지 않습니다.

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-ai-explanation"></a>

### 🧭 발주 수량은 서버가 정하고 AI에는 설명 순서만 맡긴 이유

> [**a67286268-oss**](../contributions/a67286268-oss.md) 추천 수량 산정·AI 설명 구현 [#181](https://github.com/heebaek200/stockflow/pull/181) [#194](https://github.com/heebaek200/stockflow/pull/194) · [heebaek200](../contributions/heebaek200.md) 응답 형식 리뷰·시연 환경 검증 [#204](https://github.com/heebaek200/stockflow/pull/204)

점주가 발주 화면에서 24개를 보고 설명에서는 15개를 읽으면 어느 수량을 주문해야 할지 알기 어렵습니다. 15개는 필요한 낱개 수량이고 24개는 12개 단위로 주문할 수 있는 수량입니다. 주문 수량과 설명이 서로 다른 계산을 하지 않도록 **산정과 설명의 책임을 분리**했습니다.

#### ⚖️ 수량이 결정되는 지점

[Spring AI 기술 검증](https://github.com/heebaek200/stockflow/pull/17) 뒤 [추천 설명 구현 #194](https://github.com/heebaek200/stockflow/pull/194)에서 수량을 먼저 확정했습니다. 점포의 설정과 계산 근거는 모델이 지연되거나 요청을 거절할 때도 점주에게 필요합니다.

| 단계 | 처리 방식 | 이 단계에서 지킨 조건 |
| --- | --- | --- |
| 1. 산정·저장 | [추천 실행](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationExecutionService.java)이 현재고와 소비 기록을 읽고 [주문 수량](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationOrderFormula.java)을 계산합니다. | 추천 수량과 산정 근거를 먼저 저장합니다. |
| 2. 설명 선택 | [처리 순서](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationFacade.java)에 따라 저장 뒤 Gemini를 호출합니다. | 모델은 허용된 설명 항목과 순서를 고릅니다. 외부 응답을 기다리는 동안 계산 트랜잭션을 붙잡지 않습니다. |
| 3. 검증·표시 | [응답 검사](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationAiValidator.java)를 통과하면 [문장 생성기](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/RecommendationAiExplanationRenderer.java)가 숫자·단위·경고를 채웁니다. | 권장량이 양수면 누락된 최소 주문량과 발주 단위를 보충합니다. 설명을 저장하기 전에는 점포 권한을 다시 확인합니다. |

자유롭게 작성할 수 있는 설명의 범위는 좁아졌습니다. 대신 모델이 수량을 임의로 바꾸지 못하고, 사용할 수 없는 응답은 설명만 버린 채 기존 계산 결과를 보여 줄 수 있습니다.

#### 🔎 형식상 유효해도 거절해야 하는 응답

[리뷰에서 확인한 사례](https://github.com/heebaek200/stockflow/pull/194#issuecomment-7759383685)는 단위나 경고 같은 항목이 문자열 대신 숫자로 넘어오는 경우였습니다. 숫자가 내부 열거형의 순번으로 받아들여지면 의도한 항목인지 판별할 수 없습니다. 허용하는 문자열 형식을 명시하고 [응답 검증 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationAiValidatorTest.java)에 잘못된 값과 불일치 조건을 넣었습니다.

#### 🧪 연동과 실패 조건을 나눠 확인한 결과

- **실제 연동 비교**에서는 일소모 5개에 확보 기간 3일, 안전재고 2개, 가용재고 2개를 사용했습니다. `5 × 3 + 2 − 2 = 15`개를 12개 단위로 올려 연동을 켜고 끈 경우 모두 **24개**를 받았습니다. 연동 시 `201` 응답과 MySQL에 저장된 설명도 일치했습니다.
- **로컬 장애 시험**에서는 지연·`429`·`503`을 재현했습니다. 설명을 받지 못해도 기본 추천을 반환했습니다. `429`와 `503`을 각각 세 번 연속 받은 뒤 네 번째 요청에서는 외부 호출을 생략했습니다. [호출 제한 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/recommendation/service/RecommendationAiGuardTest.java)에서 차단과 복구 조건을 확인할 수 있습니다.
- **수정 뒤 검증**에서는 숫자 형식 거절과 안내 문구 보충을 관련 테스트로 확인했습니다. [PR의 검증 기록](https://github.com/heebaek200/stockflow/pull/194)에 따르면 이때 실제 Gemini를 재호출하지 않았습니다. 이후 시연 환경의 확인은 [별도 배포 기록](../deployment/issue-115-demo-ai-explanation.md)에 남겼습니다.

검증한 대상은 설명 생성에 실패해도 계산한 발주량을 유지하는지입니다. 실제 매장의 미래 수요를 얼마나 정확하게 예측하는지는 이 시험으로 판단할 수 없습니다.

수량을 계산하기 전에도 자료의 신뢰도를 확인해야 합니다. [실입고를 취소해 유효한 표본이 10건에서 9건으로 줄면](#case-receipt-cancellation) 서버가 상권 자료를 찾고, 대체할 자료도 없으면 수량 산출을 보류합니다.

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-recommendation-order-draft"></a>

### 🧭 추천량을 발주서에 옮길 때 무엇을 비워 둬야 할까?

> [**a67286268-oss**](../contributions/a67286268-oss.md) [단일 품목 발주 연계 #297](https://github.com/heebaek200/stockflow/issues/297) · [발주 초안 실험 #300](https://github.com/heebaek200/stockflow/pull/300)

추천은 예정 입고일에 필요한 수량을 계산합니다. 실제 주문일과 거래처는 점주가 정합니다. 화면을 옮기는 것만으로 발주를 저장하면 점주가 거래처를 비교하다 취소한 수량까지 발주 이력에 들어갑니다.

1. **현재 추천량이 양수일 때** 같은 점포의 새 발주서로 품목과 기준 단위 수량을 한 번만 넘깁니다. [탭에 보관한 전달 정보](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/pages/purchase/recommendationTransfer.js)를 꺼내면서 지웁니다. 거래처와 실제 발주일은 비워 둡니다.
2. 이동할 때와 저장 직전에 [계정·점포·품목·단위](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/pages/purchase/recommendationValidation.js)를 확인합니다. 점주가 품목을 바꾸면 이전 품목의 수량도 초기화합니다.
3. [리뷰에서 발견한 만료 안내 누락](https://github.com/heebaek200/stockflow/pull/300#issuecomment-8138870231)은 권한 오류를 입력 오류로 바꾸면서 발생했습니다. 만료되면 결제 경로를 안내하고 현재 입력을 보존한 채 저장을 막도록 [보완했습니다](https://github.com/heebaek200/stockflow/pull/300#pullrequestreview-6526381860).

| Edge와 격리 DB에서 실행한 경로 | 신규 발주 | 확인한 상태 |
|---|---:|---|
| 원두 5,600g 추천 → 이동 → 취소 | 0건 | 추천 이력·현재고 유지 |
| 5,000g으로 수정 → 거래처와 실제 발주일 선택 → 저장 | 1건 | 발주만 기록되고 현재고 유지 |
| 5,000g 작성 중 이용권 만료 → 저장 시도 | 0건 | 작성한 값 유지, 재제출 차단 |

최종 조회와 저장 사이에 일어난 단위 변경까지 기존 저장 API가 차단하지는 못합니다. [화면 회귀 테스트](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/test/purchaseFlows.test.js)와 서버 보장 범위를 구분했습니다.

#### 🗂️ 전체 품목 일괄 추천은 왜 보류했을까?

제가 제안한 [전체 활성 품목 추천과 선택 발주 #298](https://github.com/heebaek200/stockflow/issues/298)은 이번 범위에서 제외했습니다. 30개 중 한 품목이 실패하면 성공한 추천을 다시 저장하지 않아야 합니다. 응답만 끊긴 건은 이미 이력이 남았을 수 있고, 거래처가 다르면 발주서도 나눠야 합니다. 1·10·30개로 처리 시간과 중복 이력을 비교하는 안까지 정리했습니다. 실제로 측정한 결과는 단일 품목 시나리오에 한정됩니다.

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-schema-versions"></a>

### 🧭 두 서버가 같은 DB 제약을 적용할 때 성공 이력을 남기는 조건

> [**a67286268-oss**](../contributions/a67286268-oss.md) 스키마 버전 관리 구현 [#87](https://github.com/heebaek200/stockflow/pull/87) · 동시 기동·중단 후 재시작 시험

공용 개발 DB를 쓰는 앱 두 대가 동시에 시작하면 둘 다 새 제약이 없다고 판단할 수 있습니다. 더 까다로운 상황은 첫 번째 제약이 만들어진 뒤 두 번째 구문에서 실패한 경우입니다. MySQL에서는 앞선 DDL이 이미 반영돼 있을 수 있어, 버전 번호 한 줄만 보고 어디서 다시 시작할지 알기 어렵습니다.

#### 🔐 확인과 적용을 같은 잠금 안에 둔 이유

[공통 제약 관리 #22](https://github.com/heebaek200/stockflow/issues/22)에서 세 종류의 정보를 함께 사용했습니다. 실제 DB 정의는 지금 적용된 상태를, 파일명·체크섬은 적용 당시의 SQL을, 버전은 실행할 순서를 알려 줍니다. 각 정보가 답하는 질문이 다릅니다.

1. [DB 단위 잠금](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/_core/config/PortOneSchema.java)은 접속한 DB 이름을 포함한 키로 `GET_LOCK`을 호출합니다. 잠금을 얻은 연결에서 이력을 읽고 작업이 끝나면 해제합니다. 대기하던 두 번째 앱은 첫 앱이 남긴 상태를 읽습니다.
2. [공통 스키마 처리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/_core/config/CommonSchema.java)는 `dev`에서 버전 순으로 파일명·체크섬을 대조합니다. 부분 적용된 구문은 실제 정의가 맞을 때만 건너뛰고 누락된 부분을 처리합니다.
3. 한 버전의 검증이 모두 끝난 뒤에만 `common_schema_history`에 성공을 기록합니다. 이름은 같지만 정의가 다르면 기동을 중단해 불일치가 다음 실행에 묻히지 않게 했습니다.

기동할 때 메타데이터를 조회하고 다른 인스턴스를 기다리는 비용이 생깁니다. [시연·운영 환경](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/database-design.md#db-환경과-스키마-관리)에서는 운영자가 미리 적용한 제약을 검증하고, 누락돼도 앱이 현장에서 임의로 DDL을 실행하지 않습니다.

#### 🧪 실패한 뒤 무엇이 남는지 검증하기

[격리된 MySQL 8.4의 테스트 준비](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/qa/backend-integration-tests.md#스키마-버전-관리-검증)와 [버전 관리 통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/_core/config/CommonSchemaVersioningTests.java)를 사용합니다. 아래 두 번째 조건은 테스트용 제약을 추가해 일부 구문만 성공시킨 실험입니다.

| 조건 | 관찰한 결과 |
| --- | --- |
| 두 실행 스레드를 동시에 출발시켜 같은 버전 적용 | 한쪽만 DDL을 수행하고 다른 쪽은 이미 반영한 상태를 확인합니다. 버전별 성공 행은 한 건입니다. |
| 이름이 비어 있지 않아야 한다는 제약 성공 후 길이 10 이상 제약 실패 | 첫 제약은 남고 두 번째는 없으며 해당 버전의 성공 이력도 없습니다. 테스트 데이터를 바로잡고 재시작하면 남은 한 구문을 적용합니다. |
| 생성 컬럼 식, 고유 인덱스 범위 또는 CHECK 조건의 논리 묶음이 다름 | 이름이 같아도 성공 이력을 남기지 않습니다. |
| `demo`·`prod`에서 필수 제약이 빠짐 | 앱이 누락된 제약을 만들지 않고 기동을 중단합니다. |

#### 🔍 최초 구현에서 보완한 검증 기준

[첫 리뷰](https://github.com/heebaek200/stockflow/pull/87#issuecomment-7371295542)를 통해 컬럼과 제약의 존재 여부만 확인하면 정의가 다른 경우를 통과시킬 수 있다는 점을 확인했습니다. 실제 정의가 다를 때 이력까지 남지 않는지 검사하고, CI의 별도 MySQL 컨테이너에서 반복 실행하도록 연결했습니다. [재검토 결과](https://github.com/heebaek200/stockflow/pull/87#issuecomment-7372288323)와 [부분 적용 복구 절차](https://github.com/heebaek200/stockflow/pull/87)에 판단 근거를 남겼습니다.

실패 시 가장 먼저 확인할 것은 마지막 성공 버전과 DB에 실제로 남아 있는 제약의 차이입니다. 이미 반영된 구문을 일괄 재실행하거나 성공 행을 수동으로 넣으면 다음 기동에서 검증할 단서를 잃습니다.

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-sale-revision-delta"></a>

### 🧭 19개 판매를 10개로 고친 뒤 취소하면 몇 개를 돌려놓을까?

> [**a67286268-oss**](../contributions/a67286268-oss.md) 정정·취소 구현 [#147](https://github.com/heebaek200/stockflow/pull/147) 및 원장 대조 [#222](https://github.com/heebaek200/stockflow/pull/222) · [JinwooLeeDev](../contributions/JinwooLeeDev.md) 매출 집계 구현 [#151](https://github.com/heebaek200/stockflow/pull/151)

11월에 판매한 레몬 파운드 19개를 12월에 10개로 고치면 9개는 이미 재고로 돌아옵니다. 이후 판매를 취소하면서 최초 수량 19개를 다시 더하면 9개가 중복됩니다. 원본을 덮어쓰면 지난달 매출이 바뀌고 언제 얼마나 조정했는지 추적하기도 어렵습니다.

최초 거래를 보존하고 정정·취소 시점에 **직전 유효 수량과 금액에서 달라진 만큼만** 기록했습니다. 정정으로 9개를 복원하고 40,500원을 차감한 뒤, 취소할 때는 남아 있던 10개와 45,000원만 되돌렸습니다.

직접 담당한 판매 통계 교차 검증에서 현재고가 **99개 → 108개 → 118개**로 바뀌는 것을 확인했습니다. 11월 매출은 9,222,600원을 유지했고 12월 매출에서만 총 85,500원이 빠졌습니다. 원본과 조정 두 건의 재고·매출 증감 합계는 모두 0이었습니다.

[대시보드 개선 #272](https://github.com/heebaek200/stockflow/pull/272)에서는 정정·취소로 당월 매출이 음수가 돼도 전년과 올해의 막대를 구분하도록 연도별 색을 유지했습니다. 0선 아래 막대에는 순감소의 이유를 표시했습니다. 집계식은 유지하고 Chrome과 모의 API로 320~1440px의 다섯 너비에서 차트와 상세 표의 값이 같은지 확인했습니다.

[정정·취소 구현 #147](https://github.com/heebaek200/stockflow/pull/147) · [재고 정정 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/inventory/service/StockRevisionService.java) · [통계 교차 검증 #222](https://github.com/heebaek200/stockflow/pull/222) · [월별 집계 DB 대조](../qa/analytics.md#월별-집계-db-대조)

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-notification-read-scope"></a>

### 🧭 여러 매장의 알림을 두 건씩 볼 때 ‘전체 읽음’은 어디까지일까?

> [**a67286268-oss**](../contributions/a67286268-oss.md) 알림 조회·읽음 처리 [#105](https://github.com/heebaek200/stockflow/pull/105) · 점주별 미열람 수와 DB 기록 대조

점포마다 알림 채널과 발송 시각을 설정하지만 점주는 헤더 한 곳에서 여러 점포의 재고 알림과 점포에 속하지 않는 이용권 알림을 봅니다. 화면에 보이는 알림 ID만 보내면 다른 페이지에 미열람 알림이 남습니다. 점주 ID만으로 갱신하면 헤더에 표시하지 않는 알림까지 읽음 처리됩니다.

목록·미열람 수·전체 읽음에 **로그인한 점주가 소유하고 헤더에 표시하는 알림**이라는 공통 범위를 적용했습니다. 목록에만 페이지 조건을 적용하고, 전체 읽음은 해당 범위에서 최초 읽음 시각이 비어 있는 행만 한 번에 갱신했습니다.

두 점포와 이용권 알림을 섞어 두 건씩 조회한 통합 테스트에서 두 페이지 모두 미열람 수가 3건이었고 전체 읽음 뒤 0건이 됐습니다. DB에서 다른 점주와 숨김 알림은 미열람으로 남았고, 이미 읽은 알림은 첫 열람 시각을 유지했습니다.

[헤더 알림 #105](https://github.com/heebaek200/stockflow/pull/105) · [점포별 발송 설정 #123](https://github.com/heebaek200/stockflow/pull/123) · [알림 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/notification/service/NotificationService.java) · [읽음 범위 검증](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/notification/NotificationApiIntegrationTest.java)

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="case-request-validation-contract"></a>

### 🧭 같은 2월 29일을 발주와 추천에서 다르게 처리한 이유

> [**a67286268-oss**](../contributions/a67286268-oss.md) 입력 검증 공통화 [#212](https://github.com/heebaek200/stockflow/pull/212) · 업무별 오류 응답 계약 테스트

발주일과 추천 예정 입고일에 존재하지 않는 `2026-02-29`를 입력하면 발주는 요청 전체에 `INVALID_REQUEST`를, 추천은 `expectedReceiptOn` 필드에 `INVALID_FORMAT`을 반환했습니다. 날짜 파싱을 공통화하면서 오류까지 통일하면 화면이 어느 입력란을 고쳐야 하는지 알려 주던 동작이 달라집니다.

JSON 자료형과 숫자 범위, 요청 파라미터를 읽는 처리는 공통 모듈에 모았습니다. 누락과 명시적 `null`을 허용할지, 실패를 어느 필드의 어떤 오류로 돌려줄지는 업무별 요청 객체에서 정했습니다. 판매 금액은 누락과 `null`을 모두 0원으로 처리하지만 출고의 폐기 여부는 생략한 경우에만 `false`가 됩니다.

계약 테스트에서 두 날짜 오류를 따로 검사했습니다. 여러 품목을 입고할 때 두 번째 수량이 정수 범위를 넘으면 `items[1].quantity`에 `OUT_OF_RANGE`가 반환되는지도 확인했습니다.

[공통화 #212](https://github.com/heebaek200/stockflow/pull/212) · [JSON 입력 검사](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/_core/validation/JsonInput.java) · [업무별 요청 계약 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/_core/validation/RequestValidationContractTest.java)

[↑ a67286268-oss의 사례](#toc-a67286268-oss) · [전체 목차](#case-index)

<a id="member-life-random"></a>

## 🏪 life-random · 점포 운영·공통 인가·알림

[개인 기여](../contributions/life-random.md) · [팀원별 목차](#case-index) · [사례 목록](#toc-life-random)

**🛠️ 트러블슈팅 · 9건**

<a id="case-authorization-pool"></a>

### 🛠️ 공통 인가를 적용하자 현재고 동시 조회 20건 중 18건이 실패했습니다

> [**life-random**](../contributions/life-random.md) 인가·조회 트랜잭션 분리 [#214](https://github.com/heebaek200/stockflow/pull/214) · [heebaek200](../contributions/heebaek200.md) MockMvc 동시 요청 재현·재측정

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

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-reminder-deadlock"></a>

### 🛠️ A점에서 출고했는데 B점의 재알림도 빠졌습니다

> [**life-random**](../contributions/life-random.md) 예약 재알림 잠금 수정 [#169](https://github.com/heebaek200/stockflow/pull/169) · 출고와 재알림이 겹칠 때 두 점포의 DB 기록 대조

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

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-cross-store-lock"></a>

### 🛠️ 서로 다른 점포의 출고가 알림 저장에서 충돌했습니다

> [**life-random**](../contributions/life-random.md) 출고 트랜잭션 격리 수준 조정 [#169](https://github.com/heebaek200/stockflow/pull/169) · 서로 다른 점포의 동시 출고 통합 테스트

A점과 B점에는 각각 원두가 6개씩 있었습니다. 부족 기준이 5개라서 두 점포에서 2개씩 출고하면 재고가 각각 4개가 되고 부족 알림도 하나씩 생겨야 합니다. 그런데 동시에 처리하자 MySQL 교착 오류 1213으로 한 거래가 취소돼 한 점포에 6개가 남았습니다.

두 거래는 서로 다른 재고 행을 잠갔습니다. 충돌 지점은 **아직 비어 있는 알림 인덱스**였습니다. 중복 알림을 검사할 때 서로 다른 키가 같은 빈 구간을 잠그고, 새 알림을 넣으려 할 때 서로의 잠금을 기다렸습니다. 판매·출고의 격리 수준을 `READ_COMMITTED`로 바꾸고 재고 행 잠금과 알림 유일 제약은 유지했습니다.

통합 테스트에서 두 점포의 작업이 알림을 저장하기 직전에 만나도록 동기화했습니다. 양쪽 모두 재고가 4개가 되고 출고와 알림이 각각 한 건씩 남았습니다. [예약 재알림과 출고의 충돌](#case-reminder-deadlock)은 점포 행을 잠그는 방식이 원인이어서 별도로 검증했습니다.

[최초 재현 #169](https://github.com/heebaek200/stockflow/pull/169#issuecomment-7723720033) · [수정 결과](https://github.com/heebaek200/stockflow/pull/169#issuecomment-7725103869) · [동시 출고 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java) · [12월 14일 리포트](https://github.com/heebaek200/stockflow/discussions/171#discussioncomment-20384204)

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-ci-scheduling"></a>

### 🛠️ CI에서 지운 알림을 예약 작업이 다시 만들었습니다

> [**life-random**](../contributions/life-random.md) 예약 작업 실행 조건 수정 [#190](https://github.com/heebaek200/stockflow/pull/190) · 프로필별 재알림 동작 검증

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

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-store-create"></a>

### 🛠️ 점포를 등록한 뒤 화면이 바뀌기 전에 다시 누를 수 있었습니다

> [**life-random**](../contributions/life-random.md) 점포 등록·초기 설정 화면 [#127](https://github.com/heebaek200/stockflow/pull/127) [#150](https://github.com/heebaek200/stockflow/pull/150) · 연속 제출과 점포별 진행 상태 검증

새 점포를 만들면 첫 매장인지 확인한 뒤 다음 화면으로 이동합니다. 등록 요청이 끝나자마자 버튼을 다시 활성화하면 점포 목록을 조회하는 짧은 동안에 같은 내용을 한 번 더 보낼 수 있습니다. 이때 뒤따르는 조회에 실패해도 점포는 이미 만들어진 상태입니다.

**등록 중과 등록 완료를 구분**해 두 상태 모두 입력과 제출을 막았습니다. 생성 이후 점포가 하나라면 새 점포를 선택해 첫 설정으로 보내고, 여러 곳이면 점포 선택 화면을 엽니다. 목록 조회에 실패한 경우에도 등록을 반복하지 않고 목록 화면에서 다시 불러옵니다.

등록 화면 재검토에서는 생성 성공 뒤 재입력과 중복 제출이 차단되는지 확인했습니다. 첫 설정 안내를 연결한 뒤에는 기존 점포의 완료 상태가 새 점포의 안내까지 건너뛰게 하지 않는지 점포별로 확인했습니다. 이 처리는 해당 화면에서의 연속 제출을 막는 범위입니다.

[초기 검토 #127](https://github.com/heebaek200/stockflow/pull/127#issuecomment-7535506330) · [수정 후 확인](https://github.com/heebaek200/stockflow/pull/127#issuecomment-7541290411) · [첫 설정 재검토 #150](https://github.com/heebaek200/stockflow/pull/150#pullrequestreview-6290786650) · [점포 등록 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/StoreCreatePage.jsx)

이후의 [점포 등록 결과 미확정 사례](#case-store-create-uncertain)는 첫 요청의 성공 여부부터 알 수 없는 경우입니다. 저는 모의 응답으로 두 조건을 재현하고 heebaek200의 수정 후 같은 상황을 다시 확인했습니다.

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-owner-password-recovery"></a>

### 🛠️ 비밀번호 변경 중 401을 받으면 어떤 요청을 다시 보내야 할까?

> [**life-random**](../contributions/life-random.md) [점주 계정 관리 #225](https://github.com/heebaek200/stockflow/issues/225) · [세션 갱신과 응답 유실 시험 #284](https://github.com/heebaek200/stockflow/pull/284)

같은 점주가 브라우저 A와 B에서 로그인했습니다. A에서 비밀번호를 바꾸면 이전 인증 정보는 무효가 됩니다. B가 이 사실을 모른 채 변경을 요청하면 서버가 401을 반환합니다. [초기 리뷰](https://github.com/heebaek200/stockflow/pull/284#issuecomment-8025456512)에서는 화면이 모든 4xx 응답에 이전 로그인 정보를 복원해 이미 만료된 세션까지 되살린 것처럼 보였습니다.

변경 요청은 서버가 처리했을 수 있어, 인증을 복구한 뒤 무조건 재전송하면 방금 사용한 비밀번호가 더 이상 맞지 않을 수 있습니다. [세션 처리](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/auth/session.js)를 다음과 같이 구분했습니다.

| 받은 결과 | 다시 수행하는 작업 | 사용자가 확인할 상태 |
|---|---|---|
| 변경 성공 | 변경한 브라우저에 새 쿠키를 발급하고 인증 갱신 | 이전 로그인은 사용할 수 없고 현재 브라우저는 계속 이용 |
| 401 | 쿠키 잠금을 해제하고 인증만 갱신 | 복구할 수 없으면 로그인 화면으로 이동 |
| 변경 응답 유실 | 다시 확인을 눌러 인증 상태만 조회 | 비밀번호가 바뀌었다고 단정하지 않고 확인 방법 안내 |

서버는 [계정 UUID와 점주 인증 버전](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/src/main/java/com/stockflow/stockflow/account/security/AccountAuthentication.java)을 함께 검사합니다. UUID로 계정 자체를 구분하고, 같은 계정에서 비밀번호를 변경하면 인증 버전을 올립니다. 사용자 입력 오류에는 기존 로그인을 유지합니다.

격리한 MySQL·Redis에서 이전 비밀번호와 이전 세션의 거절, 새 세션 갱신을 확인했습니다. 화면 테스트에서는 인증 복구가 실패한 경로와 변경 응답이 사라진 경로를 각각 시험했습니다. [리뷰어의 확인](https://github.com/heebaek200/stockflow/pull/284#pullrequestreview-6493453925)도 받았습니다. 두 브라우저에 해당하는 상태는 자동 테스트로 검증했고, 실브라우저 수동 시험은 이번 PR에 포함하지 않았습니다.

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-public-auth-method"></a>

### 🛠️ 로그인 주소에 GET을 보냈는데 왜 인증 오류가 날까?

> [**life-random**](../contributions/life-random.md) 공개 경로의 인증 필터 수정 [#91](https://github.com/heebaek200/stockflow/pull/91) · 메서드·인증 상태별 응답 검증

점주 로그인은 `POST`만 받습니다. 호출자가 같은 주소에 `GET`을 보내면서 유효하지 않은 인증 헤더까지 첨부하면, JWT 필터에서 요청이 끝나 호출자는 어떤 메서드로 고쳐야 하는지 알 수 없었습니다. 반대로 보호된 API에서 메서드 검사부터 수행하면 로그인하지 않은 요청에 대한 기존 응답이 달라집니다.

공개 인증 경로 목록을 Spring Security의 접근 허용 규칙과 JWT 필터가 함께 사용하도록 맞췄습니다. 공개 경로에서는 Spring MVC가 메서드를 판별하고 공통 오류 응답에 `Allow` 헤더와 추적 ID를 담습니다.

통합 테스트에서 `GET /api/auth/owners/login`은 `405`와 `Allow: POST`를 반환했습니다. 보호 경로인 `POST /api/auth/me`는 로그인 전에는 `401`, 로그인 후에는 `405`와 `Allow: GET`을 반환했습니다. 잘못된 인증 헤더를 붙여도 공개 경로 요청이 MVC에 도달하는지는 별도 필터 테스트로 확인했습니다.

[이슈 #23](https://github.com/heebaek200/stockflow/issues/23) · [PR #91](https://github.com/heebaek200/stockflow/pull/91) · [인증 필터](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/_core/config/SecurityConfiguration.java) · [필터 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/_core/config/SecurityConfigurationTest.java) · [응답 비교](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/StockflowApplicationTests.java#L296)

이후 yunah111111은 [다른 매장으로 이동할 때 읽음 요청이 취소되는 경로](#case-notification-read-switch)를 실제 앱의 점포 접근 검사와 함께 검증했습니다.

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-notification-navigation"></a>

### 🛠️ 알림창을 닫았는데 뒤늦게 다른 매장이 열렸습니다

> [**life-random**](../contributions/life-random.md) 알림창과 점포 이동 구현 [#199](https://github.com/heebaek200/stockflow/pull/199) · 응답 지연 중 닫기·재선택 검증

점주가 다른 매장의 재고 부족 알림을 누르면 서버에서 해당 매장에 접근할 수 있는지 확인합니다. 응답을 기다리다 알림창을 닫았는데 뒤늦게 점포가 바뀌면 진행 중이던 업무가 끊깁니다. 그렇다고 닫는 순간 모든 응답을 무시하면 이미 읽은 알림까지 미열람으로 남습니다.

알림창을 닫을 때 **대기 중인 점포 이동만 취소**하고 늦게 도착한 응답이 선택 기록을 바꾸지 못하게 했습니다. 읽음 요청은 서버가 돌려준 미열람 건수를 닫힌 상태에서도 종 아이콘에 반영했습니다.

화면 테스트에서 21번 점포를 연 채 22번 점포의 응답을 지연했습니다. `Esc`, 바깥 클릭, 종 아이콘 재클릭 모두 이동은 0회였고 선택은 21번으로 유지됐습니다. 다시 열어 23번 알림을 누르면 정상 이동했습니다. 별도로 읽음 응답을 지연했을 때는 패널이 닫힌 채 배지만 1건에서 0건으로 바뀌었습니다.

[이슈 #66](https://github.com/heebaek200/stockflow/issues/66) · [수정과 검증 #199](https://github.com/heebaek200/stockflow/pull/199#issuecomment-7791665809) · [헤더 알림](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/components/layout/HeaderNotifications.jsx) · [지연 응답 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/headerNotifications.test.js#L289)

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-expired-item-draft"></a>

### 🛠️ 알림 기준을 고치던 중 이용권이 만료되면 입력값은 어떻게 될까?

> [**life-random**](../contributions/life-random.md) 알림 설정 화면 [#195](https://github.com/heebaek200/stockflow/pull/195) · 이용권 만료 시 작성값 보존·재제출 차단 검증

점주가 원두의 부족·과잉 기준을 10g과 30g에서 12g과 36g으로 바꿨습니다. 저장 직전에 이용권이 만료돼 수정을 거절했을 때 폼까지 닫히면 방금 작성한 값이 사라집니다. 반대로 상세 화면에 새 값을 먼저 보여 주면 점주는 새 기준으로 알림이 발송된다고 오해할 수 있습니다.

**상세 화면에는 마지막 저장값을, 열린 폼에는 작성 중인 값을** 유지했습니다. 서버가 저장을 거절한 경우와 화면이 먼저 만료를 감지한 경우 모두 해당 폼에 안내를 한 번 표시하고 입력과 저장을 막았습니다. 취소 버튼은 열어 둬 점주가 작성값을 확인한 뒤 닫을 수 있게 했습니다.

화면 테스트에서 `403 ENTITLEMENT_REQUIRED`가 돌아온 뒤 상세에는 10g·30g, 수정 폼에는 12g·36g이 남았습니다. 폼 제출을 다시 시도해도 추가 저장 요청이 발생하지 않았습니다. 새 품목을 등록하는 중에도 이름과 두 기준값을 보존하고 취소할 수 있는지 확인했습니다.

[이슈 #63](https://github.com/heebaek200/stockflow/issues/63) · [수정과 검증 #195](https://github.com/heebaek200/stockflow/pull/195#issuecomment-7761717962) · [품목 편집 폼](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/items/ItemEditorForm.jsx) · [등록·수정 화면 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/itemReadFlows.test.js#L378)

[여러 업무 화면의 저장 중 만료 처리](#case-entitlement-during-edit)에서는 yunah111111이 점주와 점원의 다음 행동, 일반 권한 거절, 문의 ID 보존까지 구분했습니다.

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

**🧭 기술적 의사 결정 · 5건**

<a id="case-store-selection"></a>

### 🧭 3D 화면이 준비되기 전에도 첫 방향키로 점포를 고르게 했습니다

> [**life-random**](../contributions/life-random.md) 3D 점포 선택·키보드 조작 구현 [#158](https://github.com/heebaek200/stockflow/pull/158) [#251](https://github.com/heebaek200/stockflow/pull/251) · [heebaek200](../contributions/heebaek200.md) 로딩 전후 선택·포커스 리뷰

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
| 열기 | 카드와 3D 모두 [같은 진입 함수](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/storeSelectionNavigation.js)에서 점포별 첫 설정 진행 상태를 조회합니다. | 완료한 점포는 대시보드, 남은 단계가 있는 점포는 첫 설정으로 갑니다. 조회 실패나 다른 점포의 응답에서는 선택을 기록하거나 이동하지 않습니다. |

두 가지 입력 경로를 유지하면 선택 표시와 키보드 포커스를 함께 시험해야 합니다. 그 비용을 감수한 이유는 3D 모듈이 차단되거나 WebGL을 쓸 수 없어도 점주는 카드로 점포를 열 수 있고, 점원은 [배정된 점포의 업무 메뉴](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/stores/StoreWorkPage.jsx)를 이용할 수 있기 때문입니다.

#### 🧪 로딩 중 첫 입력을 어떻게 다시 확인했나요?

[수동 테스트 피드백](https://github.com/heebaek200/stockflow/issues/228) 이후 키보드 조작을 보완했지만 [재리뷰](https://github.com/heebaek200/stockflow/pull/251#issuecomment-7975617802)에서 모듈 로딩 중 첫 방향키가 여전히 무시됐습니다. 장면이 준비된 뒤 누르는 경우와 로딩 중 누르는 경우를 따로 검증했습니다.

1. 점주 계정에 점포를 두 곳 이상 준비하고 Chrome에서 Three.js 모듈 응답을 지연합니다. 카드는 보이고 장면은 준비되지 않은 시점에 다른 조작 요소를 클릭하지 않고 `→`를 한 번 누릅니다.
2. 두 번째 카드가 즉시 선택됐는지 확인하고 모듈 응답을 재개합니다. 같은 모델에 선택과 포커스가 이어지는지 확인합니다. `Enter`와 `Space`를 각각 별도 실행에서 눌러 같은 점포를 여는지 대조합니다.
3. 다른 조작 요소에 포커스를 둔 상태에서도 반복합니다. 장면이 포커스를 가져가면 안 됩니다. 모듈 차단과 WebGL 비활성 조건에서는 카드로 직접 진입합니다.

[PR #251의 Chrome 검증](https://github.com/heebaek200/stockflow/pull/251)에서 화면 너비 1440px와 390px 모두 첫 입력과 선택 유지, 카드 진입을 확인했습니다. [후속 리뷰](https://github.com/heebaek200/stockflow/pull/251#pullrequestreview-6472220098)에서도 로딩 전후의 선택과 포커스를 확인했습니다. 진입 경로와 실패 시 화면 유지는 [별도 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/storeSelectionNavigation.test.js)에서 검증합니다.

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-notification-delivery"></a>

### 🧭 출고 저장과 이메일 접수의 성공 기준을 나눴습니다

> [**life-random**](../contributions/life-random.md) 메일 발송 구현·Mailpit 검증 [#169](https://github.com/heebaek200/stockflow/pull/169) · [heebaek200](../contributions/heebaek200.md) SMTP 접수 미확정 처리·본문 보완 [#254](https://github.com/heebaek200/stockflow/pull/254)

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

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-onboarding-zero-stock"></a>

### 🧭 초기 재고를 0개로 입력한 점포도 첫 설정을 마칠 수 있도록

> [**life-random**](../contributions/life-random.md) 초기 설정 진행 상태 관리 [#148](https://github.com/heebaek200/stockflow/pull/148) [#150](https://github.com/heebaek200/stockflow/pull/150) · [heebaek200](../contributions/heebaek200.md) 점포별 수동 검증 [#218](https://github.com/heebaek200/stockflow/pull/218)

개점 전에 품목만 등록해 둔 점포와 점주가 재고를 직접 세어 0개로 입력한 점포는 현재고가 같습니다. 수량만 보고 진행 상태를 판단하면 두 번째 점포에도 초기 재고 입력을 다시 요구하게 됩니다. 개점 이후 재고가 소진돼도 같은 문제가 생깁니다.

점포마다 다섯 단계의 **최초 완료 시각**을 기록하고, 수량이 0이어도 초기 재고 저장이 성공하면 해당 단계를 완료하도록 했습니다. 추천과 알림 설정은 기본값을 그대로 쓸 수 있으므로 점주가 설정을 확인했다는 사실을 별도로 기록했습니다.

통합 테스트에서 첫 품목에 0개를 입력하고 1분 뒤 두 번째 품목에 4개를 입력해도 최초 완료 시각이 유지됐습니다. 수동 테스트에서는 증감량과 반영 후 수량이 모두 0인 초기 재고 이력 한 건을 확인했습니다. 다시 로그인한 뒤에도 첫 결제 전 점포는 3단계, 다른 점포는 5단계가 완료된 상태였습니다.

[이슈 #34](https://github.com/heebaek200/stockflow/issues/34) · [진행 상태 API #148](https://github.com/heebaek200/stockflow/pull/148) · [체크리스트 #150](https://github.com/heebaek200/stockflow/pull/150) · [최초 완료 시각 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java#L337) · [점포 QA 05b~06d](../qa/store.md)

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-entitlement-after-lock"></a>

### 🧭 품목 잠금을 기다리던 사이에 이용권이 환불됐다면?

> [**life-random**](../contributions/life-random.md) 잠금 뒤 이용권 확인 [#214](https://github.com/heebaek200/stockflow/pull/214) · 내부 결제 기록으로 환불 재현

점주가 원두의 발주 추천 기간을 21일에서 22일로 바꾸려 합니다. 먼저 들어온 요청이 같은 품목을 수정 중이라 저장 요청이 기다리는 동안 다른 거래에서 환불이 확정될 수 있습니다. 화면을 열었을 때의 이용권 상태만 믿으면 운영 권한이 끝난 뒤에도 변경이 저장됩니다.

점포 소유권을 확인하고 **품목 잠금을 확보한 뒤** 같은 트랜잭션에서 이용권을 검사했습니다. 이 저장 작업에 `READ_COMMITTED`를 적용해 앞선 소유권 조회 이후 다른 거래가 확정한 만료·환불도 읽도록 했습니다. 이후 설정 행을 잠가 먼저 저장된 값이 있는지 확인합니다.

통합 테스트에서는 한 작업이 품목을 잠그고 다른 작업이 잠금을 시도하는 순간을 맞췄습니다. 잠금을 풀기 전에 이용권 만료 또는 환불을 각각 확정하자 두 경우 모두 `403 ENTITLEMENT_REQUIRED`가 돌아왔습니다. 다시 조회한 기간은 21일이었고 설정 행은 한 건이었습니다. 환불은 내부 결제 기록으로 재현했습니다.

[이슈 #134](https://github.com/heebaek200/stockflow/issues/134) · [PR #214](https://github.com/heebaek200/stockflow/pull/214) · [추천 설정 저장](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/recommendation/service/ItemReorderSettingService.java) · [만료·환불 동시성 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/inventory/InventoryApiIntegrationTest.java#L1951)

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="case-withdrawal-scope"></a>

### 🧭 같은 이메일로 재가입한 점주에게 예전 점포도 따라갈까?

> [**life-random**](../contributions/life-random.md) 회원 탈퇴 제안과 [초기 구현](https://github.com/heebaek200/stockflow/commit/25ff9a4f102fc05dbe6c367f6608042e307508b3) · [팀의 검토와 DB 실험 #286](https://github.com/heebaek200/stockflow/issues/286) · 미채택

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

수동 테스트에서 제가 제안한 다음 세 가지도 팀에서 검토하고 기존 동작을 유지했습니다. [팀의 피드백 분류 기준](#case-feedback-triage)과 각 결정의 근거를 함께 남겼습니다.

| 제안 | 팀에서 보류한 이유 |
|---|---|
| [거래처·품목의 아이콘과 색상 선택](https://github.com/heebaek200/stockflow/issues/231#issuecomment-7929894409) | 등록과 수정, 선택값 저장, 관련 화면 전체에 같은 표시를 적용하는 범위에 비해 식별 개선 효과가 작았습니다. |
| [추천 이력 오래된 순 정렬](https://github.com/heebaek200/stockflow/issues/236#issuecomment-7929965437) | 기존 기간·품목 검색으로 과거 이력을 찾을 수 있었습니다. 정렬을 추가하려면 서버가 검색 결과 전체를 정렬한 뒤 페이지를 나누는 조건까지 검증해야 했습니다. |
| [점원 로그인 ID의 허용 문자 제한](https://github.com/heebaek200/stockflow/issues/248#issuecomment-7938119243) | 한글 ID로 인한 사용 문제가 확인되지 않았습니다. 허용 범위를 바꾸면 기존 계정의 로그인 호환성과 신규 등록 안내를 함께 관리해야 했습니다. |

[↑ life-random의 사례](#toc-life-random) · [전체 목차](#case-index)

<a id="member-yunah111111"></a>

## 💳 yunah111111 · 결제·재고 화면·공통 API

[개인 기여](../contributions/yunah111111.md) · [팀원별 목차](#case-index) · [사례 목록](#toc-yunah111111)

**🛠️ 트러블슈팅 · 8건**

<a id="case-notification-read-switch"></a>

### 🛠️ B점으로 이동했는데 알림은 왜 미열람일까?

> [**yunah111111**](../contributions/yunah111111.md) [다른 점포에서만 발생한 증상 #244](https://github.com/heebaek200/stockflow/issues/244#issuecomment-8023383533) · [알림 제목으로 이동할 때 자동 읽음 #285](https://github.com/heebaek200/stockflow/pull/285)

점주는 A점의 품목 화면에서 B점의 재고 부족 알림을 누를 수 있습니다. 알림 제목을 눌러 B점까지 이동했는데 다시 패널을 열면 같은 알림이 미열람으로 남았습니다. 목록을 열기만 한 경우에는 미열람이 맞지만, 제목을 눌러 내용을 확인한 경우는 달라야 했습니다.

기존 [개별 읽음 API](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/docs/api-design.md#L2021)를 호출하는 위치만으로는 문제를 찾기 어려웠습니다. 실제 `App`의 점포 접근 검사에 모의 API를 연결하고 대상 점포만 바꿔 비교했습니다.

| 수정 전 | 점포 접근 조회 | 읽음 PATCH | 미열람 수 |
|---|---|---|---|
| A점에서 A점 알림 선택 | 성공 | 전송 | 1 → 0 |
| A점에서 B점 알림 선택 | 성공 | 미전송 | 1 → 1 |

점포 선택이 먼저 바뀌면서 기존 화면에서 보내려던 요청이 취소됐습니다. [헤더 알림](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/src/components/layout/HeaderNotifications.jsx)에서 **대상 점포 접근 확인 → 미열람이면 읽음 처리 → 점포 선택과 이동** 순으로 바꿨습니다. 이미 읽었다면 요청을 생략하고 저장에 실패하면 기존 미열람 수를 유지합니다.

[회귀 테스트](https://github.com/heebaek200/stockflow/blob/f5b8c1f6cffda1b684b4591b05cc09f2d99209c7/frontend/test/headerNotifications.test.js)에서는 다른 점포 알림의 읽음 처리와 이용권 알림의 결제 화면 이동을 확인했습니다. 도중에 다른 탭에서 점포를 바꾸면 이전 이동을 중단합니다. 패널을 닫아 이동이 취소돼도 이미 성공한 읽음 처리는 배지에 반영하고, 패널을 다시 열어 최신 수를 받았다면 뒤늦은 응답을 무시합니다.

[수정과 검증](https://github.com/heebaek200/stockflow/pull/285#issuecomment-8025030537) · [리뷰 확인](https://github.com/heebaek200/stockflow/pull/285#pullrequestreview-6492890133) · [life-random의 패널 닫기 처리](#case-notification-navigation) · [a67286268-oss의 전체 읽음 범위](#case-notification-read-scope)

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="case-payment-history"></a>

### 🛠️ 결제 내역 100건을 표시하는 데 SQL이 532회 실행된 이유

> [**yunah111111**](../contributions/yunah111111.md) 일괄 조회 구현·개발 DB 측정 [#155](https://github.com/heebaek200/stockflow/pull/155) · [heebaek200](../contributions/heebaek200.md) 측정 데이터·환불 검증 조건 리뷰

점주가 결제 내역을 열면 각 결제에 연결된 이용권과 환불 결과, 지금 환불할 수 있는지를 함께 보여 줍니다. 같은 점주의 최신 이용권은 한 번만 확인해도 되는데, 화면에 결제가 늘어날수록 같은 질문을 DB에 반복하고 있었습니다.

#### 🔎 한 페이지 안에서 반복되던 조회

[`GET /api/payments`의 조회 방식](https://github.com/heebaek200/stockflow/issues/136)을 살펴보니 결제 목록을 읽은 뒤 각 행을 만들 때마다 이용권과 환불 상태를 다시 읽었습니다. 승인된 결제에는 진행 중이거나 성공한 환불이 있는지, 가장 최근의 미환불 이용권인지 확인하는 조회까지 붙었습니다. 결제 상태에 따라 한 행을 처리하는 데 드는 SQL 횟수도 달랐습니다.

처음에는 개발 DB에 결제가 1건 또는 3건만 있어 큰 페이지의 비용을 판단하기 어려웠습니다. [리뷰에서 제안한 테스트 데이터](https://github.com/heebaek200/stockflow/pull/155#issuecomment-7580455338)는 결제 100건에 승인·실패·미확정을 섞고, 이용권과 성공·실패 환불 이력을 포함했습니다. 결제사에 실제 주문을 반복할 필요 없이 여러 상태를 비교할 수 있는 구성입니다.

#### 🧩 페이지를 먼저 정하고, 그 안에서만 연관 정보를 모았습니다

결제 한 건에 환불 시도가 여러 번 있을 수 있습니다. 환불 이력까지 한 번에 조인하면 결제 한 건이 여러 행으로 늘어나 페이지 경계가 흐려집니다. [목록 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/billing/service/PaymentService.java)의 `list()`에서 결제 자체의 순서와 페이지를 먼저 확정했습니다.

| 필요한 정보 | 조회 범위 | 응답을 만드는 방법 |
|---|---|---|
| 결제 목록과 총건수 | 로그인한 점주의 요청 페이지 | 요청 시각과 결제 ID 내림차순을 유지합니다. |
| 이용권 | 페이지의 결제 ID 전체 | 한 번에 읽은 뒤 결제 ID로 찾습니다. |
| 환불 이력 | 같은 결제 ID 전체 | 결제별로 최신 확정 결과와 성공·처리 중인 시도의 유무를 각각 보관합니다. |
| 최신 미환불 이용권 | 점주 전체 | 환불 자격을 따질 결제가 있는 페이지에서만 한 번 조회합니다. |

예를 들어 이전 환불이 실패했고 다음 시도가 처리 중이라면 최근에 확정된 결과는 여전히 실패입니다. 그래도 새 환불 버튼을 열면 안 됩니다. 그래서 **표시할 환불 결과**와 **새 환불 가능 여부**를 분리했습니다. 다른 탭에서 추가 결제를 할 수 있으므로 실제 신청 시점에는 [서버에서 자격을 다시 확인](#case-refund-confirmation)합니다.

#### 📈 같은 크기의 페이지에서 무엇이 달라졌나

[PR #155 하단의 리뷰 반영 후 추가 측정](https://github.com/heebaek200/stockflow/pull/155)에서 개발 환경의 요청별 SQL 로그와 응답 시간을 비교했습니다.

| 조회 건수 | 변경 전 SQL | 변경 후 SQL | 변경 전 응답 | 변경 후 응답 |
|---:|---:|---:|---:|---:|
| 1건 · 미확정 | 4회 | 4회 | 187.39ms | 184.56ms |
| 20건 | 108회 | 5회 | 194.08ms | 193.96ms |
| 50건 | 267회 | 5회 | 293.35ms | 188.08ms |
| 100건 | 532회 | **5회** | 534.72ms | 192.25ms |

20건에서는 SQL이 103회 줄어도 응답 시간 차이는 0.12ms에 그쳤습니다. 이 측정이 보여 주는 핵심은 **20·50·100건으로 페이지가 커져도 SQL 횟수가 같았다는 점**입니다. 미확정 결제만 있는 경우에는 자격 조회를 건너뜁니다. 모든 요청이 항상 5회이거나 운영 환경에서도 같은 속도가 나온다고 볼 수는 없습니다.

#### 🧪 다시 확인하는 방법

1. 격리된 개발 DB에서 같은 점주와 결제 이력을 유지하고 변경 전후에 `GET /api/payments?page=0&size=20`을 호출합니다. 크기를 50과 100으로 바꿔 요청별 SQL 횟수, 응답의 결제 ID 순서와 총건수를 비교합니다.
2. [결제 목록 단위 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/billing/service/PaymentServiceTest.java)에서 두 결제의 ID를 묶어 조회하고 단건 조회를 반복하지 않는지 확인합니다. 이 테스트는 저장소 호출을 검사하므로 위 SQL 실측과 구분합니다.
3. 같은 승인 결제와 이용권을 유지한 채 환불 결과만 바꿉니다. 성공 이력이 있으면 `refundable=false`, 실패 이력만 있고 자격이 남아 있으면 `true`입니다. 이용권 자체를 빼면 두 경우 모두 거절되어 회귀를 놓칠 수 있습니다.

저장소 루트에서 `.\gradlew.bat test --tests "*PaymentServiceTest"`로 확인할 수 있습니다. [측정 조건을 보완한 리뷰](https://github.com/heebaek200/stockflow/pull/155#pullrequestreview-6294712181) · [12월 11일 작업 기록](https://github.com/heebaek200/stockflow/discussions/162#discussioncomment-20312005)

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="case-stocktake-resubmit"></a>

### 🛠️ 실사 수량을 지우고 다시 저장하자 재고가 0개가 됐습니다

> [**yunah111111**](../contributions/yunah111111.md) 실사 재저장 검증 수정 [#185](https://github.com/heebaek200/stockflow/pull/185) · [a67286268-oss](../contributions/a67286268-oss.md) 실사 API 구현 [#142](https://github.com/heebaek200/stockflow/pull/142) · [heebaek200](../contributions/heebaek200.md) 재고 수동 검증 [#237](https://github.com/heebaek200/stockflow/pull/237)

실물을 세는 동안 판매가 일어나면 장부가 바뀝니다. StockFlow는 이때 저장을 멈추고 최신 재고와 변동 내역을 보여 줍니다. 문제는 이 보호 절차를 거친 뒤 수량을 다시 입력하려고 칸을 비웠을 때 생겼습니다. 화면이 **입력하지 않은 값**을 **직접 센 수량 0개**로 바꿔 보냈습니다.

#### 🔄 두 사용자가 같은 품목을 다루면

[실제 API 연동 중 재현한 기록](https://github.com/heebaek200/stockflow/pull/185#issuecomment-7727944063)에서 점주와 다른 사용자가 같은 점포의 품목을 열었습니다.

| 순서 | 동작 | 장부에 남은 재고 |
|---|---|---:|
| 1 | 현재고 10개를 보고 실물 수량 7개를 입력합니다. | 10개 |
| 2 | 다른 사용자가 같은 품목 2개를 판매합니다. | 8개 |
| 3 | 첫 사용자가 실사를 저장합니다. 서버가 `409 STOCKTAKE_STALE`로 충돌을 알립니다. | 8개 |
| 4 | 입력했던 7을 지우고 빈칸 상태로 **최신 재고 확인 후 다시 저장**을 누릅니다. | **0개** |

마지막 단계의 기대 결과는 수량을 입력하라는 안내와 재고 8개 유지였습니다. 실제로는 아래 본문이 전송됐고, 서버는 `201`을 반환하며 실사 이력에도 0개를 기록했습니다.

```json
{ "itemId": 2, "countedQuantity": 0, "expectedVersion": 2 }
```

#### 🔍 첫 저장에서 막힌 입력이 재저장에서는 통과한 이유

첫 저장 버튼에는 빈칸을 막는 조건이 있었습니다. 충돌 안내의 재저장 버튼은 폼 밖에 있는 일반 버튼이어서 입력란의 `required`와 `pattern` 검사도 거치지 않았습니다. 그 상태에서 [당시 숫자 변환 코드](https://github.com/heebaek200/stockflow/blob/e8bf9a53e6c3bfca78f5524b9074adc8984be5b7/frontend/src/api/inventoryJson.js#L15-L19)가 `Number('')`를 실행하면 결과는 0입니다.

서버에 도착한 요청은 최신 버전과 유효한 정수 0을 담고 있었습니다. [실사 API](https://github.com/heebaek200/stockflow/pull/142)에서 0을 거절하면 매장에 실제로 재고가 하나도 없는 날을 기록할 수 없습니다. 입력 의도를 구분할 수 있는 시점은 숫자로 변환하기 전이었습니다.

#### 🛠️ 두 버튼이 같은 저장 검사를 거치도록 했습니다

[실사 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/inventory/StocktakesPage.jsx)의 `saveStocktake()`가 요청을 만들기 전에 [수량 검증 함수](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/inventory/stocktakeForm.js)를 호출합니다. 공백을 제거한 뒤 필수 입력과 0 이상 64비트 정수 범위를 확인합니다. 충돌 중 일반 제출이나 Enter 키로 확인 절차를 건너뛰는 경로도 막았습니다.

충돌이 반복되면 **저장할 때는 최신 버전**을 쓰고, **변동을 조회할 때는 최초 실사 시작 버전**을 유지합니다. 그래야 사용자가 처음 수량을 센 뒤 일어난 출고를 빠짐없이 확인할 수 있습니다.

#### 🧪 빈칸과 숫자 0을 나눠 재검증했습니다

[화면 회귀 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/inventoryStocktakeScreen.test.js)는 모의 API에서 원두 10g이 8g으로 바뀌는 상황을 만들고, 최초 제출부터 실사 저장 요청의 본문과 횟수를 수집합니다.

| 409 이후 입력 | 누적 저장 요청 | 확인한 결과 |
|---|---:|---|
| 입력값을 지움 | 1회 | 첫 요청 뒤 추가 전송이 없고 수량 입력 안내가 표시됩니다. |
| 직접 `0` 입력 | 2회 | 두 번째 요청에 `countedQuantity: 0`, `expectedVersion: 2`가 담기고 화면에 0g이 표시됩니다. |

`frontend`에서 `node --test test/inventoryStocktakeScreen.test.js`를 실행하면 이 두 경로와 연속 충돌을 확인할 수 있습니다. 실제 API의 수정 전 요청은 위 재현 기록에, 수정 후 두 입력의 비교는 자동 테스트에 남아 있습니다.

별도의 [재고 수동 검증](https://github.com/heebaek200/stockflow/pull/237)에서는 장부 100g에서 2g이 출고된 뒤 실측값 97g을 다시 확인했습니다. 실사 조정은 최신 장부 98g에서 1g만 차감했습니다. [이슈 #47](https://github.com/heebaek200/stockflow/issues/47) · [수정과 최종 리뷰](https://github.com/heebaek200/stockflow/pull/185#pullrequestreview-6347375905)

[life-random의 오류 안내 개선 #275](https://github.com/heebaek200/stockflow/pull/275)에서는 같은 실사 충돌을 문의할 때 사용할 `traceId`도 보존했습니다. 화면 회귀 테스트에서 수량을 수정해도 충돌이 해소되기 전에는 문의용 상세가 남고, 다음 충돌에서는 새 ID로 바뀌는지 확인했습니다.

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="case-sale-response-order"></a>

### 🛠️ 판매 32번을 열었는데 31번의 금액이 나타났습니다

> [**yunah111111**](../contributions/yunah111111.md) 거래 전환·비동기 처리 [#172](https://github.com/heebaek200/stockflow/pull/172) [#220](https://github.com/heebaek200/stockflow/pull/220) · 응답 순서를 바꾼 화면 회귀 테스트

판매를 정정할 때는 화면 제목, 수량, 금액과 저장 대상이 모두 같은 거래를 가리켜야 합니다. 거래를 빠르게 바꾸자 제목은 새 거래로 바뀌었지만 늦게 도착한 응답이 이전 거래의 값을 채웠습니다. 사용자가 수량만 고쳐도 다른 거래의 금액이 함께 전송될 수 있었습니다.

#### ⏱️ 응답 순서를 바꿔서 재현한 두 경로

모의 API에 판매 31번은 2개·2,000원, 32번은 5개·7,500원으로 준비하고 31번 응답을 지연시켰습니다.

| 시점 | 상세 재조회가 늦을 때 | 정정 성공 응답이 늦을 때 |
|---|---|---|
| 31번에서 시작 | 정정 실패 후 **최신 상태 다시 조회**를 누릅니다. | 정정을 제출한 뒤 성공 응답을 보류합니다. |
| 32번으로 전환 | 상세 화면에 5개와 7,500원이 표시됩니다. | 30개·45,000원과 사유를 입력합니다. 재고 부족으로 거절되어 입력과 오류가 남습니다. |
| 31번 응답 도착 | 제목은 32번이지만 수량과 금액은 2개·2,000원으로 바뀝니다. | 32번의 값이 5개·7,500원으로 초기화되고 사유와 오류가 사라집니다. |

[첫 재현](https://github.com/heebaek200/stockflow/pull/172#issuecomment-7692611151)에서는 수량만 3개로 고치자 32번 정정 요청에 31번 금액인 2,000원이 실렸습니다. 모의 API에서 확인한 잘못된 요청입니다. 조회 처리를 고친 뒤 [저장 응답 지연을 따로 실험](https://github.com/heebaek200/stockflow/pull/172#issuecomment-7721251586)해 두 번째 경로도 발견했습니다.

#### 🎯 응답이 바꿔도 되는 화면 상태를 구분했습니다

[판매·출고 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/inventory/StockDeductionPage.jsx)에서 조회와 저장은 화면에 반영하는 조건이 달랐습니다.

1. **상세 재조회**는 시작할 때 선택한 거래 ID와 요청 순번을 기억합니다. 응답을 받을 때 두 값이 모두 일치해야 상세를 갱신합니다. 같은 거래를 연속으로 다시 조회하면 거래 ID만으로는 오래된 요청을 걸러낼 수 없습니다.
2. **정정·취소 성공**은 저장을 시작한 거래가 여전히 선택돼 있을 때만 상세 폼을 갱신합니다. 다른 거래를 보는 동안에도 목록에는 이미 처리한 정정 결과가 필요하므로 이력은 다시 읽습니다.
3. **현재고**는 품목 ID와 재고 버전으로 판단합니다. 거래가 서로 달라도 같은 품목을 팔 수 있습니다. 반대로 늦게 도착한 사과 판매 응답이 배 판매 상세에 새 재고 항목을 추가해서도 안 됩니다.

이후 [공통 조회 처리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/async/createLatestRequest.js)에도 이전 조회 취소와 요청 순번 검사를 함께 적용했습니다. 뒤늦은 성공뿐 아니라 오류나 로딩 종료도 현재 조회에만 반영합니다. 한 화면의 조회를 중단하더라도 다른 요청이 공유하는 인증 갱신과 이미 제출한 저장은 이어져야 합니다. [공통화 PR #220](https://github.com/heebaek200/stockflow/pull/220) · [느린 연결에서의 화면 전환 확인](https://github.com/heebaek200/stockflow/discussions/217#discussioncomment-20510353)

#### 🧪 응답을 늦게 보내도 지켜야 하는 값

[화면 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/inventoryAdjustmentScreen.test.js)는 31번 저장 응답을 보류하고, 32번이 `409 INSUFFICIENT_STOCK`을 받은 뒤에 31번 성공 응답을 돌려줍니다. 우연히 네트워크가 느려질 때까지 기다릴 필요가 없습니다.

- 32번의 정정 수량 30개, 금액 45,000원, 정정 사유와 재고 부족 안내가 그대로 남았습니다.
- 수집한 요청 본문에는 31번이 3개·3,000원, 32번이 30개·45,000원으로 각각 기록됐습니다.
- 별도 테스트에서는 취소로 복원된 최신 재고가 과거 판매 응답으로 되돌아가지 않고, 다른 품목의 재고가 현재 상세에 추가되지 않았습니다.

`frontend`에서 `node --test test/inventoryAdjustmentScreen.test.js`로 재검증할 수 있습니다. [이슈 #45](https://github.com/heebaek200/stockflow/issues/45) · [거래 전환 수정과 재고 버전 검토](https://github.com/heebaek200/stockflow/pull/172#issuecomment-7722453662) · [최종 반영 내역](https://github.com/heebaek200/stockflow/pull/172)

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="case-prepare-key"></a>

### 🛠️ 결제사를 바꿨다가 돌아오면 첫 결제의 요청 키가 사라졌습니다

> [**yunah111111**](../contributions/yunah111111.md) 결제 시도별 요청 키 보존 [#125](https://github.com/heebaek200/stockflow/pull/125) · 브라우저에서 결제사 전환 검증

점주가 카카오페이로 구매를 준비하다가 토스페이를 확인하고 다시 카카오페이로 돌아왔습니다. 직전 결제 정보 한 건만 보관하면 첫 결제의 준비 응답을 받지 못했을 때 같은 요청을 이어 갈 단서가 사라집니다. 그렇다고 결제사가 다른데 같은 키를 보내면 서버가 준비 요청을 거절합니다.

탭의 세션 저장소에 **점주 계정과 결제사 조합별로 준비 요청 키**를 보관했습니다. 다시 선택한 결제사의 미확정 요청이 있으면 이전 키를 사용합니다. 서버에서 승인 또는 실패가 확정된 결제의 정보만 지우고 다른 결제사에서 진행 중인 요청은 남깁니다.

리뷰에서는 결제사를 전환한 뒤 기존 요청 키가 유지되는지, 결과가 미확정이면 안내를 유지하고 목록과 상세를 다시 확인할 수 있는지 점검했습니다. 확인한 범위는 브라우저에서 구매 시도를 구분하는 동작입니다. 결제사의 승인 검증과 이용권 지급은 [서버의 결제 확정 절차](#case-payment-verification)에서 다룹니다.

[결제 화면 #68](https://github.com/heebaek200/stockflow/issues/68) · [수정과 확인 #125](https://github.com/heebaek200/stockflow/pull/125#issuecomment-7510253030) · [요청 키 저장 및 정리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/billing/BillingPage.jsx)

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="case-session-notice-routing"></a>

### 🛠️ 로그아웃 뒤 잘못 입력한 주소까지 로그인 화면으로 이동했습니다

> [**yunah111111**](../contributions/yunah111111.md) 경로별 로그인 안내 구현 [#213](https://github.com/heebaek200/stockflow/pull/213) · 두 탭의 만료·재로그인 검증

로그아웃한 브라우저에는 이전 로그인 기록이 남습니다. 기존 라우팅에서는 이 상태로 공개 화면 이외의 주소를 열면 등록되지 않은 주소까지 로그인으로 이동했습니다. 사용자는 주소를 잘못 입력했는지, 로그인하면 열리는 화면인지 구별하기 어려웠습니다.

로그인이 필요한 경로인지 먼저 판별해 미등록 주소에는 404를 표시했습니다. 로그인 화면으로 돌아왔을 때도 이전 로그인 기록만 보고 만료를 안내하지 않도록 종료 사유를 저장했습니다. 사용 중인 세션의 갱신이 인증 실패로 끝난 경우에만 만료 메시지를 표시했습니다.

첫 방문에 갱신 쿠키가 없거나 직접 로그아웃한 경우에는 만료 안내가 없었습니다. 두 탭이 공유하는 로그인에서 갱신이 실패하면 양쪽에 안내가 나타났고, 한쪽에서 다시 로그인하면 두 탭 모두 새 계정으로 전환되며 안내가 사라졌습니다.

[라우팅 개선 #213](https://github.com/heebaek200/stockflow/pull/213) · [경로 판별](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/app/App.jsx) · [로그아웃 후 404 검증](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/handoverBoard.test.js) · [두 탭의 만료 안내 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/session.test.js)

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="case-board-endpoint"></a>

### 🛠️ 점포 인수인계를 열었는데 점주 게시판 목록을 요청했습니다

> [**yunah111111**](../contributions/yunah111111.md) 공통 API 호출 경로 수정 [#203](https://github.com/heebaek200/stockflow/pull/203) · 게시판별 요청 대상과 취소 검증

점주 전체 게시판과 점포별 인수인계는 목록·검색·페이지 이동 화면을 공유합니다. HTTP 요청 처리를 공통화한 뒤 인수인계 화면에서 점주 전체 게시판의 목록 함수를 호출하는 문제가 드러났습니다. 공통 화면이 정상적으로 그려져도 실제 요청 대상은 틀릴 수 있었습니다.

**목록을 읽는 함수는 현재 게시판에서 가져오도록** 고쳤습니다. 공통 화면은 검색어와 페이지 조건을 조립하고, 게시판별 API가 점포 ID가 필요한 경로인지 결정합니다. 화면을 떠날 때 진행 중인 조회도 함께 중단하도록 취소 신호를 같은 함수로 전달했습니다.

점주와 점원으로 각각 인수인계 목록을 열어 해당 점포 경로로 요청하는지 확인했습니다. 화면 이탈 시 조회 취소와 점포를 바꾼 후 늦게 도착한 목록이 남지 않는지도 대조했습니다. 확인된 문제는 화면의 API 선택 오류였습니다.

[공통화 #137](https://github.com/heebaek200/stockflow/issues/137) · [검토 의견 #203](https://github.com/heebaek200/stockflow/pull/203#issuecomment-7792889865) · [재검토 결과](https://github.com/heebaek200/stockflow/pull/203#pullrequestreview-6385967864) · [목록 함수](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/board/OwnerBoardPage.jsx) · [인수인계 화면 검증](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/handoverBoard.test.js)

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="case-entitlement-during-edit"></a>

### 🛠️ 폼을 열 때는 유효했던 이용권이 저장 직전에 만료됐다면?

> [**yunah111111**](../contributions/yunah111111.md) [만료 안내 #247](https://github.com/heebaek200/stockflow/issues/247) · [여러 업무 화면의 수정과 수동 검증 #271](https://github.com/heebaek200/stockflow/pull/271)

점주가 품목 상세 창에 초기 재고를 입력하는 사이 이용권이 만료됐습니다. 화면에 진입할 때는 편집할 수 있었지만 저장 요청이 거절됐습니다. 처음에는 업무 화면에 공통 안내를 연결해도 상세 창 안에 들어가면 안내가 가려졌고, 일부 폼에는 다시 저장할 수 있는 버튼이 남았습니다.

[수정한 화면을 다시 검토](https://github.com/heebaek200/stockflow/pull/271#issuecomment-8017259128)하면서 초기 재고 등록, 판매·실입고 정정과 취소에서 이 문제가 남아 있음을 확인했습니다. 저장이 거절된 위치에서 서버의 사유를 보존하고, 사용자에게 가능한 다음 행동을 안내했습니다.

| 서버 응답과 확인 결과 | 화면의 다음 동작 |
|---|---|
| 점주에게 이용권 필요 응답, 계정 재조회로 만료 확인 | 만료 사유와 결제·환불 이동 링크 표시 |
| 점원의 소속 점포에 유효한 이용권이 없음 | 점주에게 이용권 확인을 요청하도록 안내 |
| 계정 상태를 다시 확인할 수 없음 | 만료로 단정하지 않고 확인할 수 없다는 안내 표시 |
| 일반 접근 거절 | 권한 안내 표시. 결제를 유도하지 않음 |

[회귀 시험](https://github.com/heebaek200/stockflow/pull/271#issuecomment-8018586758)은 이용권이 유효할 때 폼을 연 뒤 저장 시점에만 만료 응답을 돌려줬습니다. **작성값과 문의 ID가 남고, 같은 화면에서 추가 저장은 차단**되는지 확인했습니다. 수동 시험에서는 만료된 점주와 제한된 점원, 대시보드 권한이 없는 점원을 바꿔 가며 확인하고 유효한 점주로 새 품목을 저장했습니다.

[최종 확인](https://github.com/heebaek200/stockflow/pull/271#pullrequestreview-6490308560) 뒤 a67286268-oss가 붙인 [수량 비교](#case-quantity-warning)와 [추천에서 발주로 이동](#case-recommendation-order-draft)에서도 저장보다 먼저 권한이 거절될 수 있었습니다. 두 경로에서 같은 안내와 재제출 차단을 검증했습니다.

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

**🧭 기술적 의사 결정 · 5건**

<a id="case-refund-confirmation"></a>

### 🧭 환불 응답이 끊겼을 때 이용권을 언제 되돌릴까?

> [**yunah111111**](../contributions/yunah111111.md) 환불 서버·화면 구현 [#129](https://github.com/heebaek200/stockflow/pull/129) [#132](https://github.com/heebaek200/stockflow/pull/132) · [heebaek200](../contributions/heebaek200.md) 다중 탭 경합 리뷰 · [life-random](../contributions/life-random.md) 시연 환경 환불 확인 [#240](https://github.com/heebaek200/stockflow/pull/240)

점주가 이용권을 30일 연장한 뒤 그 연장분을 환불했습니다. 결제사에서 취소를 접수한 순간 브라우저 연결이 끊기면 점주는 결과를 알 수 없습니다. 이때 이용권을 먼저 줄이면 아직 취소되지 않은 결제의 권리를 잃고, 새 환불을 받으면 앞선 시도와 중복될 수 있습니다.

**기존 환불 시도를 추적하고, 결제사에서 전액 취소가 확인된 시점에만 이용권 기간을 다시 계산하기로 했습니다.**

#### ⏳ 새로 신청하는 시점과 결과를 확인하는 시점

[환불 정책](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/business-rules.md#이용권-결제와-환불)에서 순서와 기한은 서로 다른 시각을 기준으로 합니다. 예를 들어 오늘 결제한 연장분은 다음 달에 시작될 수 있습니다.

| 판단할 내용 | 기준과 이유 |
|---|---|
| 어느 이용권을 환불할 수 있나 | 아직 환불하지 않은 이용권 중 **시작 시각이 가장 늦은 건**부터 전액 환불합니다. 앞선 기간을 먼저 빼면 뒤에 이어진 연장분의 시작 시각도 다시 정해야 합니다. |
| 새 신청을 언제까지 받나 | **획득 시각**부터 24시간이 되는 순간까지 허용합니다. 결제 목록을 띄운 뒤 다른 탭에서 연장할 수 있어 신청 시점에 자격을 다시 검사합니다. |
| 24시간 안에 접수했지만 응답이 늦으면 | 같은 결제와 요청 키로 기존 시도를 먼저 찾습니다. 이미 접수한 결과를 확인할 때 기한이 지났다는 이유로 재확인을 차단하지 않습니다. |

#### 🔁 응답이 오지 않아도 같은 환불을 찾는 방법

[환불 접수 처리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/billing/service/PaymentTransactions.java)에서 점주와 결제 행을 잠근 뒤 기존 요청 키를 확인합니다. 새 요청만 자격을 검사해 처리 중으로 기록합니다. 한 점주의 결제나 환불이 아직 처리 중이면 다른 신규 신청은 제한합니다.

[결제사 응답 처리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/billing/service/PaymentService.java)에서는 새 시도에만 취소 요청을 보냅니다. 응답을 잃거나 같은 요청 키로 재확인하면 결제사에서 기존 결제의 취소 이력을 조회합니다. 취소 ID가 있으면 그 ID로, 첫 응답을 잃어 ID가 없으면 취소 사유에 담은 해당 시도의 식별값으로 대조합니다.

| 결제사에서 확인된 내용 | 이용권과 다음 동작 |
|---|---|
| 같은 시도의 취소 성공, 결제 상태 `CANCELLED`, 취소액과 결제액 일치 | 환불을 성공으로 확정합니다. [기간 조회](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/billing/repository/EntitlementRepository.java)에서 성공한 환불의 이용권을 제외하므로 이전 결제 기록은 그대로 남습니다. |
| 해당 환불의 실패 확정 | 이용권을 유지합니다. 자격이 남아 있으면 새 키로 다시 신청할 수 있습니다. |
| 통신 오류, 처리 중 또는 취소 결과를 특정할 수 없음 | 이용권을 유지하고 기존 키로 결과를 다시 확인합니다. 확인 전까지 새 결제와 환불이 제한되는 불편이 남습니다. |

#### 🪟 다른 탭에서 먼저 확인을 마쳤을 때

브라우저를 다시 열어도 같은 환불을 찾도록 계정·결제별 요청 키를 저장했습니다. [리뷰에서 지적된 경쟁 조건](https://github.com/heebaek200/stockflow/pull/132#issuecomment-7539651102)을 반영해 [Web Locks API로 저장 순서를 제어](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/billing/refundAttemptStorage.js)하고, 늦은 응답은 자신이 사용한 키가 그대로 남아 있을 때만 상태를 갱신하거나 지우도록 했습니다.

한 가지 경우가 더 있었습니다. 탭 A에서 **같은 환불 결과 다시 확인**을 누른 뒤 잠금을 기다리는 동안 탭 B가 확인을 마치고 키를 지울 수 있습니다. [재확인 경로](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/billing/BillingPage.jsx)의 `processRefund()`는 이 경우 새 키를 발급하지 않고 결제 상세와 목록만 다시 읽습니다. [재리뷰](https://github.com/heebaek200/stockflow/pull/132#issuecomment-7543784615) · [최종 확인](https://github.com/heebaek200/stockflow/pull/132#pullrequestreview-6256522464)

#### 🧪 어떤 환경에서 무엇을 검증했나

- [서버 단위 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/billing/service/PaymentTransactionsTest.java)에서 정확히 24시간인 신청은 허용하고, 기한을 넘기거나 더 최근의 이용권이 있으면 거절했습니다. [결제사 대역 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/billing/service/PaymentServiceTest.java)는 같은 미확정 환불을 다시 요청해도 취소 요청을 반복하지 않는지 확인합니다.
- [두 탭을 모사한 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/refundAttemptStorage.test.js)는 동시에 시작한 두 작업이 같은 키를 쓰고 늦은 응답이 새 키를 바꾸지 않는지 검사합니다. 재확인 직전에 키가 사라지는 분기는 위 최종 리뷰에서 확인했습니다.
- [life-random의 데모 검증](https://github.com/heebaek200/stockflow/pull/240)에서 토스페이 연장분 환불 후 최종 만료 시각이 **2027년 2월 20일 09시 45분 → 1월 21일 09시 45분**으로 돌아왔습니다. [BILLING-06](../qa/billing.md)은 화면에서 관찰한 결과입니다. 데모에서는 DB 행과 응답 유실, 24시간 경계까지 확인하지 않았습니다.

데모 화면에서 만료일이 한 번 줄어든 사실만으로는 결제사에 보낸 요청 횟수를 알 수 없습니다. 같은 키로 미확정 환불을 재확인하는 테스트에서는 결제사 대역의 `cancelPayment` 추가 호출이 **0회**인지 검사합니다.

저장소 루트에서 `.\gradlew.bat test --tests "*PaymentTransactionsTest" --tests "*PaymentServiceTest"`를, `frontend`에서 `node --test test/refundAttemptStorage.test.js`를 실행하면 실결제 없이 위 단위 테스트를 확인할 수 있습니다. [서버 구현 #129](https://github.com/heebaek200/stockflow/pull/129) · [화면 구현 #132](https://github.com/heebaek200/stockflow/pull/132)

[결제 목록의 상태 표시](https://github.com/heebaek200/stockflow/pull/283)도 정리했습니다. 환불한 건은 목록에 **환불 완료**를 먼저 표시하고, 상세에는 최초 승인과 환불 정보를 함께 남겼습니다. 상태 표시 테스트에서 같은 결제를 두 화면으로 확인했습니다.

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="case-payment-verification"></a>

### 🧭 결제창이 닫힌 뒤 어떤 근거로 이용권을 지급할까?

> [**yunah111111**](../contributions/yunah111111.md) 결제 검증·이용권 지급 [#116](https://github.com/heebaek200/stockflow/pull/116) · [life-random](../contributions/life-random.md) 결제 수단별 시연 검증 [#240](https://github.com/heebaek200/stockflow/pull/240)

이용권 구매 중 결제사에서는 승인이 끝났지만 점주가 브라우저를 닫아 응답을 받지 못할 수 있습니다. 이때 새 주문을 열면 같은 구매를 반복할 위험이 있습니다. 반대로 브라우저가 성공을 알렸다는 이유만으로 이용권을 지급하면 실제 승인 금액과 준비한 주문이 일치하는지 확인할 수 없습니다.

**결제창에서 돌아오면 서버에 결과 확인을 요청하고, 서버가 기존 주문과 PortOne 조회 결과를 대조한 뒤 이용권을 지급하기로 했습니다.**

#### 🧭 테스트 채널에서 발견한 판단의 한계

[카카오페이·토스페이 기술 검증](../technical-validation/payment-sandbox.md)에서는 사용자가 결제창을 취소하는 과정에서도 `FAILED`가 나타났습니다. 이 관찰만으로 결제사가 승인을 거절했다고 해석할 수 없었습니다. [채널 검증과 연동 방식 결정](https://github.com/heebaek200/stockflow/pull/53#issuecomment-7367776634)을 거쳐 두 결제 수단에 PortOne V2의 결제 조회 절차를 공통으로 사용했습니다.

기술 검증 샘플은 활성 이용권이 있으면 추가 결제를 막았습니다. StockFlow에는 [연장 규칙](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/business-rules.md#이용권-결제와-환불)이 있으므로 이미 결제한 주문을 다시 확인하는 동작과 같은 점주가 새로 구매하는 동작을 구별해야 했습니다.

#### 🔐 같은 주문은 한 번만, 새 주문은 기존 기간에 이어서

| 단계 | 적용한 처리 | 지키려는 조건 |
|---|---|---|
| 주문 준비 | 점주와 요청 키로 기존 결제를 찾습니다. 키를 재사용하면서 결제사를 바꾸면 거절합니다. 새 주문의 금액은 서버가 9,900원으로 정합니다. | 준비 응답을 받지 못해도 기존 구매를 찾을 수 있습니다. |
| 결과 확인 | [결제 화면](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/billing/BillingPage.jsx)이 StockFlow 내부 결제 ID를 보냅니다. 서버는 해당 점주의 주문에 저장된 PortOne 결제 ID로 조회합니다. | 브라우저가 보낸 금액이나 다른 주문 ID로 지급할 수 없습니다. |
| 승인 검증 | [결제 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/billing/service/PaymentService.java)가 주문 식별자·상점·채널·통화·금액을 대조하고 `PAID`를 확인합니다. | 준비 정보가 다르면 지급을 거절합니다. 결과를 확정할 수 없으면 `PENDING`을 유지합니다. |
| 내부 확정 | [승인 트랜잭션](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/billing/service/PaymentTransactions.java)이 점주와 결제 행을 잠그고 상태를 다시 확인합니다. 승인 기록과 이용권 부여를 함께 저장합니다. | 두 요청이 같은 승인을 확인해도 먼저 확정된 결과를 재사용합니다. |

결제사 응답을 기다리는 동안 점주와 결제 행을 계속 잠그면 다른 탭의 요청까지 대기합니다. [외부 조회와 내부 확정을 분리](https://github.com/heebaek200/stockflow/pull/116#issuecomment-7504604631)하고, 기다리는 사이 다른 요청이 결제를 끝냈을 수 있으므로 확정 직전에 다시 검사합니다. 신규 구매라면 [이용권 서비스](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/java/com/stockflow/stockflow/billing/service/EntitlementService.java)가 남은 기간의 끝에서 30일을 연장합니다.

#### 🪟 확인 도중 화면을 닫았다면

[복구 절차를 정한 설계 변경](https://github.com/heebaek200/stockflow/pull/100)을 [결제 화면](https://github.com/heebaek200/stockflow/pull/125)에 연결했습니다. 점주가 다시 접속해 결제 내역에서 처리 중인 주문의 **결과 다시 확인**을 누르면 같은 내부 결제 ID로 `POST /api/payments/{paymentId}/approve`를 호출합니다.

- 유효한 승인 결과를 찾으면 지급을 마칩니다. 이미 확정된 주문이면 저장된 결과를 돌려줍니다.
- 조회가 지연되거나 승인 여부를 모르면 `503 PAYMENT_RESULT_UNCONFIRMED`로 재확인을 안내합니다. 이전 주문을 확인하기 전까지 새 결제와 환불을 제한합니다.
- 외부 승인을 확인했지만 내부 저장에 실패한 경우에는 문의를 안내합니다. 점주에게 다시 결제하도록 유도하지 않습니다.

[현재 복구 방식](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/docs/api-design.md#테스트-결제와-환불)은 사용자가 다시 방문해 확인하는 경로를 사용합니다. 웹훅이나 주기적인 조회가 없어 사용자가 돌아오지 않으면 결과 반영이 늦어질 수 있습니다.

#### 🧪 지급 횟수와 연장 기간을 각각 확인했습니다

1. **주문 정보 대조** — 저장소 루트에서 `.\gradlew.bat test --tests "*PaymentServiceTest" --tests "*PaymentTransactionsTest"`를 실행합니다. [결제사 대역](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/billing/service/PaymentServiceTest.java)으로 금액·주문·채널 불일치와 통신 지연, 승인 성공을 나눠 확인합니다. [트랜잭션 단위 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/billing/service/PaymentTransactionsTest.java)는 이미 확정한 결제에 이용권을 다시 부여하지 않는지 검사합니다.
2. **같은 주문에 대한 동시 요청** — [전용 CI 환경의 통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/billing/service/PaymentTransactionsConcurrencyIntegrationTest.java)는 동일한 준비 요청 8건을 동시에 보낸 뒤 같은 결제의 승인도 8건 동시에 실행합니다. 준비된 결제 1건과 이용권 1건이 남는지 검사합니다. 이 테스트는 내부 저장 단계의 동시성을 다룹니다.
3. **다른 주문으로 연장** — [데모 화면 검증 BILLING-02](../qa/billing.md)에서 카카오페이 첫 결제의 만료 시각은 2027년 1월 21일 09시 45분, 토스페이 추가 결제 뒤에는 2월 20일 09시 45분이었습니다. 데모에서는 두 결제 수단의 승인·사용자 취소를 확인했고, 실제 승인 거절은 재현하지 못해 로컬 대역으로 검증했습니다.

[결제 기술 검증 #53](https://github.com/heebaek200/stockflow/pull/53) · [서버 구현 #116](https://github.com/heebaek200/stockflow/pull/116) · [환불 뒤 이용권 처리](#case-refund-confirmation)

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="case-receipt-cancel-rejection"></a>

### 🧭 입고 취소가 거절됐을 때 어떤 숫자와 입력을 남길까?

> [**yunah111111**](../contributions/yunah111111.md) 정정·취소 화면 구현 [#172](https://github.com/heebaek200/stockflow/pull/172) · 취소 거절 후 수량과 입력값 대조

원두 10g을 입고한 뒤 일부를 사용해 현재고가 3g만 남았습니다. 입고 전체 취소를 누르면 서버가 `409 INSUFFICIENT_STOCK`을 반환합니다. 화면에서 유효 입고량을 미리 0g으로 바꾸면 취소가 완료된 것처럼 보이고, 상세를 처음부터 다시 열면 점주가 적은 취소 사유가 사라집니다.

입고 상세에서 최초 수량과 유효 수량을 구분하고 서버가 취소를 확정했을 때만 취소 상태를 표시했습니다. 재고 부족으로 거절되면 사유를 보존한 채 최신 상태를 다시 조회할 수 있게 했습니다. 수량 정정 권한을 받은 점원에게는 품목별 정정만 제공하고 전체 취소는 점주에게만 열었습니다.

화면 테스트에서 거절 후 재조회해도 **현재고 3g·유효 입고량 10g**과 입력한 사유가 유지됐습니다. 취소에 성공한 별도 사례에서는 최초 수량 10g이 남고 유효 수량만 0g으로 바뀌었습니다.

[정정·취소 화면 #172](https://github.com/heebaek200/stockflow/pull/172) · [실입고 상세](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/pages/receipts/ReceiptHistory.jsx) · [역할별 정정·취소 및 거절 후 재조회 검증](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/inventoryReceiptAdjustmentScreen.test.js)

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="case-shared-refresh-cancellation"></a>

### 🧭 한 화면의 조회를 취소할 때 다른 화면의 인증 갱신을 지키는 법

> [**yunah111111**](../contributions/yunah111111.md) 공통 HTTP 요청과 취소 처리 [#203](https://github.com/heebaek200/stockflow/pull/203) [#220](https://github.com/heebaek200/stockflow/pull/220) · 동시 조회 중 한 요청만 취소하는 시험

시즌 목록과 일별 소비 마감 상태를 함께 조회하던 중 두 요청이 모두 인증 만료 응답을 받았습니다. 이때 점주가 시즌 화면을 떠나면 해당 조회는 중단해도 마감 상태 조회에는 새 토큰이 필요합니다. 첫 요청의 취소 신호를 공용 갱신에 연결하면 다른 조회까지 실패할 수 있습니다.

취소 신호는 각 업무 요청에 전달하고 여러 요청이 함께 기다리는 인증 갱신은 계속 진행했습니다. 갱신 결과를 받은 뒤 각 요청이 아직 유효한지 다시 검사했습니다. 취소된 조회에는 `REQUEST_ABORTED`를 돌려주고, 살아 있는 조회만 새 토큰으로 재시도했습니다.

모의 API 테스트에서 두 조회가 `401`을 받은 뒤 갱신 응답을 보류하고 시즌 조회만 취소했습니다. 갱신 호출은 **1회**였고, 시즌 조회는 취소로 끝났으며 소비 마감 조회는 미마감 상태를 정상적으로 받았습니다.

[공통 HTTP 처리 #203](https://github.com/heebaek200/stockflow/pull/203) · [조회 취소 적용 #220](https://github.com/heebaek200/stockflow/pull/220) · [세션 요청 처리](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/auth/session.js) · [공유 갱신 경합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/recommendationSettings.test.js)

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="case-invalid-api-response"></a>

### 🧭 HTTP 200으로 받은 응답도 화면에 표시하기 전에 검사한 이유

> [**yunah111111**](../contributions/yunah111111.md) 공통 응답 검증 [#203](https://github.com/heebaek200/stockflow/pull/203) · 비정상 JSON·HTML과 빈 응답을 구분하는 테스트

여러 화면의 API 처리를 합치면서 HTTP 요청 성공과 화면에 쓸 수 있는 응답을 구분했습니다. `200`으로 JSON 배열이 오면 공통 응답에서 기대하는 `data`가 없습니다. 반대로 로그아웃처럼 성공한 요청의 본문이 비어 있거나 `data`에 명시적으로 `null`이 들어오는 경우는 정상입니다.

공통 HTTP 모듈에서 빈 성공 응답을 먼저 처리한 뒤, 본문이 있으면 콘텐츠 유형과 JSON 구조를 확인했습니다. 오류 응답은 코드·메시지와 필드 오류 목록의 형식을 검사했습니다. 계약을 벗어난 본문은 화면으로 전달하지 않고 `INVALID_RESPONSE`와 공통 안내를 반환했습니다.

테스트에서 빈 `202`와 `204`, `data`가 `null`인 성공 응답은 허용했습니다. 최상위 배열, 깨진 JSON, HTML 오류 페이지는 거절했고 응답에 넣어 둔 내부 진단 문자열이 사용자 안내에 섞이지 않는지도 검사했습니다.

[공통 API 클라이언트 #203](https://github.com/heebaek200/stockflow/pull/203) · [응답 검사 구현](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/src/api/http.js) · [정상·비정상 응답 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/frontend/test/http.test.js)

[↑ yunah111111의 사례](#toc-yunah111111) · [전체 목차](#case-index)

<a id="점주-전체-게시판-트러블슈팅"></a>

## 📎 점주 전체 게시판 트러블슈팅 원자료

[구현 #175](https://github.com/heebaek200/stockflow/issues/175) · [팀 사례 #90](https://github.com/heebaek200/stockflow/issues/90) · [측정 명세](../qa/board-performance.md)

| 사례 | 확인할 근거 |
|---|---|
| [정렬 개선 후에도 API가 느리고 인덱스 추가로 퇴행](#board-regression) | [기존 쿼리 비교표](#board-before), [실행 계획](evidence/before-plans.csv) |
| [네이티브 프로젝션 전환 후 UTC 작성일시 오차](#case-board-utc) | [수정 전후 ID와 시각](evidence/utc.json) |
| [조회 분리 후 인덱스 재선정](#board-result) | [개선 쿼리 비교표](#board-after), [실행 계획](evidence/after-plans.csv) |

[재현 명령과 교차 리뷰 기록](#board-reproduce)

<a id="증빙-읽는-법"></a>

### 🔬 증빙 읽는 법

- [실제 SQL](evidence/queries.json)은 최초와 최종 목록·COUNT의 바인딩 결과와 최종 작성자 조회를 담는다. 접두 검색은 포함 검색의 제목 패턴만 바꾼 SQL 대조군이다.
- [표본](evidence/samples.csv)은 목록·COUNT·API의 측정 순서, 소요 시간, Performance Schema 검사 행 수와 서버 시간을 추린 자료다. `original`은 최초 기준이다. `before-`는 JOIN을 사용한 이전 쿼리, `after-`는 개선 쿼리다. 1·2·3은 누적 단계이며 `before-final1`은 중간 결론, `after-final123`은 최종 반복이다. `all/kim/lee/contains/prefix`는 전체·김하늘·이서준·제목 포함·접두이고 p 뒤 숫자는 페이지다.
- [요청별 SELECT](evidence/calls.csv)는 최초와 개선 쿼리 단계의 연결별 SELECT 횟수 및 API 내부 COUNT 서버 시간을 기록한다. [변동성](evidence/variability.csv)은 API별 편차와 단계 전후 호스트 여유 메모리를 보여준다.
- [환경과 지문](evidence/environment.json)에는 단계별 실제 인덱스, 앱 JAR 해시, 가상 데이터 지문과 응답 data 전체의 정규화 해시가 있다. 응답 해시는 Python `json.dumps(responses, sort_keys=True)`의 UTF-8 바이트 기준이다.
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

[단계별 전체 표](#board-before) · [후보 1의 SQL별 측정값](evidence/samples.csv) · [COUNT 계획](evidence/before-plans.csv)

후보 1은 목록에서 20건을 찾고 멈췄다. COUNT에는 작성자 JOIN이 남아 활성 글 27만 건마다 작성자 PK를 조회했다. 같은 API 요청 안의 COUNT 서버 시간 중앙값은 약 624ms였다. 후보 1에 owner_id가 없어 인덱스만으로 JOIN 값을 얻지 못한다. 추가 행 접근의 기여도는 별도 I/O 추적이 없어 확정할 수 없다. 서로 다른 표본의 중앙값을 합산하지 않았다.

#### 🔎 후보 2를 추가하자 전체 목록이 더 느려진 이유

[전체 목록 실행 계획](evidence/before-plans.csv)에서 작성자 901명을 먼저 읽고 후보 2를 901회 탐색했다. 작성자당 예상 9.55행과 실제 평균 300행의 차이가 크다. 작성자별 결과를 합치면서 27만 건에 대한 정렬이 필요해졌다. 동명이인 검색은 두 작성자만 탐색해 빨랐다. [제목 포함 검색](evidence/before-plans.csv)에서도 후보 2가 선택됐다. 후보 3은 선택되지 않았다. 당시 옵티마이저 추적이 없어 탈락한 경로의 정확한 비용은 알 수 없다.

#### 🔎 대응과 재검증

전체·제목·작성자 검색의 COUNT와 목록을 분리했다. 전체와 제목은 게시글만 조회한다. 작성자 검색은 이름이 정확히 일치하는 모든 ID를 먼저 구한다. 페이지 확정 후 작성자명을 일괄 조회한다. [실제 SQL과 바인딩](evidence/queries.json)에서 JOIN 제거를 확인할 수 있다.

COUNT 이후 다른 연결이 작성자명과 제목을 바꾸고 글을 추가하는 시점에 조회를 멈춰 검증했다. 같은 REPEATABLE_READ 요청은 기존 이름·제목과 1건을 유지했고 다음 요청은 바뀐 이름·제목 및 새 글까지 2건을 읽었다. [통합 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/OwnerBoardApiIntegrationTest.java)

이 과정에서 발견한 [작성일시 오류](#case-board-utc)를 먼저 수정했다. [최종 결과](#board-result)에서 전체 첫 페이지 API는 46.05ms였다.

[↑ 게시판 원자료](#점주-전체-게시판-트러블슈팅) · [전체 목차](#case-index)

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

[전체 목록·COUNT·API 중앙값과 p95](#board-after) · [실행 계획과 loops](evidence/after-plans.csv) · [요청별 SQL](evidence/calls.csv) · [최종 원시 표본](evidence/samples.csv)

#### 🔎 채택 근거와 남은 비용

- **brd1**(deleted_at, created_at, id). 전체 첫 페이지 목록은 신규 기준 224.42ms에서 후보 1 적용 후 3.12ms, 최종 1.02ms였다. 정렬 없이 역순 20행으로 끝난다. 1000페이지는 OFFSET 때문에 20,020행을 읽는다.
- **brd2**(owner_id, deleted_at, created_at, id). 김하늘 첫 페이지 API가 후보 1에서 122.2ms, 후보 2 추가 후 13.9ms, 최종 13.58ms였다. [동명이인 2명의 540행](evidence/after-plans.csv)은 통합 정렬한다. 전체 첫 페이지 [COUNT](evidence/after-plans.csv)는 37.48ms다. 스킵 스캔의 Performance Schema 검사 행은 0으로 기록됐으나 실제 실행 계획은 270,000행 × 1회다. API 검사 행 합계에도 같은 과소 집계가 있다.
- **brd3**(deleted_at, title). 제목 포함 첫 페이지 COUNT는 후보 1+2에서 395.56ms, 후보 3 추가 후 54.19ms, 최종 54.35ms였다. [교대%](evidence/after-plans.csv)는 제목 범위 27,000행, [%교대%](evidence/after-plans.csv)는 선행 와일드카드로 제목 범위를 만들지 못해 활성 270,000행을 커버링 인덱스에서 검사한다. 제목 목록은 brd1을 선택한다. 접두 대조군 1000페이지는 198,762행을 읽어 신규 기준 185.0ms에서 최종 225.2ms로 악화됐다. 접두 대조군은 API가 없다.

[초기 퇴행](#board-regression)을 유발했던 작성자 우선 JOIN은 사라졌다. 다만 후보 2 추가 시 제목 포함 1000페이지 API가 473.5ms에서 536.2ms로 증가했다. 세 후보 조합에서 187.6ms, 최종 반복에서 188.84ms로 개선됐다. 8개 API 모두 두 번의 세 후보 조합에서 신규 기준보다 중앙값과 p95가 낮았다.

#### 🔎 적용 범위

[신규 DB](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/resources/db/schema.sql)는 FK 지원 인덱스를 명시한다. 기존 DB는 [V007](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/resources/db/migration/V007__owner_board.sql) 이후 [V008](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/resources/db/migration/V008__owner_post_indexes.sql)을 한 번 적용한다. MySQL 8.4.13에서 brd2 추가 시 자동 FK 인덱스가 대체되는 경우를 재현했다. 같은 이름으로 RENAME을 함께 명시해 기존 단일 열 인덱스를 보존했다. [신규·기존 DB 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/OwnerBoardSchemaIntegrationTest.java)는 최종 인덱스 이름과 열 순서, 기존 글 보존을 검사한다. 측정 전용 DB처럼 후보가 이미 있는 DB에는 V008을 중복 실행하지 않는다.

#### 🔎 한계

[호스트와 변동성](evidence/variability.csv)에서 단계 전후 여유 메모리는 0.92~1.57GiB였다. 이전 앱도 실행 중이었고 캐시와 호스트 부하를 통제하지 못했다. 동명이인 첫 페이지 중앙값은 동일 조합 12.1 → 20.1ms, 최종 변동계수 43.07%였다. 이상값은 유지했다. 단일 클라이언트의 고정된 분포에서 얻은 결과이며 동시 부하, 쓰기 처리량, 인덱스 유지·저장 비용, 실제 배포 DDL 시간과 잠금 영향은 측정하지 않았다. 운영 DB에 적용하지 않았다.

[↑ 게시판 원자료](#점주-전체-게시판-트러블슈팅) · [전체 목차](#case-index)

<a id="board-reproduce"></a>

### 🧪 재현 절차와 교차 리뷰

[사례 목록](#case-index) · [측정 명세](../qa/board-performance.md) · [수집기](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/scripts/board-performance/query_perf.py)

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

측정 당시 기반 커밋은 `01f1be7b7c99b6487f341cfde0fafbd9cbcb73ba`이며 게시판은 당시 미커밋 상태였다. 현재 PR은 최종 인덱스 정의까지 포함한다. 아래 절차는 같은 데이터와 개선 쿼리를 재현한다. 과거 JAR는 배포하지 않는다. 최초 병목의 SQL은 [original](evidence/queries.json)에서 같은 조건의 문장을 골라 EXPLAIN과 EXPLAIN ANALYZE로 대조한다. 이전 API 시간은 저장된 표본으로 검산한다.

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

Amazon Corretto 21.0.13.1, Python 3.12.14, MySQL 8.4.13(2 CPU, 2GiB, 버퍼 풀 512MiB)에서 시드 167로 별도 데이터를 생성했다. 가상 점주 901명, 글 300,000건 중 논리 삭제 30,000건, 활성 270,000건이었다. 활성 글은 김하늘 27,000건, 이서준 동명이인 합계 540건, 제목 접두 27,000건, 제목 포함 54,000건이었다. 게시글 SHA-256 지문이 [제출 자료](evidence/environment.json)와 일치했다.

| 사례 | 독립 확인 결과 |
|---|---|
| [초기 병목과 퇴행](#board-regression) | 최초 전체 목록은 30만 행을 스캔하고 정렬했다. 후보 1을 적용한 기존 COUNT는 작성자 PK를 27만 회 조회했다. 후보 2를 추가한 기존 목록은 작성자 901명부터 탐색한 뒤 정렬했다. |
| [UTC 작성일시](#case-board-utc) | 수정된 API 8개 조건의 공개 필드, 글 순서, 전체 건수와 작성일시 160건을 대조했다. 전체 응답 지문이 일치했다. |
| [최종 인덱스](#board-result) | 전체 첫 페이지는 brd1 역방향 20행, 전체 COUNT는 brd2 스킵 스캔 27만 행이었다. 제목 COUNT는 brd3에서 접두 패턴으로 27,000행을 범위 조회했고 포함 패턴으로 활성 270,000행을 검사했다. |

제목 COUNT는 독립 환경에서 반복 측정했다. 포함 검색이 처음에는 brd1을 선택한 경우도 있었으나 통계 갱신과 예열을 포함한 두 차례 재검증에서는 모두 brd3를 선택했다. 검토자는 선행 와일드카드의 범위 검색 제한과 최종 인덱스 선정 근거가 타당하다고 판단했다.

##### 🔍 제출 표본으로 검산한 항목

검토자는 [samples.csv](evidence/samples.csv)의 9,800개 표본을 280개 그룹으로 나누고 그룹별 예열 5회를 제외한 30회의 중앙값과 p95를 다시 계산했다. 모든 그룹이 [기존 쿼리 비교표](#board-before)와 [개선 쿼리 비교표](#board-after)의 해당 값과 일치했다. 모든 인덱스 단계의 SQL·API 소요 시간을 독립 환경에서 다시 측정한 것은 아니다.

##### 🔍 리뷰 지적 사항과 작성자 수정 후 확인

| 지적 | 검토 커밋에서 재현된 문제 | 수정과 재확인 |
|---|---|---|
| P2 페이지 번호 상한 | 글·댓글 목록 모두 size=1에서 21,474,837과 Long.MAX_VALUE에 200을 반환했다. | 게시판 두 목록에 고정 상한을 적용했다. size 1과 100 각각에서 21,474,836은 200과 빈 목록, -1·21,474,837·Long.MAX_VALUE는 400과 VALIDATION_FAILED, page, OUT_OF_RANGE를 확인했다. |
| P3 말머리 코드 | 기본 콜레이션에서 free, Free, Frée가 CHECK를 통과했다. | category에 utf8mb4_0900_bin을 적용했다. Hibernate 생성 DB, 신규 스키마, V007·V008 이후 V009를 적용한 DB에서 QUESTION·INFO·FREE 저장 성공과 free·Free·Frée·UNKNOWN 거절을 확인했다. |

수정 후 작성자가 [API 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/OwnerBoardApiIntegrationTest.java) 2건과 [스키마 테스트](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/test/java/com/stockflow/stockflow/board/OwnerBoardSchemaIntegrationTest.java) 1건을 실행해 모두 통과했다. [V009](https://github.com/heebaek200/stockflow/blob/50ddb60af9910dfd8fe81e804981432d3a4b5e03/src/main/resources/db/migration/V009__owner_post_category_collation.sql)는 기존 행도 다시 검사한다. 격리 DB에 위반 값 free를 넣은 경우 적용에 실패하고 원래 값이 보존됐다. 기존 검증 전용 DB의 말머리 위반은 읽기 전용 확인 결과 0건이었다.

[↑ 게시판 원자료](#점주-전체-게시판-트러블슈팅) · [전체 목차](#case-index)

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

[↑ 게시판 원자료](#점주-전체-게시판-트러블슈팅) · [전체 목차](#case-index)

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

[↑ 게시판 원자료](#점주-전체-게시판-트러블슈팅) · [전체 목차](#case-index)
