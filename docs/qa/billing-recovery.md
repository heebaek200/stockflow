# BILLING-05 결제 복구 추가 검증

[기존 데모 검증 기록](billing.md#L19) · 격리 환경 검증 결과 **통과**

## 결제 승인 후 내부 저장 실패 복구

- 추가 검증 · BILLING-05 · [이슈 #296](https://github.com/heebaek200/stockflow/issues/296) · [PR #301](https://github.com/heebaek200/stockflow/pull/301) · [통합 테스트 코드](../../src/test/java/com/stockflow/stockflow/billing/service/PaymentApprovalRecoveryIntegrationTest.java)
- 실행 환경 · 격리된 MySQL 8.4와 Redis, PortOne HTTP 응답 대역을 사용했다. 실결제 없이 카카오페이·토스페이 각 3건, 총 6건이 통과했다.
- 재현 방법 · 결제사 대역이 `PAID`를 반환하고 MySQL에 승인 상태와 이용권이 반영된 뒤, 트랜잭션 커밋 직전에 저장 예외를 한 번 발생시켰다.

| 검증 단계 | API 응답 및 DB 확인 결과 | 판정 |
|---|---|---|
| 승인 후 저장 실패 | HTTP 500과 `문의해주세요.`를 반환했다. 롤백 후 기존 결제는 `PENDING`이고 처리 중 참조는 유지됐으며 해당 결제의 이용권은 0건이었다. | 통과 |
| 동일 결제 재확인 | 같은 결제 ID로 재확인하자 HTTP 200과 `APPROVED`를 반환했다. 처리 중 참조가 해제되고 이용권이 1건 지급됐다. | 통과 |
| 반복 재확인 | 확정 후에는 외부 조회 없이 기존 결과를 반환했다. 결제·이용권 건수와 만료 시각은 변하지 않았다. | 통과 |
| 동시 재확인 | 동일 결제에 대한 두 요청 모두 HTTP 200과 같은 만료 시각을 반환했다. 결제와 이용권은 각각 1건이었다. | 통과 |
| 기존 이용권 연장 | 기존 이용권의 ID와 기간은 유지됐다. 새 이용권은 기존 만료 시각부터 정확히 30일간 유효했다. | 통과 |

결제사 대역은 준비 단계에서 발급한 동일 주문 ID의 `GET /payments/{portonePaymentId}`만 허용했다. 첫 요청과 복구 요청을 합쳐 순차 복구는 2회, 동시 복구는 3회 조회했다. 조회 경로와 단계별 DB 상태는 테스트 로그의 `BILLING-05` 항목에 남겼다.

## PG 응답 유실 및 장애 시 화면

- 2026-12-28 · [이슈 #296](https://github.com/heebaek200/stockflow/issues/296) · [PR #301](https://github.com/heebaek200/stockflow/pull/301) · [32d41ae](https://github.com/heebaek200/stockflow/commit/32d41ae) 기준으로 카카오페이와 토스페이 각각 두 장애를 재현했다.
- Edge에서 결제 SDK와 PortOne 조회 서버를 로컬 대역으로 교체했다. 실결제 없이 애플리케이션의 승인 API와 격리된 MySQL 8.4·Redis를 사용했다.
- 기존 저장 실패 통합 테스트 6건에 [응답 유실 테스트](../../src/test/java/com/stockflow/stockflow/billing/service/PaymentApprovalRecoveryIntegrationTest.java#L101) 2건을 추가해 총 8건이 통과했다.

| 장애 및 재현 방법 | 최초 응답과 화면 | 같은 결제 복구 경로 |
|---|---|---|
| PG 응답 유실 · 승인된 주문의 첫 조회에 대역이 응답하지 않아 읽기 시간 초과 발생 | HTTP 503 `PAYMENT_RESULT_UNCONFIRMED`. 상세에 `결과 확인 중`과 `미부여`가 표시됐다. | 상세에서 `같은 결제 결과 다시 확인`을 눌러 복구했다. |
| 내부 저장 실패 · 대역이 `PAID`를 반환한 뒤 임시 MySQL 제약 조건으로 해당 점주의 이용권 저장을 차단 | HTTP 500 `INTERNAL_ERROR`. `문의해주세요.`가 표시됐다. 첫 결제라 기존 목록은 0건으로 남았다. | 제약 조건을 제거하고 결제 내역의 `새로고침`을 누르면 대기 건이 나타났다. 해당 건의 `결과 다시 확인`으로 복구했다. |

두 장애 모두 첫 요청 후 DB에서 결제 1건이 `PENDING`이고 처리 중 참조가 유지됐으며 이용권은 0건이었다. 결제 준비와 SDK 호출은 각각 1회였고, 최초 확인과 재확인은 같은 주문 ID를 조회했다. 재확인 후 HTTP 200과 화면의 `승인 완료`를 확인했다. DB에서 기존 결제는 `APPROVED`로 바뀌고 처리 중 참조는 해제됐으며 이용권은 1건이었다.

- 카카오페이 응답 유실 · [미확정 안내](evidence/billing/billing-05-kakaopay-timeout-failed.png) → [재확인 후 승인](evidence/billing/billing-05-kakaopay-timeout-approved.png)
- 토스페이 저장 실패 · [문의 안내](evidence/billing/billing-05-toss-pay-storage-list-failed.png) → [내역 새로고침](evidence/billing/billing-05-toss-pay-storage-list-reload.png) → [재확인 후 승인](evidence/billing/billing-05-toss-pay-storage-list-approved.png)
