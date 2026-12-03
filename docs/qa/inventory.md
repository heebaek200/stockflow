# 수동 테스트 — 품목·재고

INV-001~004 · [공통 가이드](README.md)

- 설계 계약 · [재고와 판매 규칙](../business-rules.md#재고와-판매-규칙)
- 선행 이슈 · [#37](https://github.com/heebaek200/stockflow/issues/37), [#38](https://github.com/heebaek200/stockflow/issues/38), [#39](https://github.com/heebaek200/stockflow/issues/39), [#41](https://github.com/heebaek200/stockflow/issues/41), [#42](https://github.com/heebaek200/stockflow/issues/42), [#43](https://github.com/heebaek200/stockflow/issues/43), [#44](https://github.com/heebaek200/stockflow/issues/44), [#45](https://github.com/heebaek200/stockflow/issues/45), [#46](https://github.com/heebaek200/stockflow/issues/46), [#47](https://github.com/heebaek200/stockflow/issues/47)
- 준비 · 같은 점포를 사용하는 두 계정, 재고 0·1 품목, 다품목 입고 이력
- 실행 기록 · 담당자 / 리뷰어 / 일시 / 환경 / 대상 커밋

## 검증 항목

| ID · 사례 | 실행 | 기대 결과 | 상태 · 실제 결과 · 증빙 |
|---|---|---|---|
| INVENTORY-01 · 품목·초기 재고 | 품목을 등록·수정·삭제하고 초기 재고 0을 입력한다. | 0을 완료로 기록하고 삭제된 품목의 과거 이력이 유지된다. | TODO |
| INVENTORY-02 · 입고·판매·출고 | 다품목 입고, 판매, 소비·폐기·분실 출고 후 정정·취소한다. | 현재고와 변동 이력이 일치하고 원본 기록이 보존된다. | TODO |
| INVENTORY-03 · 동시 차감·초기 등록 | 재고 1개를 두 사용자가 동시에 판매하고 초기 재고도 동시 등록한다. | 허용된 요청만 반영되고 음수 재고나 중복 초기 등록이 생기지 않는다. | TODO |
| INVENTORY-04 · 실사 충돌 | 실사 화면을 연 뒤 다른 사용자가 재고를 바꾸고 기존 화면에서 저장한다. | 최신 재고와 변동을 확인한 뒤 재확인할 수 있다. | TODO |
| INVENTORY-05 · 부분 실패·응답 유실 | 다품목 처리 중 한 줄을 실패시키고, 별도 실행에서 저장 응답 유실 후 이력을 조회한다. | 부분 저장이 남지 않으며 응답 유실 후 화면과 실제 이력에서 반영 여부를 확인할 수 있다. | TODO |
