# 결제 샌드박스 기술 검증

## 목표와 범위

PortOne V2 테스트 채널을 통해 토스페이와 카카오페이의 결제 준비, 결제창 응답, 서버 승인 조회, 사용자 취소, 승인 실패, 전액 환불을 확인한다. 동일 승인/환불 재전송과 결과 미확정은 PortOne 클라이언트를 테스트 대역으로 대체한 로컬 자동 테스트로 검증한다. 운영 결제와 본 서비스 UI는 범위에서 제외한다.

테스트 사용자는 ID 1로 고정한다. 활성 30일 이용권이 있으면 새 이용권 결제를 막고, 포인트 충전은 계속 허용한다. 같은 `paymentId`의 승인 재요청은 이용권을 한 번만 지급한다. 환불은 결제 직후에 한정하지 않고, 아직 사용하지 않은 유료 상품을 대상으로 한다. 이 샘플에는 상품 사용 기능이 없으므로 현재는 `PAID` 상태를 미사용으로 간주한다.

기술 검증 샘플과 StockFlow의 실제 업무 규칙은 일부 차이가 있습니다. 후속 구현 담당자가 샘플의 업무 규칙을 그대로 적용하지 않도록 다음과 같이 비교합니다.

### StockFlow 업무 규칙과의 차이

| 항목 | 기술 검증 샘플 | StockFlow |
|---|---|---|
| 이용권 가격 | 10,000원 | 9,900원 |
| 이용권 기간 | 30일 | 30일 |
| 활성 이용권 보유 중 결제 | 추가 결제 차단 | 추가 결제 및 기간 연장 |
| 환불 대상 | 미사용 상품 | 시작 일시가 가장 늦은 미환불 이용권 |
| 환불 기한 | 결제 직후로 제한하지 않음 | 획득 후 24시간 이내 |
| 포인트 충전 | 지원 | 구현 범위 아님 |
| 이용권 환불 | 해당 이용권 회수 | 이용권 기간 원복 |

기술 검증 샘플은 PortOne 연동 및 결제·환불 처리 방식을 검증하기 위한 별도 프로젝트이며, StockFlow의 실제 구현에서는 [업무 규칙](https://github.com/heebaek200/stockflow/business-rules.md)을 기준으로 합니다.

## 테스트 설정

PortOne 관리자 콘솔의 **결제 연동 → 연동 정보 → 채널 관리 → 채널 추가**에서 환경을 **테스트**로 선택해 토스페이 채널과 카카오페이 채널을 각각 추가한다. PG가 제공하는 테스트 상점 아이디를 입력하거나, 제공되는 공용 테스트 상점 아이디를 선택한다. 추가 필드는 PG별 설정을 따른다. 채널 생성 후 채널 키를 복사한다.

같은 콘솔의 **결제 연동 → 연동 정보 → 식별코드 · API Keys → V2 API**에서 Store ID를 복사하고 V2 API Secret을 발급한다. Secret 발급/삭제 권한은 Owner/Admin 계정에 한정되며, 발급 직후에만 값이 표시되므로 서버용 `.env`에 안전하게 보관한다. Secret은 서버에서만 사용하고 문서나 브라우저에 기록하지 않는다. 결제 전에 콘솔에서 두 채널이 실제로 **테스트** 환경인지 다시 확인한다.

| 환경변수 | 용도 |
| --- | --- |
| `PORTONE_STORE_ID` | 결제창에 전달하는 PortOne Store ID |
| `PORTONE_API_SECRET` | 서버 결제 조회·취소 API 인증용 V2 Secret |
| `PORTONE_TOSS_CHANNEL_KEY` | 토스페이 테스트 채널 키 |
| `PORTONE_KAKAO_CHANNEL_KEY` | 카카오페이 테스트 채널 키 |

이 샘플은 PortOne V2를 사용한다. 토스페이 자체 API의 `test_ck`/`test_sk` 또는 카카오페이 직접 API의 CID/Secret Key를 위 환경변수에 넣는 연동이 아니다. 테스트 상점 아이디가 필요한 경우 PG가 제공하는 테스트 MID 발급 절차를 따르고, 공용 테스트 MID가 제공되면 콘솔에서 선택한다. 운영 키는 사용하지 않는다.

참고: [PortOne 채널 관리 및 Store ID/API Secret 발급](https://developers.portone.io/opi/ko/console/guide/channel-manage), [PortOne 인증 결제 연동](https://developers.portone.io/opi/ko/integration/start/v2/checkout?v=v2), [토스페이 V2 연동](https://developers.portone.io/opi/ko/integration/pg/v2/tosspay-v2), [카카오페이 V2 연동](https://developers.portone.io/opi/ko/integration/pg/v2/kakaopay?v=v2)

## 결제 흐름

1. 화면에서 고정 사용자 ID 1, 상품, 결제사(토스페이/카카오페이)를 선택한다.
    - 활성 30일 이용권이 있으면 새 이용권의 결제 준비를 거절한다. 포인트 충전은 이 검사 대상이 아니다.
2. 브라우저가 `POST /api/payments/prepare`를 보낸다. 서버는 `READY` 상태 결제를 저장하고 `paymentId`, Store ID, 해당 채널 키, 주문명, 금액을 응답한다.
3. 브라우저는 PortOne `requestPayment()`로 결제창을 연다. 이 샘플은 데스크톱 Promise 반환값 방식이며 `payMethod`는 `EASY_PAY`다.
4. 결제창 오류 코드를 받으면 브라우저는 `POST /api/payments/failure-callback`을 호출한다. 서버는 콜백 코드와 PortOne 결제 조회 결과를 이용해 취소/실패/처리 중을 반영한다.
5. 결제창 성공 응답이면 브라우저는 `POST /api/payments/complete`를 호출한다. 서버는 PortOne `GET /payments/{paymentId}`의 실제 상태와 금액을 내부 주문과 대조한다. 브라우저 응답만으로 상품을 지급하지 않는다.
6. `PAID`이고 금액이 일치하면 결제를 완료한다. 이용권 상품은 해당 결제 ID로 30일 이용권을 한 번 지급한다. 같은 `paymentId`가 다시 승인 확인되어도 기존 `PAID` 상태를 반환하므로 추가 조회/지급하지 않는다. 포인트 상품은 충전 기록으로 남기며 이용권을 지급하지 않는다.

모바일 리다이렉트 복귀 라우트와 웹훅 수신기는 이 기술 검증 샘플의 범위에 포함하지 않는다. PortOne 가이드는 결제창 응답 뒤 서버 결제 조회와 금액 검증을 안내한다.

## 전액 환불 흐름

1. 결제 후 사용자 상세 화면의 결제 내역에서 환불할 `PAID` 거래를 선택한다. 전액 환불은 결제 직후에만 가능한 동작이 아니다.
2. 브라우저는 사유와 `Idempotency-Key`를 `POST /api/payments/{paymentId}/refund`로 보낸다.
3. 서버는 PortOne `POST /payments/{paymentId}/cancel`을 호출한다. 취소 금액을 생략하면 전액 취소를 요청한다.
4. `cancellation.status=SUCCEEDED`일 때만 내부 결제를 `REFUNDED`로 바꾼다. 이용권은 이때만 한 번 `REVOKED` 처리한다. 포인트 충전은 이 샘플에서 실제 지갑/사용 원장을 두지 않고, 환불 성공 거래를 충전 합계에서 제외한다.
5. `REQUESTED`는 `REFUND_PENDING`, `FAILED`는 `REFUND_FAILED`, 네트워크/처리 결과 불명은 `REFUND_UNKNOWN`으로 기록한다. 이 상태에서는 이용권 회수나 포인트 충전 합계 차감을 확정하지 않는다.
6. 같은 키가 `UNKNOWN`, `PROCESSING` 또는 `REQUESTED`이면 기존 결제/취소 내역을 조회한다. 조회가 시간 초과되거나 여전히 미확정이면 `UNKNOWN`을 돌려주고, **취소 POST는 다시 보내지 않는다**. 취소 성공이 조회되면 그때 `REFUNDED` 처리 및 이용권 한 번 회수, 확정 실패가 조회되면 `REFUND_FAILED`로 기록한다.
7. 확정 실패한 키는 이후에도 실패 결과만 돌려주며 재사용하지 않는다. 사용자가 새 키를 만들면 새 환불 시도를 시작할 수 있다. 새 키 버튼은 `REFUND_FAILED`가 확정된 경우에만 활성화한다.

**미사용 판정 한계:** 샘플에는 이용권 사용이나 포인트 차감을 기록하는 기능이 없다. 따라서 테스트 화면의 `PAID` 거래는 모두 미사용으로 간주해 환불 요청을 허용한다. 실제 서비스에서는 이용권 사용 이력 및 포인트 잔액/사용 원장을 확인한 뒤 환불 가능 여부를 판단해야 한다. 이용권이 활성 상태로 보인다는 이유만으로 사용 여부를 판정하지 않는다.

PortOne은 Idempotency-Key를 RFC 8941 문자열로 쌍따옴표를 둘러 보내도록 규정한다. 같은 키의 재시도는 기존 응답을 반환하고, 진행 중 요청은 `IDEMPOTENCY_OUTSTANDING_REQUEST`를 반환한다. [PortOne 멱등 키 안내](https://developers.portone.io/api/rest-v2/type-def?v=v2), [PortOne 취소 API 안내](https://developers.portone.io/opi/ko/integration/cancel/v2/readme?v=v2)


#### RFC 8941 문자열: HTTP 헤더에서 사용하는 데이터 형식을 정의한 인터넷 표준 문서
- 정식 명칭: Structured Field Values for HTTP
- 쓰는 이유: PortOne이 멱등성 키를 HTTP 헤더로 받을 때, 그 값의 형식을 RFC 8941 문자열로 정해 놓았기 때문


## 내부 결제 상태 매핑

| PortOne/SDK 결과 | 내부 결제 상태 | 환불 상태 | 상품 처리 |
| --- | --- | --- | --- |
| 결제 준비 | `READY` | - | 지급 없음 |
| 명시적 사용자 취소 | `CANCELLED` | - | 지급 없음 |
| PortOne 조회 승인 실패 | `FAILED` | - | 지급 없음 |
| 조회 timeout/결과 불명 | `PROCESSING` | - | 지급하지 않고 재조회 |
| `PAID` + 금액 일치 | `PAID` | - | 이용권 상품만 30일 이용권 1회 지급 |
| 이미 활성 이용권 보유 후 새 `ENTITLEMENT` 준비 요청 | 준비 거절(HTTP 409) | - | 결제창을 열지 않음. `POINTS` 준비는 허용 |
| 취소 결과 `REQUESTED` | `REFUND_PENDING` | `PROCESSING` | 회수하지 않음 |
| 취소 결과 불명/멱등 요청 처리 중 | `REFUND_UNKNOWN` | `UNKNOWN` | 회수하지 않음 |
| 확정 취소 실패 | `REFUND_FAILED` | `FAILED` | 회수하지 않음, 새 키로 재시도 가능 |
| 취소 성공/조회로 취소 확인 | `REFUNDED` | `SUCCEEDED` | 이용권 한 번 회수 |

### StockFlow 내부 상태와의 대응 관계

| 샘플의 내부 상태 | StockFlow 결제 상태 | StockFlow 환불 상태 | 비고 |
|---|---|---|---|
| `READY` | `PENDING` | - | 결제 준비 |
| `PROCESSING` | `PENDING` | - | 결제 결과 미확정 |
| `CANCELLED` | `FAILED` | - | 취소 확정 시 `PAYMENT_CANCELLED` |
| `FAILED` | `FAILED` | - | 결제 실패 확정 시 `PAYMENT_DECLINED` |
| `PAID` | `APPROVED` | - | 결제 검증 완료 |
| `REFUND_PENDING` | `APPROVED` | `PENDING` | 환불 진행 중 |
| `REFUND_UNKNOWN` | `APPROVED` | `PENDING` | 환불 결과 미확정 |
| `REFUND_FAILED` | `APPROVED` | `FAILED` | 이용권 기간 유지 |
| `REFUNDED` | `APPROVED` | `SUCCEEDED` | 전액 환불 성공 및 이용권 기간 원복 |

StockFlow에서는 결제 상태와 환불 상태를 별도로 관리합니다. 환불에 성공하더라도 과거 결제가 승인되었다는 사실은 변경되지 않으므로 결제 상태는 `APPROVED`로 유지합니다.

위 표는 샘플과 StockFlow의 내부 상태 간 대응 관계를 설명하기 위한 것이며, 실제 상태의 확정 조건은 [REST API 계약서](https://github.com/heebaek200/stockflow/api-design.md#%ed%85%8c%ec%8a%a4%ed%8a%b8-%ea%b2%b0%ec%a0%9c%ec%99%80-%ed%99%98%eb%b6%88)를 따릅니다.

결제창을 그냥 닫으면 SDK/PG 상태가 준비 상태에 남을 수 있다. 실제 화면 콜백 코드와 PortOne 관리자 콘솔의 최종 거래 상태를 함께 기록한다.

## 결제사 응답 비교와 관찰 결과

아래 캡처 관찰은 사용자가 제공한 화면에서 읽은 값이다. 캡처에는 테스트/운영 채널 구분이 나타나지 않으므로, PortOne 콘솔에서 테스트 거래인지 확인해야 테스트 환경 결과로 확정할 수 있다.

| 결제사 | 시나리오 | 기대값 | 실제 관찰 결과 | 대체 로컬 검증 |
| --- | --- | --- | --- | --- |
| 토스페이 | 승인 성공 | `PAID`, 10,000원; 이용권 구매라면 이용권 1건 | 포인트 충전 `PAID`, 10,000원. ID `payment-71948f62-0d9a-475f-87af-ed512ac6446a`, 2026-12-03 11:19:09 KST. 이용권 승인 건은 아님 | 동일 승인 반복 시 조회 1회·지급 1회 자동 테스트 통과 |
| 토스페이 | 사용자 취소 | 취소 응답과 상품 미지급 확인 | 사용자가 결제창 진행을 취소한 시도: 30일 이용권 `FAILED`, ID `payment-ac976248-2280-41f5-9bbc-2ce53fc61c73`, 2026-12-03 11:51:37 KST. Network 캡처에서 `failure-callback` HTTP 200 확인. SDK 코드/요청 본문과 최종 채널 환경은 확인되지 않아 `CANCELLED` 응답으로 확정하지 않음 | `USER_CANCEL` 상태 처리 및 지급 없음 자동 테스트 |
| 토스페이 | 승인 실패 | 결제사 승인 거절 응답 `FAILED`, 지급 없음 | 실제 승인 거절 자료 없음. 취소 시도에서 보인 `FAILED`만으로 거절 원인을 판정할 수 없음 | PortOne 조회 `FAILED`, 지급 없음 자동 테스트 |
| 토스페이 | 전액 환불 | 전액 취소 성공; 이용권 거래면 `REVOKED` | 30일 이용권 환불 두 건 관찰: ID `payment-e7e85012-da16-4735-878a-838125a01ff2` (11:43:23) 및 최신 캡처 ID `payment-2997f4d8-1b96-472c-825a-ad0f92c643e6` (12:35:50), 모두 10,000원 `REFUNDED`. 최신 캡처는 이용권 회수 상태와 테스트 채널을 보여주지 않음 | 환불 성공/중복 회수 방지 자동 테스트 |
| 카카오페이 | 승인 성공 | `PAID`, 10,000원; 이용권 1건 | 30일 이용권 `PAID`, 10,000원. ID `payment-fa3f6b2f-3b6f-4e65-8135-bbc13944a479`, 2026-12-03 11:18:32 KST. 이용권 `ACTIVE`, 만료 2027-01-02 11:18:51 KST | 동일 승인 반복 시 조회 1회·지급 1회 자동 테스트 통과 |
| 카카오페이 | 사용자 취소 | 취소 응답과 상품 미지급 확인 | 사용자가 결제창 진행을 취소한 시도: 30일 이용권 `FAILED`, ID `payment-02262b5e-3859-4c04-b2f1-846140062bac`, 2026-12-03 11:51:48 KST. SDK 코드/요청 본문과 최종 채널 환경 자료 없음; 내부 `CANCELLED` 여부는 확인 불가 | `USER_CANCEL` 상태 처리 및 지급 없음 자동 테스트 |
| 카카오페이 | 승인 실패 | 결제사 승인 거절 응답 `FAILED`, 지급 없음 | 실제 승인 거절 자료 없음. 취소 시도에서 보인 `FAILED`만으로 거절 원인을 판정할 수 없음 | PortOne 조회 `FAILED`, 지급 없음 자동 테스트 |
| 카카오페이 | 전액 환불 | 전액 취소 성공; 이용권 거래면 `REVOKED` | 30일 이용권 `REFUNDED`, 10,000원. ID `payment-6a242d0e-e573-4ebd-95b1-3e52c9efe6e2`, 11:20:45 KST. 연결 이용권 `REVOKED`, 11:21:00 KST. 추가로 포인트 충전 `REFUNDED`, 10,000원, ID `payment-fe2186af-1188-485c-b3a1-e9ccc6c29f81`, 12:36:35 KST | 환불 성공/중복 회수 방지 자동 테스트 통과 |


## 승인 실패 이유
승인 실패: 승인 거절 여부는 결제사 또는 연결된 금융기관의 승인 처리 결과로 결정된다. 현재 제공된 테스트 채널에서 거절을 재현할 테스트 수단이나 조건을 확인하지 못해 실제 승인 실패는 검증하지 못했다. 사용자가 결제창을 취소한 거래는 승인 실패로 분류하지 않는다. 대체 검증은 로컬 테스트 대역으로 PortOne 조회 결과 FAILED와 상품 미지급을 확인했다.


## 로컬 테스트 대역 재전송 결과

`PortOneClient`를 Mockito 테스트 대역으로 바꾼 자동 테스트이며, 실제 결제사 요청은 보내지 않는다.

| 시나리오 | 검증 결과 | 자동 테스트 |
| --- | --- | --- |
| 동일 승인 요청 반복 | 두 번째 호출은 PortOne 조회/이용권 지급을 반복하지 않음 | `PaymentServiceIdempotencyTest.repeatedApprovalGrantsEntitlementOnlyOnce` |
| 활성 이용권 보유 후 새 이용권 준비 | HTTP 409로 새 결제 준비 거절 | `PaymentServiceIdempotencyTest.activeEntitlementBlocksPreparingAnotherEntitlementPurchase` |
| 활성 이용권 보유 후 포인트 충전 준비 | 결제 준비 허용 | `PaymentServiceIdempotencyTest.activeEntitlementDoesNotBlockPreparingPointPurchase` |
| 승인 조회 timeout | `PROCESSING`, 이용권 미지급 | `PaymentServiceIdempotencyTest.timeoutDoesNotMarkApprovalFailedOrGrantEntitlement` |
| 승인 실패 확정 | `FAILED`, 이용권 미지급 | `PaymentServiceIdempotencyTest.confirmedProviderFailureIsStoredWithoutGrantingEntitlement` |
| 사용자 취소 콜백 | `CANCELLED`, 이용권 미지급 | `PaymentServiceIdempotencyTest.userCancelCallbackStoresCancelledState` |
| 포인트 결제 승인 | `PAID`, 이용권 미지급 | `PaymentServiceIdempotencyTest.pointChargeDoesNotGrantEntitlement` |
| 환불 timeout 뒤 같은 키 재전송 | 상태 조회만 수행, 취소 POST 추가 호출 없음 | `RefundServiceRetryTest.unknownRefundRetryWithSameKeyDoesNotStartAnotherCancellation` |
| 같은 키 재전송 중 상태 조회 timeout | `UNKNOWN` 유지, 취소 POST 추가 호출 없음 | `RefundServiceRetryTest.unknownRetryStaysUnknownWhenStatusLookupTimesOut` |
| 미확정 건을 조회해 취소 성공 확인 | `REFUNDED`, 이용권 회수 1회, 새 취소 POST 없음 | `RefundServiceRetryTest.unknownAttemptIsReconciledFromPaymentReadWithoutAnotherCancel` |
| 환불 성공 후 같은 키 재요청 | 취소 호출과 회수 각 1회 | `RefundServiceRetryTest.successfulRefundRevokesEntitlementOnlyOnce` |
| 확정 실패 후 재시도 | 기존 키는 실패 유지, 새 키에서만 취소 시작 | `RefundServiceRetryTest.failedAttemptCanBeRetriedOnlyWithANewKey` |
| 취소 API가 확정 실패 반환 | `REFUND_FAILED`, 이용권 미회수 | `RefundServiceRetryTest.confirmedProviderFailureDoesNotRevokeEntitlement` |
| 미사용 포인트 충전 환불 성공 | `REFUNDED`, 이용권 회수 없음 | `RefundServiceRetryTest.unusedPointChargeCanBeRefundedWithoutRevokingAnEntitlement` |

재현 명령:

```powershell
.\gradlew.bat test --tests '*PaymentServiceIdempotencyTest' --tests '*RefundServiceRetryTest'
```

전체 저장소 테스트는 `.\gradlew.bat test`로 실행한다. 2026-12-03 수정 후 자동 테스트 14개와 Spring 컨텍스트 테스트 1개, 총 15개가 통과했다.

## 화면 테스트 재현 절차

### 준비

1. PortOne 콘솔에서 두 채널이 **테스트 환경**인지 확인한다. 테스트 여부가 불분명하면 결제하지 않는다.
2. 프로젝트 루트 `.env`에 앞의 4개 변수를 설정한다. Secret은 문서/캡처에 기록하지 않는다.
3. 실행: `.\gradlew.bat bootRun`
4. 결제 화면 `http://localhost:8080/page/point/charge`, 내역 화면 `http://localhost:8080/page/user/detail`을 연다. Network 탭을 켜고 `/api/payments/*` 응답을 기록한다.

### 두 결제사 각각 진행

아래 시나리오를 토스페이 테스트 채널, 카카오페이 테스트 채널에서 각각 수행한다. 활성 이용권이 있으면 30일 이용권의 새 결제 준비가 거절된다. 각 PG의 이용권 성공/환불을 확인하려면 첫 거래를 환불해 이용권이 회수된 뒤 다음 PG로 진행한다. 포인트 구매는 활성 이용권과 무관하게 가능하다.

1. **승인 성공:** 결제사 선택 → 테스트 결제창 승인 → `prepare`의 `paymentId`와 `complete=PAID` 기록. 사용자 상세에서 이용권이 한 건인지 확인한다. 결제 화면의 **결제 승인 확인**을 반복하고 이용권이 한 건으로 유지되는지 확인한다. 이용권이 이미 활성 상태면 새 이용권 준비가 HTTP 409로 거절되고, 포인트 충전은 준비되는지 확인한다.
2. **사용자 취소:** 새 결제 준비 → 결제창 닫기/취소 → 화면 콜백 코드, `failure-callback` 응답, 상품 미지급 확인.
3. **승인 실패:** 결제사 테스트 채널에서 공식 제공하는 거절 재현 방법이 확인되는 경우에만 사용한다. 결제창 취소를 승인 실패로 대체하지 않는다. 실패 재현 도구가 없으면 “테스트 채널에 거절 재현 방법이 안내되지 않아 미확인”으로 기록하고 로컬 대역 테스트를 대체 결과로 표시한다.
4. **전액 환불:** 성공한 이용권 또는 포인트 결제를 사용자 상세의 결제 내역에서 선택해 환불한다. `SUCCEEDED`, 결제 `REFUNDED`, 이용권이면 `REVOKED`를 확인한다. `UNKNOWN`이면 같은 버튼으로 같은 키의 상태 확인을 재시도한다. `FAILED`가 확정된 때만 새 키로 재시도한다.
5. PortOne 테스트 거래 내역과 대조해 실제 표에 결제 ID, 상태, 금액, SDK 코드, 확인 시각을 기록한다.

### 미확정 및 새 키 재시도

실제 환불을 중복 실행하지 말고 자동 테스트로 확인한다. 재현 명령을 실행해 미확정 결과는 같은 키로 조회만 수행하는지, 실패 확정 후에만 새 키로 취소가 시작되는지 검사한다.

#### 환불 결과 미확정 및 재시도 확인
환불 요청 후 응답이 늦거나 연결이 끊겨 결과를 알 수 없으면 UNKNOWN으로 처리한다. 이때 같은 요청 키로 다시 요청하면 기존 환불 건의 상태만 조회하며, 새 환불을 요청하지 않아야 한다. 환불 실패가 결제사 응답이나 조회 결과로 확정된 경우에만 새 요청 키를 만들어 재시도한다.

이 동작은 실제 환불을 반복하지 않고 로컬 자동 테스트로 확인한다. 같은 키 재요청 때 추가 취소 요청이 발생하지 않는지, 실패 확정 후 새 키를 사용하면 재시도가 시작되는지 검사한다.

### 거래 기록 양식

```text
확인일시(KST):
결제사/시나리오:
paymentId:
화면 SDK code / message:
PortOne 결제 상태 / cancellation.status:
결제 금액 / 취소 금액:
내부 PaymentStatus / RefundStatus:
이용권 수 및 상태:
테스트 환경 확인 위치:
재현 불가 사유 및 대체 로컬 테스트:
```

## 현재 외부 검증
 
- 자동 테스트: 결제/환불 단위 테스트 14개와 Spring 컨텍스트 테스트 1개, 총 15개 통과.
- 실제 결제 화면: 토스페이·카카오페이 결제창 취소 시도 후 내역 `FAILED`를 관찰했고, 토스페이/카카오페이 전액 환불 내역도 확인했다.
