# 수동 테스트 — 통계·분석

ANA-001 · ANA-002 · [공통 가이드](README.md)

- 설계 계약 · [재고 회전율](../business-rules.md#재고-회전율) · [매장별 권한](../business-rules.md#매장별-권한)
- 선행 이슈 · [#58](https://github.com/heebaek200/stockflow/issues/58), [#59](https://github.com/heebaek200/stockflow/issues/59), [#60](https://github.com/heebaek200/stockflow/issues/60), [#61](https://github.com/heebaek200/stockflow/issues/61)
- 준비 · 월 경계 판매 데이터, 무변동 재고일, 권한이 다른 계정, 사전 계산값
- 실행 기록 · 담당자 / 리뷰어 / 일시 / 환경 / 대상 커밋

## 검증 항목

| ID · 사례 | 실행 | 기대 결과 | 상태 · 실제 결과 · 증빙 |
|---|---|---|---|
| ANALYTICS-01 · 월별 집계 | 지난달 판매를 이번 달에 정정·취소하고 순판매·매출 음수 사례를 조회한다. | 원래 달은 유지되고 조정한 달에 차이가 반영된다. | TODO |
| ANALYTICS-02 · 기본·사용자 회전율 | 판매 품목과 원재료의 회전율을 조회하고 수식을 등록·변경한다. | 허용 수식은 사전 계산값과 일치하고 분모 0 또는 평균 재고 부족은 산출 불가로 표시된다. | TODO |
| ANALYTICS-03 · 입력·권한 | 잘못된 변수·함수를 제출하고 권한이 다른 계정으로 대시보드와 장기간 차트를 조회한다. | 잘못된 수식은 거절되고 허용된 점포·화면만 조회된다. | TODO |
