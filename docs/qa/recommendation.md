# 수동 테스트 — 발주 추천

REC-001 · STR-003 · [공통 가이드](README.md)

- 설계 계약 · [카페 발주량 산정](../business-rules.md#카페-발주량-산정)
- 선행 이슈 · [#50](https://github.com/heebaek200/stockflow/issues/50), [#51](https://github.com/heebaek200/stockflow/issues/51), [#52](https://github.com/heebaek200/stockflow/issues/52), [#54](https://github.com/heebaek200/stockflow/issues/54), [#55](https://github.com/heebaek200/stockflow/issues/55), [#56](https://github.com/heebaek200/stockflow/issues/56), [#57](https://github.com/heebaek200/stockflow/issues/57)
- 준비 · 소비·입고 이력, 상권 비교 데이터, 사전 계산값, AI 장애 재현 환경
- 실행 기록 · 담당자 / 리뷰어 / 일시 / 환경 / 대상 커밋

## 검증 항목

| ID · 사례 | 실행 | 기대 결과 | 상태 · 실제 결과 · 증빙 |
|---|---|---|---|
| RECOMMENDATION-01 · 추천 기준 | 실입고 9·10회와 관측 6·7일, 날짜 유형별 일치 표본 1·2일을 비교한다. | 이력 사용과 상권 대체, 산출 불가가 설계 경계에 맞게 결정된다. | TODO |
| RECOMMENDATION-02 · 소비 마감·설정 | 0으로 마감한 날과 미마감일을 비교하고 마감 해제·과거 정정·시즌 변경을 적용한다. | 표본과 추천 수량에 계약대로 반영된다. | TODO |
| RECOMMENDATION-03 · 발주량·위험 | 입고 전 품절, 유통기한 내 소비 불가, 최소 주문량과 발주 단위 올림 사례를 실행한다. | 수량이 사전 계산값과 일치하고 적용되는 경고가 표시된다. | TODO |
| RECOMMENDATION-04 · AI·이력 | AI 응답 실패를 재현하고 설정을 바꾼 뒤 과거 추천과 발주 추세를 조회한다. | 계산 결과를 계속 볼 수 있고 과거 추천 근거와 실제 발주량을 확인할 수 있다. | TODO |

<a id="추천-출처-전환"></a>

## 추천 출처 전환

RECOMMENDATION-01·02는 [개인 점주 1~5번의 본점](README.md#초기-데이터-적재)에서 진행한다. D는 한국 시간 기준 적재일이다. 단계마다 예정 입고일을 당일로 지정해 **새 추천**을 생성하고 출처·실입고 횟수·관측일·권장량을 기록한다.

| 시점 | 품목과 실행 | 기대 결과 |
|---|---|---|
| D | 에스프레소 원두(신규 공급분)만 100g 신규 입고한다. | 입고 전 9회·7일 `AREA_REFERENCE` → 입고 후 10회·7일 `STORE_HISTORY` |
| D | [#186](https://github.com/heebaek200/stockflow/issues/186) 반영 후 위에서 추가한 단일 품목 입고 1건을 전체 취소한다. | 9회·7일 `AREA_REFERENCE`로 복귀한다. 취소 전 추천 이력은 10회·7일로 유지된다. |
| D | 바닐라 시럽(신규 공급분)을 조회한다. | 10회·7일 `STORE_HISTORY` |
| D | 흰 우유(신규 공급분)는 소비 출고 없이 당일을 마감한 뒤 해제한다. | 마감 전후 모두 10회·6일 `AREA_REFERENCE`다. 당일은 관측에서 제외한다. |
| D+1 | 우유의 D일 미마감 상태에서 조회하고 D일을 마감한 뒤 다시 해제한다. | 10회 유지. 미마감 6일 `AREA_REFERENCE` → 소비 0으로 마감 7일 `STORE_HISTORY` → 해제 6일 `AREA_REFERENCE` |

마감은 매장 단위다. D일에 해당 우유의 소비 기록이 있으면 마감을 해제해도 관측일에서 빠지지 않는다. 취소 사례는 #186 배포 전까지 `BLOCKED`로 기록한다.
