<a id="case-index"></a>

# 🧰 StockFlow 트러블슈팅과 기술적 의사 결정

**트러블슈팅 50건 · 기술적 의사 결정 32건**　|　[서비스 소개와 포트폴리오](../index.md) · [팀 사례 #90](https://github.com/heebaek200/stockflow/issues/90) · [설계 결정 기록](../decision-log.md)

## ⭐ 팀원별 대표 사례

| 개인 포트폴리오 | 🛠️ 트러블슈팅 · 🧭 기술적 의사 결정 |
| :--- | :--- |
| [**heebaek200**](../contributions/heebaek200.md#member-heebaek200)<br>[19건 목차](#toc-heebaek200) | 🛠️ [점포와 점원의 명세가 뒤바뀌다](../contributions/heebaek200.md#case-pagination-contract)<br>🧭 [이용권 개발 중 점원 인증을 어디까지 끝낼까?](../contributions/heebaek200.md#case-dependency-management) |
| [**JinwooLeeDev**](../contributions/JinwooLeeDev.md#member-jinwooleedev)<br>[14건 목차](#toc-jinwooleedev) | 🛠️ [인덱스를 추가하자 오히려 느려진 게시판](../contributions/JinwooLeeDev.md#case-board-query-plan)<br>🧭 [다른 서버의 점원 로그인은 언제 끊을까?](../contributions/JinwooLeeDev.md#case-staff-token-version) |
| [**a67286268-oss**](../contributions/a67286268-oss.md#member-a67286268-oss)<br>[19건 목차](#toc-a67286268-oss) | 🛠️ [응답이 끊긴 입고와 새 배송 구분](../contributions/a67286268-oss.md#case-receipt-retry)<br>🧭 [판매 12개와 13개 사이에서 바뀌는 경고](../contributions/a67286268-oss.md#case-quantity-warning) |
| [**life-random**](../contributions/life-random.md#member-life-random)<br>[15건 목차](#toc-life-random) | 🛠️ [동시 조회를 막은 DB 연결 대기](../contributions/life-random.md#case-authorization-pool)<br>🧭 [3D 로딩 중 첫 방향키를 누른다면?](../contributions/life-random.md#case-store-selection) |
| [**yunah111111**](../contributions/yunah111111.md#member-yunah111111)<br>[15건 목차](#toc-yunah111111) | 🛠️ [승인 완료 뒤 결제가 사라진 이유](../contributions/yunah111111.md#case-approval-refresh)<br>🧭 [환불 응답이 끊기면 이용권을 언제 되돌릴까?](../contributions/yunah111111.md#case-refund-confirmation) |

## 🗂️ 팀원별 전체 사례

<a id="toc-heebaek200"></a>
<a id="member-heebaek200"></a>

### 📐 [heebaek200 · 19건](../contributions/heebaek200.md#toc-heebaek200) · 설계·팀 운영·배포

| 🛠️ 트러블슈팅 · 12건 | 🧭 기술적 의사 결정 · 7건 |
| :--- | :--- |
| <a id="case-pagination-contract"></a>[페이지 상한이 엉뚱한 명세에 들어간 이유](../contributions/heebaek200.md#case-pagination-contract)<br>목록 API 11개의 규칙을 통일하고 15개 API에 적용할 범위를 정했습니다. | <a id="case-dependency-management"></a>[선행 이슈와 병렬 개발의 종료 조건](../contributions/heebaek200.md#case-dependency-management)<br>인증을 먼저 병합하고 실제 이용권 검증 뒤에 이슈를 닫았습니다. |
| •&nbsp;<a id="case-recommendation-handoff"></a>[후속 작업 네 건이 걸린 추천 이력 인수](../contributions/heebaek200.md#case-recommendation-handoff)<br>•&nbsp;<a id="case-wiki-onboarding"></a>[첫날 위키와 달라진 개발 환경](../contributions/heebaek200.md#case-wiki-onboarding)<br>•&nbsp;<a id="case-board-moderation"></a>[퇴사한 점원이 쓴 글의 관리 권한](../contributions/heebaek200.md#case-board-moderation)<br>•&nbsp;<a id="case-store-create-uncertain"></a>[등록 성공을 확정할 수 없는 201과 408](../contributions/heebaek200.md#case-store-create-uncertain)<br>•&nbsp;<a id="case-account-identity"></a>[토큰 갱신 직후 401과 동일 ID 재사용](../contributions/heebaek200.md#case-account-identity)<br>•&nbsp;<a id="case-store-switch"></a>[판매 확인 중 다른 탭의 점포 전환](../contributions/heebaek200.md#case-store-switch)<br>•&nbsp;<a id="case-seed-ledger"></a>[과거 버전으로 되돌아간 재고 검출](../contributions/heebaek200.md#case-seed-ledger)<br>•&nbsp;<a id="case-rds-check"></a>[RDS에서만 기동을 막은 CHECK 제약](../contributions/heebaek200.md#case-rds-check)<br>•&nbsp;<a id="case-redis-timeout"></a>[Redis 장애 시 60초 걸리던 인증 응답](../contributions/heebaek200.md#case-redis-timeout)<br>•&nbsp;<a id="case-alb-recovery"></a>[ALB 복귀 실패와 이전 이미지 복원](../contributions/heebaek200.md#case-alb-recovery)<br>•&nbsp;<a id="case-deployment-preflight"></a>[서버 교체를 막은 두 가지 사전 검사](../contributions/heebaek200.md#case-deployment-preflight) | •&nbsp;<a id="case-foundation-delivery"></a>[기술 검증과 공통 기반 구현 병행](../contributions/heebaek200.md#case-foundation-delivery)<br>•&nbsp;<a id="case-qa-handoff"></a>[재고가 맞아도 동시 판매 검증을 보류한 이유](../contributions/heebaek200.md#case-qa-handoff)<br>•&nbsp;<a id="case-feedback-triage"></a>[재고 부족 경계값과 QA 피드백 분류](../contributions/heebaek200.md#case-feedback-triage)<br>•&nbsp;<a id="case-store-deletion"></a>[빈 점포의 삭제 조건과 이력 보존](../contributions/heebaek200.md#case-store-deletion)<br>•&nbsp;<a id="case-alb-rollout"></a>[ALB 로드 밸런싱과 무중단 순차 배포](../contributions/heebaek200.md#case-alb-rollout)<br>•&nbsp;<a id="case-billing-qa-handoff"></a>[복구 검증과 결제 화면 개선을 나눈 기준](../contributions/heebaek200.md#case-billing-qa-handoff) |

[heebaek200의 대표 성과](../contributions/heebaek200.md#highlights) · [담당 영역과 구현](../contributions/heebaek200.md#implementation) · [↑ 팀원별 대표 사례](#case-index)

<a id="toc-jinwooleedev"></a>
<a id="member-jinwooleedev"></a>

### 📊 [JinwooLeeDev · 14건](../contributions/JinwooLeeDev.md#toc-jinwooleedev) · 인증·발주·분석·게시판·다국어

| 🛠️ 트러블슈팅 · 8건 | 🧭 기술적 의사 결정 · 6건 |
| :--- | :--- |
| <a id="case-board-query-plan"></a>[인덱스를 추가하자 더 느려진 게시판](../contributions/JinwooLeeDev.md#case-board-query-plan)<br>30만 건을 단일 클라이언트로 조회해 첫 페이지 중앙값을 측정했습니다. 쿼리와 인덱스를 차례로 바꿔 964.33 → 365.80 → 46.05ms로 줄였습니다. | <a id="case-staff-token-version"></a>[다른 서버에 남은 점원 로그인 무효화](../contributions/JinwooLeeDev.md#case-staff-token-version)<br>비밀번호 변경 시 이전 로그인을 무효화하고, 권한 변경 시 해당 업무만 제한했습니다. |
| •&nbsp;<a id="case-board-utc"></a>[조회 방식 변경 뒤 9시간 밀린 작성 시각](../contributions/JinwooLeeDev.md#case-board-utc)<br>•&nbsp;<a id="case-handover-access"></a>[다른 점포 접근 거절 뒤 사라진 복귀 메뉴](../contributions/JinwooLeeDev.md#case-handover-access)<br>•&nbsp;<a id="case-item-lock-order"></a>[다품목 발주와 실입고의 교착](../contributions/JinwooLeeDev.md#case-item-lock-order)<br>•&nbsp;<a id="case-order-batch"></a>[발주 20건 조회에 SQL 45회](../contributions/JinwooLeeDev.md#case-order-batch)<br>•&nbsp;<a id="case-order-unit-snapshot"></a>[단위가 없는 과거 발주 수량 복원](../contributions/JinwooLeeDev.md#case-order-unit-snapshot)<br>•&nbsp;<a id="case-backdated-turnover"></a>[소급 입고와 과거 회전율 재계산](../contributions/JinwooLeeDev.md#case-backdated-turnover)<br>•&nbsp;<a id="case-settings-refresh"></a>[35일로 저장한 추천 설정이 28일로 바뀐 이유](../contributions/JinwooLeeDev.md#case-settings-refresh) | •&nbsp;<a id="case-session-renewal"></a>[다른 탭의 인증 갱신과 이전 요청의 실패](../contributions/JinwooLeeDev.md#case-session-renewal)<br>•&nbsp;<a id="case-social-identity"></a>[같은 이메일을 쓰는 세 계정의 분리](../contributions/JinwooLeeDev.md#case-social-identity)<br>•&nbsp;<a id="case-recommendation-unit-refresh"></a>[추천 산정 중 바뀐 단위와 이력 중복 방지](../contributions/JinwooLeeDev.md#case-recommendation-unit-refresh)<br>•&nbsp;<a id="case-translation-validation"></a>[다국어 사전 검증과 번역 실패 후 재개](../contributions/JinwooLeeDev.md#case-translation-validation)<br>•&nbsp;<a id="case-translation-budget"></a>[두 서버의 번역 호출과 추천 예산 분리](../contributions/JinwooLeeDev.md#case-translation-budget) |

📎 <a id="점주-전체-게시판-트러블슈팅"></a>[게시판 성능 측정 원자료](../contributions/JinwooLeeDev.md#점주-전체-게시판-트러블슈팅) · <a id="증빙-읽는-법"></a>[증빙 읽는 법](../contributions/JinwooLeeDev.md#증빙-읽는-법) · <a id="board-regression"></a>[성능 퇴행](../contributions/JinwooLeeDev.md#board-regression) · <a id="board-result"></a>[최종 결과](../contributions/JinwooLeeDev.md#board-result) · <a id="board-reproduce"></a>[재현과 교차 리뷰](../contributions/JinwooLeeDev.md#board-reproduce) · <a id="board-before"></a>[기존 쿼리](../contributions/JinwooLeeDev.md#board-before) · <a id="board-after"></a>[개선 쿼리](../contributions/JinwooLeeDev.md#board-after)

[JinwooLeeDev의 대표 성과](../contributions/JinwooLeeDev.md#highlights) · [담당 영역과 구현](../contributions/JinwooLeeDev.md#implementation) · [↑ 팀원별 대표 사례](#case-index)

<a id="toc-a67286268-oss"></a>
<a id="member-a67286268-oss"></a>

### 📦 [a67286268-oss · 19건](../contributions/a67286268-oss.md#toc-a67286268-oss) · 재고·추천 AI·알림·결제 검증

| 🛠️ 트러블슈팅 · 11건 | 🧭 기술적 의사 결정 · 8건 |
| :--- | :--- |
| <a id="case-receipt-retry"></a>[같은 배송의 재전송과 새 입고 구분](../contributions/a67286268-oss.md#case-receipt-retry)<br>브라우저에서 같은 요청을 다시 보내도 입고와 재고 변동은 한 건씩 남았습니다. | <a id="case-quantity-warning"></a>[수량 경고와 재고 부족 거절의 경계](../contributions/a67286268-oss.md#case-quantity-warning)<br>최근 중앙값으로 입력 실수를 경고하고, 실제 저장 시점에는 다른 사람이 먼저 판매한 수량까지 반영해 차감을 판단합니다. |
| •&nbsp;<a id="case-receipt-cancellation"></a>[전량 취소한 입고와 추천 근거](../contributions/a67286268-oss.md#case-receipt-cancellation)<br>•&nbsp;<a id="case-midnight-demand"></a>[자정에 12개에서 0개로 달라진 발주량](../contributions/a67286268-oss.md#case-midnight-demand)<br>•&nbsp;<a id="case-calendar-boundary"></a>[공휴일 자료 범위를 넘는 유통기한](../contributions/a67286268-oss.md#case-calendar-boundary)<br>•&nbsp;<a id="case-ai-circuit-breaker"></a>[Gemini 연속 장애와 서킷 브레이커](../contributions/a67286268-oss.md#case-ai-circuit-breaker)<br>•&nbsp;<a id="case-ai-json-validation"></a>[JSON 검증과 권장량 24개 보존](../contributions/a67286268-oss.md#case-ai-json-validation)<br>•&nbsp;<a id="case-ai-store-isolation"></a>[한 매장의 AI 호출 독점 방지](../contributions/a67286268-oss.md#case-ai-store-isolation)<br>•&nbsp;<a id="case-ai-late-success"></a>[늦은 성공과 복구 확인 요청 구분](../contributions/a67286268-oss.md#case-ai-late-success)<br>•&nbsp;<a id="case-initial-stock-version"></a>[초기 재고 입력을 다시 연 과거 응답](../contributions/a67286268-oss.md#case-initial-stock-version)<br>•&nbsp;<a id="case-staff-create"></a>[점원 생성 성공 후 목록 갱신 실패](../contributions/a67286268-oss.md#case-staff-create)<br>•&nbsp;<a id="case-payment-rollback"></a>[승인 후 저장 실패와 이용권 한 번 지급 검증](../contributions/a67286268-oss.md#case-payment-rollback) | •&nbsp;<a id="case-negative-stock-scope"></a>[음수 판매 제안과 실사로 보정하는 기준](../contributions/a67286268-oss.md#case-negative-stock-scope)<br>•&nbsp;<a id="case-ai-explanation"></a>[발주량 계산과 AI 설명의 책임 분리](../contributions/a67286268-oss.md#case-ai-explanation)<br>•&nbsp;<a id="case-recommendation-order-draft"></a>[한 품목의 추천을 발주 초안으로 옮기는 조건](../contributions/a67286268-oss.md#case-recommendation-order-draft)<br>•&nbsp;<a id="case-schema-versions"></a>[두 서버 동시 기동과 DB 제약 적용](../contributions/a67286268-oss.md#case-schema-versions)<br>•&nbsp;<a id="case-sale-revision-delta"></a>[판매 정정 뒤 취소할 때 복원할 수량](../contributions/a67286268-oss.md#case-sale-revision-delta)<br>•&nbsp;<a id="case-notification-read-scope"></a>[여러 점포 알림의 전체 읽음 범위](../contributions/a67286268-oss.md#case-notification-read-scope)<br>•&nbsp;<a id="case-request-validation-contract"></a>[공통 입력 검사와 업무별 오류 응답](../contributions/a67286268-oss.md#case-request-validation-contract) |

[a67286268-oss의 대표 성과](../contributions/a67286268-oss.md#highlights) · [담당 영역과 구현](../contributions/a67286268-oss.md#implementation) · [↑ 팀원별 대표 사례](#case-index)

<a id="toc-life-random"></a>
<a id="member-life-random"></a>

### 🏪 [life-random · 15건](../contributions/life-random.md#toc-life-random) · 점포 운영·공통 인가·알림

| 🛠️ 트러블슈팅 · 10건 | 🧭 기술적 의사 결정 · 5건 |
| :--- | :--- |
| <a id="case-authorization-pool"></a>[동시 조회 20건 중 18건이 실패한 이유](../contributions/life-random.md#case-authorization-pool)<br>연결 5개를 유지한 채 인가 시점을 바꿔 동시 조회 20건 중 실패를 18건에서 0건으로 줄였습니다. | <a id="case-store-selection"></a>[3D 로딩 중 첫 방향키와 선택 유지](../contributions/life-random.md#case-store-selection)<br>장면이 뜨기 전에 고른 점포를 카드와 모델이 함께 표시합니다. |
| •&nbsp;<a id="case-reminder-deadlock"></a>[한 점포의 출고가 막은 다음 점포 재알림](../contributions/life-random.md#case-reminder-deadlock)<br>•&nbsp;<a id="case-cross-store-lock"></a>[서로 다른 점포의 출고와 빈 인덱스의 교착](../contributions/life-random.md#case-cross-store-lock)<br>•&nbsp;<a id="case-ci-scheduling"></a>[CI에서 삭제한 알림을 되살린 예약 작업](../contributions/life-random.md#case-ci-scheduling)<br>•&nbsp;<a id="case-store-create"></a>[등록 성공 뒤 다시 눌리는 점포 등록 버튼](../contributions/life-random.md#case-store-create)<br>•&nbsp;<a id="case-owner-password-recovery"></a>[비밀번호 변경 중 인증만 복구하는 이유](../contributions/life-random.md#case-owner-password-recovery)<br>•&nbsp;<a id="case-public-auth-method"></a>[로그인 경로에서 잘못된 메서드 구분](../contributions/life-random.md#case-public-auth-method)<br>•&nbsp;<a id="case-notification-navigation"></a>[닫힌 알림창에서 시작된 점포 이동](../contributions/life-random.md#case-notification-navigation)<br>•&nbsp;<a id="case-expired-item-draft"></a>[이용권 만료 후 작성 중인 알림 기준 보존](../contributions/life-random.md#case-expired-item-draft)<br>•&nbsp;<a id="case-store-focus-panel"></a>[3D 점포를 가리던 정보창과 로딩 중 초점](../contributions/life-random.md#case-store-focus-panel) | •&nbsp;<a id="case-notification-delivery"></a>[재고 저장과 외부 메일 접수의 성공 기준](../contributions/life-random.md#case-notification-delivery)<br>•&nbsp;<a id="case-onboarding-zero-stock"></a>[재고 0개 입력과 첫 설정 완료 판정](../contributions/life-random.md#case-onboarding-zero-stock)<br>•&nbsp;<a id="case-entitlement-after-lock"></a>[잠금 대기 중 환불된 이용권 검사](../contributions/life-random.md#case-entitlement-after-lock)<br>•&nbsp;<a id="case-withdrawal-scope"></a>[점주 탈퇴와 재가입 제안을 분리한 이유](../contributions/life-random.md#case-withdrawal-scope) |

📎 <a id="qa-deferred-proposals"></a>[수동 테스트에서 제안하고 보류한 개선 3건](../contributions/life-random.md#qa-deferred-proposals)

[life-random의 대표 성과](../contributions/life-random.md#highlights) · [담당 영역과 구현](../contributions/life-random.md#implementation) · [↑ 팀원별 대표 사례](#case-index)

<a id="toc-yunah111111"></a>
<a id="member-yunah111111"></a>

### 💳 [yunah111111 · 15건](../contributions/yunah111111.md#toc-yunah111111) · 결제·재고 화면·추천 설정·공통 API

| 🛠️ 트러블슈팅 · 9건 | 🧭 기술적 의사 결정 · 6건 |
| :--- | :--- |
| <a id="case-approval-refresh"></a>[승인 뒤 목록 조회 실패로 사라진 결제 결과](../contributions/yunah111111.md#case-approval-refresh)<br>승인과 후속 조회의 오류 처리를 나눠 여섯 가지 조회 실패 조건에서도 확정 결과를 유지했습니다. | <a id="case-refund-confirmation"></a>[환불 확정과 이용권 복구 시점](../contributions/yunah111111.md#case-refund-confirmation)<br>기존 시도를 조회하고 결제사의 전액 취소가 확인될 때만 이용 기간을 조정합니다. |
| •&nbsp;<a id="case-payment-history"></a>[결제 100건 조회에 SQL 532회](../contributions/yunah111111.md#case-payment-history)<br>•&nbsp;<a id="case-stocktake-resubmit"></a>[재저장할 때 0개로 바뀐 빈 실사 수량](../contributions/yunah111111.md#case-stocktake-resubmit)<br>•&nbsp;<a id="case-sale-response-order"></a>[다른 판매 건을 덮은 뒤늦은 정정 응답](../contributions/yunah111111.md#case-sale-response-order)<br>•&nbsp;<a id="case-prepare-key"></a>[결제사 전환 뒤 사라진 요청 키](../contributions/yunah111111.md#case-prepare-key)<br>•&nbsp;<a id="case-session-notice-routing"></a>[로그아웃 후 미등록 주소와 로그인 안내](../contributions/yunah111111.md#case-session-notice-routing)<br>•&nbsp;<a id="case-board-endpoint"></a>[인수인계에서 호출된 전체 게시판 API](../contributions/yunah111111.md#case-board-endpoint)<br>•&nbsp;<a id="case-entitlement-during-edit"></a>[업무 도중 만료된 이용권과 작성값 보존](../contributions/yunah111111.md#case-entitlement-during-edit)<br>•&nbsp;<a id="case-notification-read-switch"></a>[점포 전환에 취소된 알림 읽음 요청](../contributions/yunah111111.md#case-notification-read-switch) | •&nbsp;<a id="case-payment-verification"></a>[결제창 복귀 후 승인 검증과 이용권 지급](../contributions/yunah111111.md#case-payment-verification)<br>•&nbsp;<a id="case-receipt-cancel-rejection"></a>[취소가 거절된 실입고와 작성한 사유](../contributions/yunah111111.md#case-receipt-cancel-rejection)<br>•&nbsp;<a id="case-shared-refresh-cancellation"></a>[조회 한 건을 취소해도 인증 갱신 유지](../contributions/yunah111111.md#case-shared-refresh-cancellation)<br>•&nbsp;<a id="case-invalid-api-response"></a>[HTTP 200으로 온 잘못된 응답 판별](../contributions/yunah111111.md#case-invalid-api-response)<br>•&nbsp;<a id="case-observation-window"></a>[참조 기간 6일을 경고하되 저장을 허용한 이유](../contributions/yunah111111.md#case-observation-window) |

[yunah111111의 대표 성과](../contributions/yunah111111.md#highlights) · [담당 영역과 구현](../contributions/yunah111111.md#implementation) · [↑ 팀원별 대표 사례](#case-index)
